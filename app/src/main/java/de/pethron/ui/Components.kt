package de.pethron.ui

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.pethron.container
import de.pethron.data.BaseItem
import kotlinx.coroutines.CancellationException

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Err(val error: Throwable) : Load<Nothing>
}

private class Cached(val value: Any?, val at: Long)
private val loadCache = HashMap<String, Cached>()

/**
 * Shows the last result immediately and only refetches when it is older than 60 s,
 * so coming back to a screen neither flashes nor reshuffles its content.
 */
@Composable
fun <T> rememberLoad(vararg keys: Any?, block: suspend () -> T): State<Load<T>> {
    val cacheKey = block.javaClass.name + keys.toList()
    val hit = loadCache[cacheKey]
    @Suppress("UNCHECKED_CAST")
    return produceState<Load<T>>(if (hit != null) Load.Ok(hit.value as T) else Load.Loading, *keys) {
        if (hit != null) {
            value = Load.Ok(hit.value as T)
            if (System.currentTimeMillis() - hit.at < 60_000) return@produceState
        }
        value = try {
            Load.Ok(block().also { loadCache[cacheKey] = Cached(it, System.currentTimeMillis()) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (hit != null) value else Load.Err(e)
        }
    }
}

@Composable
fun <T> LoadView(state: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    AnimatedContent(
        state, contentKey = { it::class },
        transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(150)) }, label = "load",
    ) { st -> LoadBody(st, onRetry, content) }
}

@Composable
private fun <T> LoadBody(state: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (state) {
        Load.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = Accent) }
        is Load.Err -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Fehler: ${state.error.message ?: state.error.javaClass.simpleName}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) { Text("Erneut versuchen") }
        }
        is Load.Ok -> content(state.value)
    }
}

// Space the floating top bar / bottom navigation take on phone tab pages; content scrolls underneath.
val LocalTabInsets = androidx.compose.runtime.compositionLocalOf { androidx.compose.foundation.layout.PaddingValues() }

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleLarge, color = Color.White,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(item: BaseItem, modifier: Modifier = Modifier.width(120.dp), onClick: () -> Unit) {
    val api = LocalContext.current.container.api
    var menu by remember { mutableStateOf(false) }
    val owner = androidx.compose.runtime.saveable.rememberSaveable { java.util.UUID.randomUUID().toString() }
    Column(modifier.appear().tvFocus(inset = 5.dp).pressClick({ activeCard = owner; onClick() }, { menu = true })) {
        ItemMenu(item, menu, { menu = false })
        Box(
            Modifier.cardBounds(item.id, owner).fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = api.posterUrl(item), contentDescription = item.name,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
            Badge(item, Modifier.align(Alignment.TopEnd))
            if (item.progress > 0f && item.userData?.played != true) {
                LinearProgressIndicator(
                    progress = { item.progress }, color = Accent, trackColor = Color(0x88000000),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp),
                )
            }
        }
        Text(
            item.seriesName ?: item.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
        )
        val sub = if (item.type == "Episode") listOfNotNull(item.episodeLabel, item.name).joinToString(" · ") else item.year?.toString()
        if (sub != null) Text(
            sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Corner marker: unplayed episode count for series, a check mark for watched items. */
@Composable
fun Badge(item: BaseItem, modifier: Modifier = Modifier) {
    val ud = item.userData
    val count = ud?.unplayedItemCount?.takeIf { it > 0 && item.type == "Series" }
    if (count == null && ud?.played != true) return
    Box(
        modifier.padding(6.dp).clip(CircleShape).background(Accent).heightIn(min = 22.dp).widthIn(min = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (count != null) Text("$count", color = Color.Black, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp))
        else Icon(Icons.Default.Check, null, Modifier.size(14.dp), tint = Color.Black)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LandscapeCard(item: BaseItem, width: Dp = 260.dp, inResume: Boolean = false, onClick: () -> Unit) {
    val api = LocalContext.current.container.api
    var menu by remember { mutableStateOf(false) }
    val owner = androidx.compose.runtime.saveable.rememberSaveable { java.util.UUID.randomUUID().toString() }
    Column(Modifier.width(width).appear().tvFocus(inset = 5.dp).pressClick({ activeCard = owner; onClick() }, { menu = true })) {
        ItemMenu(item, menu, { menu = false }, inResume)
        Box(
            Modifier.cardBounds(item.id, owner).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = api.landscapeUrl(item), contentDescription = item.name,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
            // Logo over a dark scrim, since episode stills alone look messy.
            api.logoUrl(item, 500)?.let { logo ->
                Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xCC000000))))
                AsyncImage(
                    model = logo, contentDescription = null, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = if (item.progress > 0f) 22.dp else 12.dp)
                        .fillMaxWidth(0.6f).heightIn(max = 40.dp),
                )
            }
            if (item.progress > 0f) {
                LinearProgressIndicator(
                    progress = { item.progress }, color = Accent, trackColor = Color(0x88000000),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp),
                )
            }
        }
        Text(
            item.seriesName ?: item.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp),
        )
        val sub = if (item.type == "Episode") listOfNotNull(item.episodeLabel, item.name).joinToString(" · ")
        else item.year?.toString()
        if (sub != null) Text(
            sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Fire TV / Android TV detection. */
fun Context.isTv(): Boolean {
    val ui = getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
    return ui.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature("amazon.hardware.fire_tv") ||
        packageManager.hasSystemFeature("android.software.leanback")
}

/** Visible D-pad focus: orange border and slight zoom. Must be applied before `clickable`. */
@Composable
fun Modifier.tvFocus(shape: Shape = RoundedCornerShape(10.dp), scaleOnFocus: Boolean = true, inset: Dp = 0.dp): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (focused && scaleOnFocus) 1.06f else 1f, tween(130, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "focus",
    )
    val pad = if (LocalContext.current.isTv()) inset else 0.dp
    return this
        .onFocusChanged { focused = it.hasFocus }
        .scale(scale)
        .border(3.dp, if (focused) Accent else Color.Transparent, shape)
        .padding(pad)
}

