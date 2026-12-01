@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package de.lennart.embyfuse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import kotlinx.coroutines.delay
import java.util.Locale

private fun mbit(bps: Int) = if (bps > 0) String.format(Locale.US, "%.1f Mbit/s", bps / 1_000_000f) else "–"

private fun hdr(f: Format): String? = when (f.colorInfo?.colorTransfer) {
    C.COLOR_TRANSFER_ST2084 -> "HDR10"
    C.COLOR_TRANSFER_HLG -> "HLG"
    else -> null
}

/** "Stats for nerds"-style overlay with live data from the player. */
@Composable
fun PlaybackStats(exo: ExoPlayer, method: String, modifier: Modifier = Modifier) {
    var dropped by remember { mutableIntStateOf(0) }
    var bandwidth by remember { mutableLongStateOf(0L) }
    var vDec by remember { mutableStateOf("") }
    var aDec by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }

    DisposableEffect(exo) {
        val l = object : AnalyticsListener {
            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                dropped += droppedFrames
            }
            override fun onBandwidthEstimate(eventTime: AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
                bandwidth = bitrateEstimate
            }
            override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                vDec = decoderName
            }
            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                aDec = decoderName
            }
        }
        exo.addAnalyticsListener(l)
        onDispose { exo.removeAnalyticsListener(l) }
    }
    LaunchedEffect(exo) { while (true) { delay(1000); tick++ } }

    @Suppress("UNUSED_EXPRESSION") tick
    val v = exo.videoFormat
    val a = exo.audioFormat
    val lines = buildList {
        add("Methode: $method")
        add("Status: ${when (exo.playbackState) { 1 -> "IDLE"; 2 -> "BUFFERING"; 3 -> "READY"; else -> "ENDED" }}" +
            (exo.playerError?.let { " – ${it.errorCodeName}" } ?: ""))
        if (v != null) {
            add(
                "Video: ${v.sampleMimeType?.substringAfter('/')?.uppercase().orEmpty()} ${v.width}×${v.height}" +
                    (if (v.frameRate > 0) " @ ${"%.2f".format(Locale.US, v.frameRate)} fps" else "") +
                    (hdr(v)?.let { " $it" } ?: ""),
            )
            add("Video-Bitrate: ${mbit(if (v.averageBitrate > 0) v.averageBitrate else v.bitrate)}")
            if (v.codecs != null) add("Codec: ${v.codecs}")
        } else add("Video: –")
        if (a != null) {
            add(
                "Audio: ${a.sampleMimeType?.substringAfter('/')?.uppercase().orEmpty()} ${a.channelCount} Kanäle" +
                    (if (a.sampleRate > 0) ", ${a.sampleRate / 1000f} kHz" else ""),
            )
            if (a.bitrate > 0) add("Audio-Bitrate: ${mbit(a.bitrate)}")
        }
        if (vDec.isNotEmpty()) add("Video-Decoder: $vDec")
        if (aDec.isNotEmpty()) add("Audio-Decoder: $aDec")
        add("Puffer: ${exo.totalBufferedDuration / 1000} s")
        add("Netzwerk: ${if (bandwidth > 0) mbit(bandwidth.toInt().coerceAtLeast(0).let { if (bandwidth > Int.MAX_VALUE) Int.MAX_VALUE else it }) else "–"}")
        add("Verworfene Frames: $dropped")
        add("Geschwindigkeit: ${exo.playbackParameters.speed}×")
    }
    Column(modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xCC000000)).padding(10.dp)) {
        lines.forEach { Text(it, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color.White) }
    }
}
