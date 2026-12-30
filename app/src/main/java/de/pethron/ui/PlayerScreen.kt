package de.pethron.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.Audiotrack
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import kotlinx.coroutines.flow.first
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import de.pethron.AppContainer
import de.pethron.container
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import de.pethron.data.BaseItem
import de.pethron.data.BifIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import de.pethron.data.MediaStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private class Prepared(
    val item: BaseItem,
    val sourceId: String,
    val playSessionId: String?,
    val media: MediaItem,
    val hlsFor: ((audio: Int?, burnSub: Int?) -> MediaItem)?,
    val streams: List<MediaStream>,
    val startMs: Long,
    val offline: Boolean,
    val live: Boolean = false,
    val liveStreamId: String? = null,
    val initialAudio: Int? = null,
    val initialSub: Int? = null,
    val startsHls: Boolean = false,
    val initialBurn: Int? = null,
    val directFor: ((sub: Int?) -> MediaItem)? = null,
    val hasSubCfg: (Int) -> Boolean = { false },
    val setTextSub: (Int?) -> Unit = {},
)

private fun metadata(item: BaseItem) = MediaMetadata.Builder()
    .setTitle(item.name)
    .setSubtitle(item.seriesName)
    .build()

private suspend fun prepareLive(c: AppContainer, id: String): Prepared {
    val item = c.api.item(id)
    val info = c.api.livePlaybackInfo(id)
    val src = info.mediaSources.firstOrNull() ?: error("Kein Livestream verfügbar")
    val url = src.transcodingUrl?.let { c.api.absoluteStream(it) } ?: c.api.liveHlsUrl(id, src.id, src.liveStreamId)
    val media = MediaItem.Builder().setUri(url).setMediaId(id).setMimeType(MimeTypes.APPLICATION_M3U8)
        .setMediaMetadata(metadata(item)).build()
    return Prepared(item, src.id, info.playSessionId, media, null, emptyList(), 0L, false, true, src.liveStreamId)
}

private class BifResult(val index: BifIndex?, val error: String?)

private suspend fun loadBif(context: Context, c: AppContainer, id: String, sourceId: String): BifResult = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "bif").apply { mkdirs() }
    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
    val file = File(dir, "$id.bif")
    if (file.exists()) BifIndex.open(file)?.let { return@withContext BifResult(it, null) }
    val tmp = File(dir, "$id.part")
    val errors = mutableListOf<String>()
    var invalid = 0
    try {
        for (w in listOf<Int?>(null, 320, 240, 480, 640, 160, 400, 200)) {
            val err = runCatching { c.api.download(c.api.bifUrl(id, w, sourceId), tmp) { _, _ -> } }.exceptionOrNull()
            if (err != null) { errors += "${w ?: "-"}: ${err.message}"; continue }
            val idx = BifIndex.open(tmp)
            if (idx != null) {
                idx.close()
                tmp.renameTo(file)
                BifIndex.open(file)?.let { return@withContext BifResult(it, null) }
            }
            errors += "${w ?: "-"}: ungültige BIF (${tmp.length()} B)"
            if (++invalid >= 2) break // downloads succeeded but content is unusable; more full downloads won't help
        }
        android.util.Log.w("EmbyFuse", "BIF failed for $id: $errors")
        BifResult(null, errors.take(3).joinToString(" | "))
    } finally {
        tmp.delete()
    }
}

