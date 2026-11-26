package de.lennart.embyfuse

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import de.lennart.embyfuse.data.DownloadCenter
import de.lennart.embyfuse.data.EmbyApi
import de.lennart.embyfuse.data.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

class AppContainer(context: Context) {
    val session = SessionStore(context)
    val api = EmbyApi(session)
    val seerr = de.lennart.embyfuse.data.SeerrApi(de.lennart.embyfuse.data.SeerrStore(context, session))
    val seerrOn = MutableStateFlow(seerr.configured)
    val abs = de.lennart.embyfuse.data.AbsApi(de.lennart.embyfuse.data.AbsStore(context, session)) { session.deviceId }
    val absOn = MutableStateFlow(abs.configured)
    val downloads = DownloadCenter(context)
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
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this).crossfade(350).build()

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as EmbyApp).container
