package de.lennart.embyfuse.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaSession
import de.lennart.embyfuse.container
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import android.content.ComponentName
import com.google.common.util.concurrent.ListenableFuture
import de.lennart.embyfuse.data.AbsApi
import de.lennart.embyfuse.data.AbsChapter
import de.lennart.embyfuse.data.AbsPlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class NowPlaying(
    val itemId: String,
    val episodeId: String?,
    val title: String,
    val author: String?,
    val coverUrl: String,
    val chapters: List<AbsChapter>,
    val duration: Double,
    val sessionId: String,
    val offsets: List<Double>,
)

/** Audiobook/podcast playback; the player lives in the app so it keeps going when screens change. */
class AudioController(private val context: Context, private val abs: AbsApi, private val scope: CoroutineScope) {
    val player: ExoPlayer by lazy {
        ExoPlayer.Builder(context).setMediaSourceFactory(context.container.mediaSourceFactory()).setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true,
            )
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) startSyncLoop() else syncNow()
                }
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) syncNow()
                }
            })
        }
    }

    val now = MutableStateFlow<NowPlaying?>(null)
    val error = MutableStateFlow<String?>(null)
    val sleepEndsAt = MutableStateFlow<Long?>(null)

    // Connecting a controller binds the service, which is what makes Media3 post the notification and lock screen tile.
    private var controller: ListenableFuture<MediaController>? = null
    private var syncJob: Job? = null
    private var sleepJob: Job? = null
    private var lastSyncPos = 0.0

    /** Position in the whole book, in seconds. */
    fun position(): Double {
        val n = now.value ?: return 0.0
        val idx = player.currentMediaItemIndex.coerceIn(0, (n.offsets.size - 1).coerceAtLeast(0))
        return (n.offsets.getOrElse(idx) { 0.0 }) + player.currentPosition / 1000.0
    }

    fun seekTo(seconds: Double) {
        val n = now.value ?: return
        val target = seconds.coerceIn(0.0, n.duration)
        val idx = n.offsets.indexOfLast { it <= target }.coerceAtLeast(0)
        player.seekTo(idx, ((target - n.offsets[idx]) * 1000).toLong())
    }

    fun skip(seconds: Double) = seekTo(position() + seconds)

    fun setSpeed(speed: Float) { player.playbackParameters = PlaybackParameters(speed) }

    fun toggle() { if (player.isPlaying) player.pause() else player.play() }

    fun setSleep(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null) { sleepEndsAt.value = null; return }
        val end = System.currentTimeMillis() + minutes * 60_000L
        sleepEndsAt.value = end
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            player.pause()
            sleepEndsAt.value = null
        }
    }

    fun start(itemId: String, episodeId: String? = null, startAt: Double? = null) {
        if (now.value?.itemId == itemId && now.value?.episodeId == episodeId) {
            startAt?.let { seekTo(it) }
            player.play(); return
        }
        scope.launch {
            error.value = null
            runCatching {
                stopInternal()
                val p = abs.startPlay(itemId, episodeId)
                load(itemId, episodeId, p)
                startAt?.let { seekTo(it) }
            }.onFailure { error.value = it.message ?: "Wiedergabe fehlgeschlagen" }
        }
    }

    /** Builds the track list for a started session and publishes [now]; the caller hands the items to the player. */
    private fun buildItems(itemId: String, episodeId: String?, p: AbsPlay): List<MediaItem> {
        val cover = abs.coverUrl(itemId, 600)
        val meta = MediaMetadata.Builder().setTitle(p.title).setArtist(p.author)
            .setArtworkUri(CoverProvider.uri(context, itemId)).build()
        now.value = NowPlaying(itemId, episodeId, p.title, p.author, cover, p.chapters, p.duration, p.sessionId, p.tracks.map { it.startOffset })
        lastSyncPos = p.startTime
        return p.tracks.mapIndexed { i, t ->
            MediaItem.Builder().setMediaId("track:$itemId:$i").setUri(t.url).setMediaMetadata(meta).build()
        }
    }

    /** For controllers (e.g. Android Auto) that ask the session to play a browse item. */
    suspend fun resolve(itemId: String, episodeId: String?): MediaSession.MediaItemsWithStartPosition {
        if (now.value != null) syncNow(close = true)
        val p = abs.startPlay(itemId, episodeId)
        val items = buildItems(itemId, episodeId, p)
        val offsets = p.tracks.map { it.startOffset }
        val idx = offsets.indexOfLast { it <= p.startTime }.coerceAtLeast(0)
        return MediaSession.MediaItemsWithStartPosition(items, idx, ((p.startTime - offsets[idx]) * 1000).toLong())
    }

    private fun load(itemId: String, episodeId: String?, p: AbsPlay) {
        player.setMediaItems(buildItems(itemId, episodeId, p))
        player.prepare()
        lastSyncPos = p.startTime
        seekTo(p.startTime)
        player.play()
        context.startService(Intent(context, AudioService::class.java))
        if (controller == null) {
            controller = MediaController.Builder(context, SessionToken(context, ComponentName(context, AudioService::class.java))).buildAsync()
        }
    }

    private fun startSyncLoop() {
        syncJob?.cancel()
        syncJob = scope.launch {
            while (true) {
                delay(15_000)
                syncNow()
            }
        }
    }

    private fun syncNow(close: Boolean = false) {
        val n = now.value ?: return
        val pos = position()
        val listened = (pos - lastSyncPos).coerceIn(0.0, 3600.0)
        lastSyncPos = pos
        scope.launch { abs.sync(n.sessionId, pos, listened, n.duration, close) }
        if (!player.isPlaying) syncJob?.cancel()
    }

    private fun stopInternal() {
        if (now.value != null) syncNow(close = true)
        syncJob?.cancel()
        player.stop()
        player.clearMediaItems()
        now.value = null
    }

    fun stop() {
        stopInternal()
        setSleep(null)
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        context.stopService(Intent(context, AudioService::class.java))
    }
}