/** Click with a springy press-down scale instead of a ripple. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressClick(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), label = "press")
    return this.scale(s).combinedClickable(interactionSource = src, indication = null, onClick = onClick, onLongClick = onLongClick)
}

/** Fades and slides a card in when it first appears. */
@Composable
fun Modifier.appear(): Modifier {
    if (LocalContext.current.isTv()) return this
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(240)) }
    return graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 28f }
}

/** Shows the item's logo image as title, falling back to plain text when there is none. */
@Composable
fun TitleLogo(item: BaseItem, fallback: String, modifier: Modifier = Modifier, maxHeight: Dp = 90.dp) {
    val url = LocalContext.current.container.api.logoUrl(item)
    val text: @Composable () -> Unit = {
        Text(fallback, style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1)
    }
    if (url == null) { Box(modifier) { text() }; return }
    coil.compose.SubcomposeAsyncImage(
        model = url, contentDescription = fallback,
        modifier = modifier.heightIn(max = maxHeight),
        contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
        loading = { text() }, error = { text() },
    )
}

// Shared-element plumbing: the nav host provides these so covers can fly between screens and the mini player.
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
val LocalSharedScope = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.animation.SharedTransitionScope?> { null }
val LocalAnimScope = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.animation.AnimatedVisibilityScope?> { null }

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCover(key: String): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val anim = LocalAnimScope.current ?: return this
    return with(shared) { this@sharedCover.sharedElement(rememberSharedContentState(key), anim) }
}

/** The card the user last tapped; only it takes part in the card→detail container transform. */
var activeCard by androidx.compose.runtime.mutableStateOf<Any?>(null)

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.cardBounds(itemId: String, owner: Any, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(10.dp)): Modifier {
    if (activeCard != owner) return this
    return containerBounds(itemId, shape)
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.containerBounds(itemId: String, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(0.dp)): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val anim = LocalAnimScope.current ?: return this
    return with(shared) {
        this@containerBounds.sharedBounds(
            rememberSharedContentState("item-$itemId"), anim,
            enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(),
            resizeMode = androidx.compose.animation.SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
            clipInOverlayDuringTransition = object : androidx.compose.animation.SharedTransitionScope.OverlayClip {
                override fun getClipPath(
                    sharedContentState: androidx.compose.animation.SharedTransitionScope.SharedContentState,
                    bounds: androidx.compose.ui.geometry.Rect,
                    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                    density: androidx.compose.ui.unit.Density,
                ): androidx.compose.ui.graphics.Path {
                    val r = with(density) { 10.dp.toPx() }
                    return androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(bounds, androidx.compose.ui.geometry.CornerRadius(r)))
                    }
                }
            },
        )
    }
}

/** D-pad focus ring for buttons (no zoom). */
@Composable
fun Modifier.tvRing(shape: Shape = androidx.compose.foundation.shape.CircleShape): Modifier = tvFocus(shape, scaleOnFocus = false)

/** On TV, a focused item scrolls to a fixed spot (30 % from the leading edge) so the page moves predictably. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
val TvBringIntoViewSpec = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        // Already fully visible -> don't move (avoids jitter while moving within a row).
        if (offset >= 0f && offset + size <= containerSize) return 0f
        return offset - containerSize * 0.3f
    }
}
