package de.pethron.audio

import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import de.pethron.container
import de.pethron.data.AbsItem
import de.pethron.data.AbsLibrary
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Keeps audiobook playback alive in the background, provides the media notification and exposes the
 * Audiobookshelf library to Android Auto (browse tree: continue listening, one folder per library).
 */
@OptIn(UnstableApi::class)
class AudioService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        AaLog.add(this, "Dienst erstellt")
        // No session activity on purpose: Android Auto would open the phone app instead of its own player screen.
        // Artwork is fetched with the app's authenticated client (http) or the cover provider (content).
        val loader = DataSourceBitmapLoader(
            MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor()),
            DefaultDataSource.Factory(this, OkHttpDataSource.Factory(container.mediaClient)),
        )
        session = MediaLibrarySession.Builder(this, container.audio.player, LibraryCallback())
            .setBitmapLoader(loader).build()
    }

    // Only the app itself, the system and Android Auto may control playback or browse.
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        if (allowed(controllerInfo)) session.also { AaLog.add(this, "Verbindung von ${controllerInfo.packageName}") }
        else { AaLog.add(this, "Abgelehnt: ${controllerInfo.packageName}"); null }

    private fun allowed(c: MediaSession.ControllerInfo) = c.isTrusted || c.packageName in AUTO_PACKAGES || c.packageName.startsWith("com.google.android.")

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        private val abs get() = container.abs
        private val scope get() = container.scope

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            if (allowed(controller)) MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()
            else {
                AaLog.add(this@AudioService, "onConnect abgelehnt: ${controller.packageName}")
                MediaSession.ConnectionResult.reject()
            }

        // Blocking HTTP calls ignore coroutine cancellation, so a separate timer answers Android Auto in time (first set wins).
        private fun <T : Any> async(fallback: () -> LibraryResult<T> = { LibraryResult.ofError(SessionError.ERROR_UNKNOWN) }, block: suspend () -> LibraryResult<T>): ListenableFuture<LibraryResult<T>> {
            val f = SettableFuture.create<LibraryResult<T>>()
            scope.launch {
                kotlinx.coroutines.delay(7_000)
                if (f.set(fallback())) AaLog.add(this@AudioService, "Zeitüberschreitung, Ersatzantwort")
            }
            scope.launch {
                f.set(runCatching { block() }.getOrElse {
                    AaLog.add(this@AudioService, "Fehler beim Laden", it)
                    fallback()
                })
            }
            return f
        }

        private var libs: List<AbsLibrary> = emptyList()

        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            AaLog.add(this@AudioService, "Wurzel angefragt von ${browser.packageName}")
            return Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Hörbücher"), params))
        }

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = async {
            when {
                mediaId == ROOT -> LibraryResult.ofItem(folder(ROOT, "Hörbücher"), null)
                mediaId == RECENT -> LibraryResult.ofItem(folder(RECENT, "Weiterhören"), null)
                mediaId.startsWith(BOOK) -> LibraryResult.ofItem(bookItem(mediaId.removePrefix(BOOK)), null)
                else -> LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
        }

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = async({
            LibraryResult.ofItemList(
                if (parentId == ROOT) ImmutableList.of(folder(RECENT, "Weiterhören")) else ImmutableList.of(), params,
            )
        }) {
            AaLog.add(this@AudioService, "Kinder von $parentId (ABS eingerichtet: ${abs.configured})")
            if (!abs.configured) return@async LibraryResult.ofError(SessionError.ERROR_SESSION_AUTHENTICATION_EXPIRED)
            val all: List<MediaItem> = when {
                parentId == ROOT -> listOf(folder(RECENT, "Weiterhören")) +
                    libs.ifEmpty { abs.libraries().also { libs = it } }.map { folder(LIB + it.id, it.name) }
                parentId == RECENT -> abs.inProgress().map(::item)
                parentId.startsWith(LIB) -> abs.items(parentId.removePrefix(LIB)).map(::item)
                parentId.startsWith(POD) -> abs.detail(parentId.removePrefix(POD)).let { d ->
                    d.episodes.map { e -> episode(d.item.id, e.id, e.title, d.item.title) }
                }
                else -> return@async LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
            val from = (page * pageSize).coerceAtMost(all.size)
            AaLog.add(this@AudioService, "Antwort für $parentId: ${all.size} Einträge")
            LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, (from + pageSize).coerceAtMost(all.size))), params)
        }

        // The controller only sends media ids; start the Audiobookshelf session and hand the real tracks to the player.
        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val first = mediaItems.firstOrNull()
            val id = first?.mediaId.orEmpty()
            if (first?.localConfiguration != null || !(id.startsWith(BOOK) || id.startsWith(EP))) {
                return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
            }
            val f = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                runCatching {
                    if (id.startsWith(EP)) {
                        val (book, ep) = id.removePrefix(EP).split(':', limit = 2)
                        container.audio.resolve(book, ep)
                    } else container.audio.resolve(id.removePrefix(BOOK), null)
                }.onSuccess { f.set(it) }.onFailure { f.setException(it) }
            }
            return f
        }

        private fun folder(id: String, title: String) = MediaItem.Builder().setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS).build()
            ).build()

        private suspend fun bookItem(id: String): MediaItem = item(abs.detail(id).item)

        private fun item(b: AbsItem): MediaItem {
            val podcast = b.isPodcast
            return MediaItem.Builder().setMediaId((if (podcast) POD else BOOK) + b.id)
                .setMediaMetadata(
                    MediaMetadata.Builder().setTitle(b.title).setArtist(b.author)
                        .setArtworkUri(CoverProvider.uri(this@AudioService, b.id))
                        .setIsBrowsable(podcast).setIsPlayable(!podcast)
                        .setMediaType(if (podcast) MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS else MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                        .build()
                ).build()
        }

        private fun episode(book: String, episodeId: String, title: String, podcast: String) =
            MediaItem.Builder().setMediaId("$EP$book:$episodeId")
                .setMediaMetadata(
                    MediaMetadata.Builder().setTitle(title).setArtist(podcast)
                        .setArtworkUri(CoverProvider.uri(this@AudioService, book))
                        .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE).build()
                ).build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!container.audio.player.playWhenReady) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        private const val ROOT = "root"
        private const val RECENT = "recent"
        private const val LIB = "lib:"
        private const val BOOK = "book:"
        private const val POD = "pod:"
        private const val EP = "ep:"
        private val AUTO_PACKAGES = setOf(
            "com.google.android.projection.gearhead", "com.google.android.carassistant",
            "com.google.android.googlequicksearchbox", "com.google.android.autosimulator",
        )
    }
}
