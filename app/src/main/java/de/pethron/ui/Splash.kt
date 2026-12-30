package de.pethron.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val SplashTop = Color(0xFFFFB347)
private val SplashBottom = Color(0xFFFF4D6D)

/** Plays only once per app process, so rotating or returning to the app doesn't replay it. */
object SplashState { var played by androidx.compose.runtime.mutableStateOf(false) }

private fun DrawScope.drawP(stem: Float, bowl: Float) {
    val s = size.height / 48f
    fun pt(x: Float, y: Float) = Offset((x - 35f) * s, (y - 30f) * s)
    val g = Brush.linearGradient(listOf(SplashTop, SplashBottom), Offset.Zero, Offset(size.width, size.height))
    val sh = size.height * stem
    clipRect(0f, size.height - sh, 10f * s, size.height) {
        drawPath(Path().apply { addRect(Rect(pt(35f, 30f), pt(45f, 78f))) }, g)
    }
    val bw = (80f - 50f) * s * bowl
    clipRect(pt(50f, 0f).x, 0f, pt(50f, 0f).x + bw, size.height) {
        val tri = Path().apply {
            fillType = PathFillType.EvenOdd
            moveTo(pt(50f, 30f).x, pt(50f, 30f).y); lineTo(pt(80f, 48f).x, pt(80f, 48f).y); lineTo(pt(50f, 66f).x, pt(50f, 66f).y); close()
            moveTo(pt(57f, 43f).x, pt(57f, 43f).y); lineTo(pt(67f, 48f).x, pt(67f, 48f).y); lineTo(pt(57f, 53f).x, pt(57f, 53f).y); close()
        }
        drawPath(tri, g)
    }
}

/** The wordmark shown in the top bar after the splash has flown there. Text size matches [WORDMARK_SP]. */
const val WORDMARK_SP = 20f

@Composable
fun WordmarkText(modifier: Modifier = Modifier) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val hDp = (WORDMARK_SP * 0.71f).dp
    val hPx = with(density) { hDp.toPx() }
    var baseline by remember { mutableFloatStateOf(hPx) }
    Row(modifier, verticalAlignment = Alignment.Top) {
        Canvas(Modifier.size(hDp * (45f / 48f), hDp)) { drawP(1f, 1f) }
        Text(
            "ethron", Modifier.graphicsLayer { translationY = hPx - baseline },
            style = TextStyle(brush = Brush.verticalGradient(listOf(SplashTop, SplashBottom)), fontSize = WORDMARK_SP.sp, fontWeight = FontWeight.Bold),
            maxLines = 1, softWrap = false, onTextLayout = { baseline = it.getLineBaseline(0) },
        )
    }
}

@Composable
fun Splash(onDone: () -> Unit) {
    val stem = remember { Animatable(0f) }
    val bowl = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val bgAlpha = remember { Animatable(1f) }
    val markAlpha = remember { Animatable(1f) }
    val fly = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch { stem.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
            launch { kotlinx.coroutines.delay(250); bowl.animateTo(1f, tween(500, easing = FastOutSlowInEasing)) }
        }
        kotlinx.coroutines.delay(150)
        reveal.animateTo(1f, tween(900, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)))
        kotlinx.coroutines.delay(550)
        coroutineScope {
            launch { bgAlpha.animateTo(0f, tween(600)) }
            launch { fly.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
        }
        SplashState.played = true
        onDone()
    }

    // The background fades on its own layer; the wordmark above it must not fade with it.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = bgAlpha.value }
            .background(Brush.linearGradient(listOf(Color(0xFF2A1650), Color(0xFF0B0B14)), Offset.Zero, Offset(1600f, 2400f))),
    )
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // The glyph is 45 x 48 units; height of the "P" in dp.
        val h = (maxWidth * 0.13f).coerceAtMost(maxHeight * 0.3f)
        val w = h * (45f / 48f)
        val fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (h / 0.71f).toSp() }
        val hPx = with(androidx.compose.ui.platform.LocalDensity.current) { h.toPx() }
        var baseline by remember { mutableFloatStateOf(hPx) }
        val brush = Brush.verticalGradient(listOf(SplashTop, SplashBottom))

        val density = androidx.compose.ui.platform.LocalDensity.current
        val statusTopPx = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density)
        var rowSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        val target = with(density) { WORDMARK_SP.sp.toPx() } / with(density) { fontSize.toPx() }
        Row(
            Modifier.onSizeChanged { rowSize = it }.graphicsLayer {
                val sc = 1f + (target - 1f) * fly.value
                // centre of the wordmark flies to 16dp from the left, vertically centred in the 48dp top bar
                val tx = 16.dp.toPx() + rowSize.width * target / 2f - maxWidth.toPx() / 2f
                val ty = statusTopPx + 8.dp.toPx() + 24.dp.toPx() - maxHeight.toPx() / 2f
                scaleX = sc; scaleY = sc
                translationX = tx * fly.value; translationY = ty * fly.value
                alpha = markAlpha.value
            },
            verticalAlignment = Alignment.Top,
        ) {
            Canvas(Modifier.size(w, h)) { drawP(stem.value, bowl.value) }
            // "ethron": the row's width grows with the reveal so the P slides left while the letters appear one by one
            Row(
                Modifier.layout { m, c ->
                    val p = m.measure(c.copy(maxWidth = Constraints.Infinity))
                    layout((p.width * reveal.value).toInt(), p.height) { p.place(0, 0) }
                }.clipToBounds().graphicsLayer { translationY = hPx - baseline },
            ) {
                "ethron".forEachIndexed { i, ch ->
                    val local = ((reveal.value * 1.6f) - i * 0.12f).coerceIn(0f, 1f)
                    Text(
                        ch.toString(),
                        Modifier.graphicsLayer { alpha = local; translationX = (1f - local) * -18f },
                        style = TextStyle(brush = brush, fontSize = fontSize, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
                        maxLines = 1, softWrap = false,
                        onTextLayout = { if (i == 0) baseline = it.getLineBaseline(0) },
                    )
                }
            }
        }
    }
    }
}
