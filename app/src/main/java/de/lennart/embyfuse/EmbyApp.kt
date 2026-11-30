package de.lennart.embyfuse

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import de.lennart.embyfuse.data.AuthInterceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import de.lennart.embyfuse.data.DownloadCenter
import de.lennart.embyfuse.data.EmbyApi
import de.lennart.embyfuse.data.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

class AppContainer(private val context: Context) {
    val session = SessionStore(context)
    val api = EmbyApi(session)
    val seerr = de.lennart.embyfuse.data.SeerrApi(de.lennart.embyfuse.data.SeerrStore(context, session))
    val seerrOn = MutableStateFlow(seerr.configured)
    val abs = de.lennart.embyfuse.data.AbsApi(de.lennart.embyfuse.data.AbsStore(context, session)) { session.deviceId }
    val absOn = MutableStateFlow(abs.configured)
    val downloads = DownloadCenter(context)

    /** Shared client for images and media; credentials are attached per host as headers, never in URLs. */
    val mediaClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .addNetworkInterceptor(AuthInterceptor { api.authRules() + abs.authRules() })
        .build()

    @OptIn(UnstableApi::class)
    fun mediaSourceFactory(): MediaSource.Factory =
        DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(mediaClient)))
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val audio = de.lennart.embyfuse.audio.AudioController(context.applicationContext, abs, scope)

    val isAdmin = MutableStateFlow(session.isAdmin)
    val liveTvOn = MutableStateFlow(session.liveTv)

    /** Bumped after playback / state changes so lists reload. */
    val refresh = MutableStateFlow(0)

    /** Audio/subtitle picks from the detail page, keyed by item or series id. */
    /** Chosen version (MediaSource id) per item. */
    val versionChoice = mutableMapOf<String, String>()
    val choices = mutableMapOf<String, de.lennart.embyfuse.ui.PlaybackChoice>()
}

class EmbyApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this).okHttpClient(container.mediaClient).crossfade(350).build()

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as EmbyApp).container