private suspend fun prepare(c: AppContainer, id: String, fromStart: Boolean, live: Boolean): Prepared {
    if (live) return prepareLive(c, id)
    val local = c.downloads.localFile(id)
    val item = runCatching { c.api.item(id) }.getOrNull()
        ?: if (local != null) BaseItem(id = id, name = c.downloads.entry(id)?.name.orEmpty()) else error("Titel nicht erreichbar")
    val startMs = if (fromStart) 0L else (item.userData?.playbackPositionTicks ?: 0L) / 10_000L

    if (local != null) {
        val media = MediaItem.Builder().setUri(Uri.fromFile(local)).setMediaId(id).setMediaMetadata(metadata(item)).build()
        return Prepared(item, c.downloads.entry(id)!!.sourceId, null, media, null, emptyList(), startMs, offline = true)
    }

    val info = c.api.playbackInfo(id)
    val source = info.mediaSources.firstOrNull { it.id == c.versionChoice[id] }
        ?: info.mediaSources.firstOrNull() ?: error("Keine Medienquelle gefunden")
    // Every text subtitle is side-loaded (the server converts embedded ones), so they can be picked by stream index.
    val subCfg = source.mediaStreams.filter { it.type == "Subtitle" && (it.isTextSubtitle || it.isExternal) }.associate { s ->
        val (ext, mime) = when (s.codec?.lowercase()) {
            "ass" -> "ass" to MimeTypes.TEXT_SSA
            "ssa" -> "ssa" to MimeTypes.TEXT_SSA
            "vtt", "webvtt" -> "vtt" to MimeTypes.TEXT_VTT
            else -> "srt" to MimeTypes.APPLICATION_SUBRIP
        }
        s.index to MediaItem.SubtitleConfiguration.Builder(Uri.parse(c.api.subtitleUrl(id, source.id, s.index, ext)))
            .setId("sub${s.index}")
            .setMimeType(mime)
            .setLanguage(s.language)
            .setLabel(s.displayTitle ?: s.language)
            .build()
    }
    // Only the chosen subtitle is side-loaded: every extra one makes the server extract it from the (huge) file
    // and delays the start of playback. Others are loaded on demand (see PlayerContent).
    val plan = resolveTracks(source.mediaStreams, c.choices[id] ?: item.seriesId?.let { c.choices[it] })
    val burnSub = if (plan.burn) plan.sub else null
    val firstText = if (plan.burn) null else plan.sub
    val directFor = { sub: Int? ->
        MediaItem.Builder()
            .setUri(c.api.streamUrl(id, source.id, source.container)).setMediaId(id)
            .setSubtitleConfigurations(listOfNotNull(sub?.let { subCfg[it] })).setMediaMetadata(metadata(item)).build()
    }
    var textSub: Int? = firstText
    val hlsFor = { audio: Int?, burn: Int? ->
        MediaItem.Builder()
            .setUri(c.api.hlsUrl(id, source.id, info.playSessionId, audio, burn)).setMediaId(id)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setSubtitleConfigurations(listOfNotNull(textSub?.let { subCfg[it] })).setMediaMetadata(metadata(item)).build()
    }
    return Prepared(
        item, source.id, info.playSessionId, if (burnSub != null) hlsFor(plan.audio, burnSub) else directFor(firstText),
        hlsFor, source.mediaStreams, startMs, offline = false,
        directFor = directFor, hasSubCfg = { subCfg.containsKey(it) }, setTextSub = { textSub = it },
        initialAudio = plan.audio, initialSub = if (plan.burn) null else plan.sub,
        startsHls = burnSub != null, initialBurn = burnSub,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun PlayerScreen(itemId: String, fromStart: Boolean, live: Boolean = false, onSwitch: (String) -> Unit = {}, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.container

    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val window = activity?.window
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val state by produceState<Load<Prepared>>(Load.Loading, itemId) {
        value = try {
            Load.Ok(prepare(c, itemId, fromStart, live))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Err(e)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val s = state) {
            Load.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Accent)
            is Load.Err -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Wiedergabe nicht möglich: ${s.error.message}")
                TextButton(onClick = onBack) { Text("Zurück") }
            }
            is Load.Ok -> PlayerContent(s.value, c, onSwitch, onBack)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerContent(p: Prepared, c: AppContainer, onSwitch: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val exo = remember {
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(30_000, 60_000, 1_500, 3_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setLoadControl(loadControl)
            .setMediaSourceFactory(c.mediaSourceFactory()).build().apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            setMediaItem(p.media, p.startMs)
            prepare()
            playWhenReady = true
        }
    }
    var isPlaying by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var error by remember { mutableStateOf<String?>(null) }
    var hlsMode by remember { mutableStateOf(p.startsHls) }
    var audioHls by remember { mutableStateOf(if (p.startsHls) p.initialAudio else null) }
    var subSel by remember { mutableStateOf(p.initialBurn ?: p.initialSub) }
    var loadedSub by remember { mutableStateOf(if (p.initialBurn == null) p.initialSub else null) }
    var prefAudioDone by remember { mutableStateOf(p.initialAudio == null || p.startsHls) }
    var burn by remember { mutableStateOf(p.initialBurn != null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var bif by remember { mutableStateOf<BifIndex?>(null) }
    LaunchedEffect(Unit) {
        if (!p.offline && !p.live) {
            // The preview file can be large; fetching it while the video starts would compete for bandwidth.
            androidx.compose.runtime.snapshotFlow { buffering }.first { !it }
            kotlinx.coroutines.delay(5_000)
            val r = runCatching { loadBif(context, c, p.item.id, p.sourceId) }.getOrElse { BifResult(null, it.message) }
            bif = r.index
            if (r.index == null) android.util.Log.w("EmbyFuse", "No BIF: ${r.error}")
        }
    }
    DisposableEffect(bif) {
        val opened = bif
        onDispose { opened?.close() }
    }

    // Reloads the stream through the server (transcoding) with the chosen audio track / burned-in subtitle.
    fun switchHls(audio: Int?, burnSub: Int?) {
        val make = p.hlsFor ?: return
        hlsMode = true; audioHls = audio; burn = burnSub != null
        exo.setMediaItem(make(audio, burnSub), exo.currentPosition.coerceAtLeast(p.startMs))
        exo.prepare(); exo.play()
    }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var controls by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    var showTracks by remember { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    // Previous/next episode ids within the series (null at the ends or for non-episodes).
    val neighbours by produceState<Pair<String?, String?>>(null to null, p.item.id) {
        val sid = p.item.seriesId
        if (p.item.type == "Episode" && sid != null && !p.offline) {
            val eps = runCatching { c.api.episodes(sid, null) }.getOrNull().orEmpty()
            val i = eps.indexOfFirst { it.id == p.item.id }
            if (i >= 0) value = eps.getOrNull(i - 1)?.id to eps.getOrNull(i + 1)?.id
        }
    }
    var showStats by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1f) }
    val cast = remember(p.item) { p.item.people.filter { it.type == "Director" || it.type == "Actor" || it.type == "GuestStar" || it.type == "Writer" } }

    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(state: Int) { buffering = state == Player.STATE_BUFFERING }
            override fun onTracksChanged(t: Tracks) { tracks = t }
            override fun onPlayerError(e: PlaybackException) {
                // Direct play failed (unsupported codec/container) -> let the server transcode.
                if (!hlsMode && p.hlsFor != null) switchHls(audioHls, if (burn) subSel else null)
                else error = e.message ?: "Unbekannter Fehler"
            }
        }
        exo.addListener(listener)
        onDispose {
            exo.removeListener(listener)
            val last = exo.currentPosition
            exo.release()
            c.scope.launch {
                if (p.live) p.liveStreamId?.let { runCatching { c.api.closeLive(it) } }
                else if (!p.offline) runCatching {
                    c.api.report("/Stopped", p.item.id, p.sourceId, last, p.playSessionId, true)
                }
                c.refresh.value++
            }
        }
    }

    LaunchedEffect(exo) {
        while (true) {
            pos = exo.currentPosition
            dur = exo.duration.coerceAtLeast(0L)
            delay(500)
        }
    }
    LaunchedEffect(exo) {
        if (p.offline || p.live) return@LaunchedEffect
        runCatching { c.api.report("", p.item.id, p.sourceId, p.startMs, p.playSessionId, false) }
        while (true) {
            delay(10_000)
            runCatching {
                c.api.report("/Progress", p.item.id, p.sourceId, exo.currentPosition, p.playSessionId, !exo.isPlaying)
            }
        }
    }
    fun selectAudio(g: Tracks.Group) {
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)).build()
    }

    // No decodable video -> transcode on the server.
    LaunchedEffect(tracks) {
        val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        if (!hlsMode && !p.live && !p.offline && p.hlsFor != null && video.isNotEmpty() && video.none { it.isTrackSupported(0) }) {
            notice = "Videoformat wird nicht unterstützt – Server-Transcoding aktiv"
            switchHls(p.initialAudio, if (burn) subSel else null)
        }
    }
    // Audio codec not supported by the device (e.g. DTS/TrueHD) -> would be silent, so let the server transcode.
    LaunchedEffect(tracks) {
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (!prefAudioDone && audio.isNotEmpty()) {
            prefAudioDone = true
            val k = p.streams.filter { it.type == "Audio" }.indexOfFirst { it.index == p.initialAudio }
            val g = audio.getOrNull(k)
            if (k >= 0) {
                if (g != null && g.isTrackSupported(0)) { if (!g.isSelected) selectAudio(g); return@LaunchedEffect }
                if (p.hlsFor != null) { switchHls(p.initialAudio, if (burn) subSel else null); return@LaunchedEffect }
            }
        }
        if (!hlsMode && audio.isNotEmpty() && audio.none { it.isSelected }) {
            if (p.hlsFor != null) {
                notice = "Tonformat wird nicht unterstützt – Server-Transcoding aktiv"
                switchHls(null, if (burn) subSel else null)
            } else notice = "Tonformat wird auf diesem Gerät nicht unterstützt"
        }
    }
    // Apply the chosen text subtitle (side-loaded tracks are identified by "sub<serverIndex>").
    LaunchedEffect(tracks, subSel, burn) {
        if (p.offline) return@LaunchedEffect
        val want = subSel
        if (!burn && want != null && want != loadedSub && p.hasSubCfg(want)) {
            loadedSub = want
            p.setTextSub(want)
            val item = if (hlsMode) p.hlsFor?.invoke(audioHls, null) else p.directFor?.invoke(want)
            if (item != null) {
                exo.setMediaItem(item, exo.currentPosition)
                exo.prepare(); exo.play()
                return@LaunchedEffect
            }
        }
        val group = if (burn) null else subSel?.let { i ->
            tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.getTrackFormat(0).id?.endsWith("sub$i") == true }
        }
        val params = exo.trackSelectionParameters.buildUpon()
        if (group == null) params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        else if (!group.isSelected) params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        else return@LaunchedEffect
        exo.trackSelectionParameters = params.build()
    }
    LaunchedEffect(notice) { if (notice != null) { delay(5000); notice = null } }
    LaunchedEffect(controls, touch, isPlaying) {
        if (controls && isPlaying) { delay(4000); controls = false }
    }

    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    var seekFocused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { rootFocus.requestFocus() }
    // Controls shown -> focus the play button so the D-pad works on them.
    LaunchedEffect(controls) { if (controls) runCatching { playFocus.requestFocus() } else runCatching { rootFocus.requestFocus() } }
    BackHandler(enabled = controls) { controls = false }

    // Emby stores intro markers as chapters of type IntroStart / IntroEnd.
    val introStart = remember(p.item) { p.item.chapters.firstOrNull { it.markerType == "IntroStart" }?.startTicks?.div(10_000L) }
    val introEnd = remember(p.item) { p.item.chapters.firstOrNull { it.markerType == "IntroEnd" }?.startTicks?.div(10_000L) }
    val introVisible = !p.live && introStart != null && introEnd != null && introEnd > introStart && pos >= introStart - 500 && pos < introEnd - 1000
    fun skipIntro() { introEnd?.let { exo.seekTo(it); touch++ } }

    fun seekBy(ms: Long) {
        val max = if (exo.duration > 0) exo.duration else Long.MAX_VALUE
        exo.seekTo((exo.currentPosition + ms).coerceIn(0L, max))
    }

    Box(
        Modifier.fillMaxSize().focusRequester(rootFocus).focusable().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            touch++
            if (introVisible && !controls && (e.key == Key.DirectionCenter || e.key == Key.Enter)) { skipIntro(); return@onPreviewKeyEvent true }
            when (e.key) {
                Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                    if (exo.isPlaying) exo.pause() else exo.play(); controls = true; true
                }
                Key.MediaFastForward -> { seekBy(30_000); controls = true; true }
                Key.MediaRewind -> { seekBy(-30_000); controls = true; true }
                else -> if (!controls) when (e.key) {
                    Key.DirectionLeft -> { seekBy(-10_000); controls = true; true }
                    Key.DirectionRight -> { seekBy(10_000); controls = true; true }
                    Key.DirectionCenter, Key.Enter, Key.DirectionUp, Key.DirectionDown -> { controls = true; true }
                    else -> false
                } else false
            }
        },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    player = exo
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controls = !controls; touch++ },
                    onDoubleTap = { o ->
                        val delta = if (o.x < size.width / 2) -10_000L else 10_000L
                        val max = if (exo.duration > 0) exo.duration else Long.MAX_VALUE
                        exo.seekTo((exo.currentPosition + delta).coerceIn(0L, max))
                        controls = true; touch++
                    },
                )
            }
        )

        notice?.let {
            Text(it, Modifier.align(Alignment.TopCenter).padding(top = 16.dp).background(Color(0xCC000000)).padding(8.dp), fontSize = 13.sp)
        }

        dragging?.let { f ->
            val ms = (f * dur).toLong()
            val chapters = p.item.chapters
            val idx = chapters.indexOfLast { it.startTicks / 10_000L <= ms }
            val tag = chapters.getOrNull(idx)?.imageTag
            BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 76.dp, start = 16.dp, end = 16.dp)) {
                val w = 180.dp
                val x = ((maxWidth - w) * f).coerceIn(0.dp, maxWidth - w)
                Column(Modifier.offset(x = x).width(w), horizontalAlignment = Alignment.CenterHorizontally) {
                    val frameIdx = bif?.indexAt(ms)
                    val frame by produceState<android.graphics.Bitmap?>(null, bif, frameIdx) {
                        val b = bif
                        if (b != null && frameIdx != null) {
                            val f = withContext(Dispatchers.IO) { b.frame(frameIdx) }
                            if (f != null) value = f
                            else b.lastError?.let { android.util.Log.w("EmbyFuse", it) }
                        }
                    }
                    val fb = frame
                    if (fb != null) Image(
                        fb.asImageBitmap(), null,
                        Modifier.fillMaxWidth().aspectRatio(fb.width.toFloat() / fb.height).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop,
                    ) else if (tag != null) AsyncImage(
                        c.api.chapterImageUrl(p.item.id, idx, tag), null,
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color.DarkGray),
                        contentScale = ContentScale.Crop,
                    )
                    Text(formatTime(ms), Modifier.background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 13.sp)
                    chapters.getOrNull(idx)?.name?.let { Text(it, fontSize = 11.sp, maxLines = 1, color = Color(0xFFCCCCCC)) }
                }
            }
        }

        if (buffering) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Accent)

        error?.let {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Wiedergabefehler: $it")
                TextButton(onClick = onBack) { Text("Zurück") }
            }
        }

        if (introVisible) Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = if (controls) 110.dp else 40.dp)
                .tvFocus(RoundedCornerShape(8.dp), inset = 2.dp)
                .clip(RoundedCornerShape(8.dp)).background(Color(0xDD202020))
                .clickable { skipIntro() }.padding(horizontal = 20.dp, vertical = 12.dp),
        ) { Text("Intro überspringen", color = Color.White, fontWeight = FontWeight.Bold) }

        if (showStats) PlaybackStats(
            exo,
            when {
                p.offline -> "Offline-Datei"
                hlsMode || p.live -> "Transcodierung (HLS)"
                else -> "Direct Play"
            },
            Modifier.align(Alignment.TopStart).padding(top = 72.dp, start = 16.dp),
        )

        AnimatedVisibility(controls, Modifier.fillMaxSize(), enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
            Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = Color.White) }
                    Column(Modifier.weight(1f)) {
                        val logo = c.api.logoUrl(p.item, 400)
                        if (logo != null) AsyncImage(
                            logo, p.item.seriesName ?: p.item.name, Modifier.heightIn(max = 36.dp).fillMaxWidth(0.6f),
                            contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                        ) else Text(p.item.seriesName ?: p.item.name, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                        if (p.item.type == "Episode") Text(
                            listOfNotNull(p.item.episodeLabel, p.item.name).joinToString(" · "),
                            maxLines = 1, color = Color(0xFFCCCCCC),
                        )
                    }
                    if (!hlsMode && !p.live && p.hlsFor != null) TextButton(onClick = {
                        notice = "Server-Transcoding gestartet"
                        switchHls(p.initialAudio, if (burn) subSel else null); touch++
                    }) { Text("Probleme bei Video oder Ton?", color = Color.White, fontSize = 13.sp) }
                    if (cast.isNotEmpty()) IconButton(onClick = { showCast = true }) { Icon(Icons.Default.People, "Besetzung", tint = Color.White) }
                    IconButton(onClick = { showStats = !showStats; touch++ }) {
                        Icon(Icons.Default.Info, "Statistiken", tint = if (showStats) Accent else Color.White)
                    }
                    IconButton(onClick = { showTracks = true }) { Icon(Icons.Default.Subtitles, "Audio und Untertitel", tint = Color.White) }
                }
                Row(
                    Modifier.align(Alignment.Center).onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && !p.live) {
                            touch++; runCatching { seekFocus.requestFocus() }; true
                        } else false
                    },
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    neighbours.first?.let { prev ->
                        IconButton(onClick = { onSwitch(prev) }, Modifier.size(56.dp)) {
                            Icon(Icons.Default.SkipPrevious, "Vorherige Folge", Modifier.size(40.dp), tint = Color.White)
                        }
                    }
                    IconButton(onClick = { exo.seekTo((exo.currentPosition - 10_000).coerceAtLeast(0)); touch++ }, Modifier.size(56.dp)) {
                        Icon(Icons.Default.Replay10, "10 s zurück", Modifier.size(40.dp), tint = Color.White)
                    }
                    IconButton(onClick = { if (exo.isPlaying) exo.pause() else exo.play(); touch++ }, Modifier.size(72.dp).focusRequester(playFocus)) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            "Play/Pause", Modifier.size(64.dp), tint = Color.White,
                        )
                    }
                    IconButton(onClick = { exo.seekTo(exo.currentPosition + 10_000); touch++ }, Modifier.size(56.dp)) {
                        Icon(Icons.Default.Forward10, "10 s vor", Modifier.size(40.dp), tint = Color.White)
                    }
                    neighbours.second?.let { next ->
                        IconButton(onClick = { onSwitch(next) }, Modifier.size(56.dp)) {
                            Icon(Icons.Default.SkipNext, "Nächste Folge", Modifier.size(40.dp), tint = Color.White)
                        }
                    }
                }
                if (p.live) Text(
                    "● LIVE", color = Accent, modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
                ) else Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val shown = dragging?.let { (it * dur).toLong() } ?: pos
                    Text(formatTime(shown), fontSize = 12.sp)
                    Slider(
                        value = dragging ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = it; touch++ },
                        onValueChangeFinished = {
                            dragging?.let { exo.seekTo((it * dur).toLong()) }
                            dragging = null
                        },
                        colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            .focusRequester(seekFocus).onFocusChanged { seekFocused = it.isFocused }
                            .border(2.dp, if (seekFocused) Accent else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                            .onPreviewKeyEvent { e ->
                            if (e.key == Key.DirectionUp) {
                                if (e.type == KeyEventType.KeyDown) { touch++; runCatching { playFocus.requestFocus() } }
                                return@onPreviewKeyEvent true
                            }
                            // D-pad seeking; holding the key accelerates.
                            val dir = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                            if (dir == 0) return@onPreviewKeyEvent false
                            if (e.type == KeyEventType.KeyDown) {
                                val rep = e.nativeKeyEvent.repeatCount
                                seekBy(dir * (if (rep > 10) 60_000L else if (rep > 3) 30_000L else 10_000L)); touch++
                            }
                            true
                        },
                    )
                    Text("-" + formatTime((dur - shown).coerceAtLeast(0)), fontSize = 12.sp)
                }
            }
        }
    }

    if (showCast) AlertDialog(
        onDismissRequest = { showCast = false },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { showCast = false }) { Text("Schließen") } },
        title = { Text("Besetzung") },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(cast.size) { i ->
                    val person = cast[i]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (person.imageTag != null) AsyncImage(
                                c.api.imageUrl(person.id, "Primary", person.imageTag, 150), person.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                            ) else Text(person.name.take(1))
                        }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(person.name, maxLines = 1)
                            val sub = if (person.type == "Director") "Regie" else if (person.type == "Writer") "Drehbuch" else person.role
                            if (!sub.isNullOrBlank()) Text(sub, fontSize = 12.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
    )

    if (showTracks) {
        val exoAudio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val audioOpts: List<TrackOpt>
        val subOpts: List<TrackOpt>
        if (p.streams.isNotEmpty()) {
            val serverAudio = p.streams.filter { it.type == "Audio" }
            val defaultAudio = (serverAudio.firstOrNull { it.isDefault } ?: serverAudio.firstOrNull())?.index
            audioOpts = serverAudio.mapIndexed { k, st ->
                val g = exoAudio.getOrNull(k)
                val label = streamLabel(st, k) + if (!hlsMode && (g == null || !g.isTrackSupported(0))) "  (Transcodierung)" else ""
                TrackOpt(label, if (hlsMode) (audioHls ?: defaultAudio) == st.index else g?.isSelected == true) {
                    if (!hlsMode && g != null && g.isTrackSupported(0)) selectAudio(g)
                    else switchHls(st.index, if (burn) subSel else null)
                }
            }
            val subStreams = p.streams.filter { it.type == "Subtitle" }
            subOpts = listOf(TrackOpt("Aus", subSel == null) {
                val wasBurn = burn; subSel = null
                if (wasBurn) switchHls(audioHls, null)
            }) + subStreams.mapIndexed { k, st ->
                val textual = st.isTextSubtitle || st.isExternal
                TrackOpt(streamLabel(st, k) + if (!textual) "  (eingebrannt)" else "", subSel == st.index) {
                    if (textual) {
                        val wasBurn = burn; subSel = st.index
                        if (wasBurn) switchHls(audioHls, null)
                    } else { subSel = st.index; switchHls(audioHls, st.index) }
                }
            }
        } else {
            // Offline file: only what the player itself knows.
            audioOpts = exoAudio.flatMap { g ->
                (0 until g.length).filter { g.isTrackSupported(it) }.map { i ->
                    TrackOpt(trackLabel(g.getTrackFormat(i), i), g.isTrackSelected(i)) { selectAudio(g) }
                }
            }
            val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            subOpts = listOf(TrackOpt("Aus", !tracks.isTypeSelected(C.TRACK_TYPE_TEXT)) {
                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            }) + textGroups.flatMap { g ->
                (0 until g.length).filter { g.isTrackSupported(it) }.map { i ->
                    TrackOpt(trackLabel(g.getTrackFormat(i), i), g.isTrackSelected(i)) {
                        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                    }
                }
            }
        }
        TrackDialog(audioOpts, subOpts, speed, onSpeed = { speed = it; exo.setPlaybackSpeed(it) }, onDismiss = { showTracks = false })
    }
}

