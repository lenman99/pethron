package de.lennart.embyfuse.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import de.lennart.embyfuse.container
import kotlinx.coroutines.delay

/** Plays the item's theme song (if the server has one) while the detail page is visible. */
@Composable
fun ThemeMusic(itemId: String) {
    if (!AppColors.themeMusic) return
    val context = LocalContext.current
    val c = context.container
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(itemId) {
        ExoPlayer.Builder(context).setMediaSourceFactory(c.mediaSourceFactory()).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true,
            )
        }
    }
    DisposableEffect(player) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) player.pause()
            else if (e == Lifecycle.Event.ON_START && player.mediaItemCount > 0) player.play()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); player.release() }
    }
    LaunchedEffect(player) {
        val song = runCatching { c.api.themeSongs(itemId).firstOrNull() }.getOrNull() ?: return@LaunchedEffect
        player.setMediaItem(MediaItem.fromUri(c.api.audioUrl(song.id)))
        player.prepare()
        player.play()
        for (i in 1..20) { player.volume = 0.4f * i / 20; delay(100) }
    }
}
