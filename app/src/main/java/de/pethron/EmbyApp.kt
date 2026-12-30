package de.pethron

import de.pethron.ui.isTv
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
import de.pethron.data.AuthInterceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import de.pethron.data.DownloadCenter
import de.pethron.data.EmbyApi
import de.pethron.data.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

class AppContainer(private val context: Context) {
    val session = SessionStore(context)
    val api = EmbyApi(session)
    val seerr = de.pethron.data.SeerrApi(de.pethron.data.SeerrStore(context, session))
    val seerrOn = MutableStateFlow(seerr.configured)
    val abs = de.pethron.data.AbsApi(de.pethron.data.AbsStore(context, session)) { session.deviceId }
    val absOn = MutableStateFlow(abs.configured)
    val downloads = DownloadCenter(context)
    val updater = de.pethron.data.Updater(context)

    /** Shared client for images and media; credentials are attached per host as headers, never in URLs. */
    val mediaClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .addNetworkInterceptor(AuthInterceptor { api.authRules() + abs.authRules() })
        .build()

    @OptIn(UnstableApi::class)
    fun mediaSourceFactory(): MediaSource.Factory =
        DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(mediaClient)))
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val audio = de.pethron.audio.AudioController(context.applicationContext, abs, scope)

    val isAdmin = MutableStateFlow(session.isAdmin)
    val liveTvOn = MutableStateFlow(session.liveTv)

    /** Bumped after playback / state changes so lists reload. */
    val refresh = MutableStateFlow(0)

    /** Audio/subtitle picks from the detail page, keyed by item or series id. */
    /** Chosen version (MediaSource id) per item. */
    val versionChoice = mutableMapOf<String, String>()
    val choices = mutableMapOf<String, de.pethron.ui.PlaybackChoice>()
}

class EmbyApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this).okHttpClient(container.mediaClient).crossfade(if (this.isTv()) 0 else 350).build()

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as EmbyApp).container