private class TrackOpt(val label: String, val selected: Boolean, val onSelect: () -> Unit)

fun streamLabel(st: MediaStream, k: Int): String {
    val base = st.displayTitle?.takeIf { it.isNotBlank() }
        ?: st.language?.let { Locale.forLanguageTag(it).displayLanguage }?.takeIf { it.isNotBlank() }
        ?: "Spur ${k + 1}"
    return base
}

private fun formatTime(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s % 60) else "%02d:%02d".format(m, s % 60)
}

private fun trackLabel(f: Format, index: Int): String {
    val lang = f.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).displayLanguage }?.takeIf { it.isNotBlank() }
    val name = f.label ?: lang ?: "Spur ${index + 1}"
    val extra = buildList {
        if (f.sampleMimeType?.startsWith("audio") == true) {
            f.sampleMimeType?.substringAfter('/')?.uppercase()?.let { add(it) }
            if (f.channelCount > 0) add("${f.channelCount}ch")
        }
    }
    return if (extra.isEmpty()) name else "$name (${extra.joinToString(", ")})"
}

@Composable
private fun TrackDialog(
    audio: List<TrackOpt>, subs: List<TrackOpt>, speed: Float, onSpeed: (Float) -> Unit, onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fertig") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Tonspur", style = MaterialTheme.typography.titleSmall, color = Accent)
                if (audio.isEmpty()) Text("Keine Tonspur gefunden", color = Color.Gray)
                audio.forEach { TrackRow(it.label, it.selected, it.onSelect) }
                Text("Untertitel", style = MaterialTheme.typography.titleSmall, color = Accent, modifier = Modifier.padding(top = 12.dp))
                subs.forEach { TrackRow(it.label, it.selected, it.onSelect) }
                Text("Geschwindigkeit", style = MaterialTheme.typography.titleSmall, color = Accent, modifier = Modifier.padding(top = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(0.5f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                        TextButton(onClick = { onSpeed(s) }) {
                            Text("${s}x", color = if (s == speed) Accent else Color.White)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Text(label)
    }
}
