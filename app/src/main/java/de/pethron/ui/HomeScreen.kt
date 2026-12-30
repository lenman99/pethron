@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package de.pethron.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.pethron.container
import de.pethron.data.BaseItem
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private data class Shelf(val library: BaseItem, val items: List<BaseItem>)

private data class HomeData(
    val views: List<BaseItem>,
    val resume: List<BaseItem>,
    val nextUp: List<BaseItem>,
    val shelves: List<Shelf>,
    val hero: List<BaseItem>,
)

private val browsableTypes = setOf("movies", "tvshows", "homevideos", "boxsets", "musicvideos")

fun libraryTypes(collectionType: String?): String? = when (collectionType) {
    "movies" -> "Movie"
    "tvshows" -> "Series"
    "boxsets" -> "BoxSet"
    else -> null
}

@Composable
fun HomeScreen(
    onOpen: (BaseItem) -> Unit,
    onPlay: (BaseItem) -> Unit,
    onLibrary: (BaseItem) -> Unit,
    onLogout: () -> Unit,
) {
    val c = LocalContext.current.container
    val tick by c.refresh.collectAsState()
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(tick, retry) {
        coroutineScope {
            val views = async { c.api.views() }
            val resume = async { c.api.resume() }
            val next = async { c.api.nextUp() }
            val hero = async {
                runCatching { c.api.items(types = "Movie,Series", sortBy = "Random", limit = 30).items }.getOrDefault(emptyList())
                    .filter { it.backdropImageTags.isNotEmpty() }
                    .sortedByDescending { it.imageTags["Logo"] != null }.take(8).shuffled()
            }
            val order = c.session.libOrder
            val hidden = c.session.libHidden
            val v = views.await().filter { it.collectionType in browsableTypes && it.id !in hidden }
                .sortedBy { lib -> order.indexOf(lib.id).let { if (it < 0) Int.MAX_VALUE else it } }
            val shelves = v.map { lib -> async { Shelf(lib, c.api.latest(lib.id)) } }.map { it.await() }
                .filter { it.items.isNotEmpty() }
            HomeData(v, resume.await(), next.await(), shelves, hero.await())
        }
    }

    LoadView(state, onRetry = { retry++ }) { data ->
        val heroes = data.hero
        val menuFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        val heroFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        val isTvDevice = LocalContext.current.isTv()
        androidx.compose.runtime.LaunchedEffect(heroes.isNotEmpty()) {
            if (isTvDevice && heroes.isNotEmpty()) { kotlinx.coroutines.delay(250); runCatching { heroFocus.requestFocus() } }
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp + LocalTabInsets.current.calculateBottomPadding())) {
                item { if (heroes.isNotEmpty()) Hero(heroes, onOpen = onOpen, onPlay = onPlay, menuFocus = menuFocus, heroFocus = heroFocus) else Spacer(Modifier.statusBarsPadding().height(56.dp)) }
                if (data.resume.isNotEmpty()) {
                    item { SectionTitle("Weiterschauen") }
                    item {
                        LazyRow(modifier = androidx.compose.ui.Modifier.focusRestorer(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                            items(data.resume, key = { it.id }) { LandscapeCard(it, inResume = true, onClick = { onOpen(it) }) }
                        }
                    }
                }
                if (data.nextUp.isNotEmpty()) {
                    item { SectionTitle("Als Nächstes") }
                    item {
                        LazyRow(modifier = androidx.compose.ui.Modifier.focusRestorer(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                            items(data.nextUp, key = { it.id }) { LandscapeCard(it, onClick = { onOpen(it) }) }
                        }
                    }
                }
                item { SectionTitle("Bibliotheken") }
                item {
                    LazyRow(modifier = androidx.compose.ui.Modifier.focusRestorer(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        items(data.views, key = { it.id }) { lib ->
                            Box(
                                Modifier.width(180.dp).aspectRatio(16f / 9f)
                                    .tvFocus(RoundedCornerShape(10.dp), inset = 4.dp).clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { onLibrary(lib) },
                                contentAlignment = Alignment.Center,
                            ) {
                                AsyncImage(
                                    c.api.landscapeUrl(lib, 500), null, Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                                Box(Modifier.fillMaxSize().background(Color(0x66000000)))
                                Text(lib.name, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                data.shelves.forEach { shelf ->
                    item(key = "t" + shelf.library.id) { SectionTitle("Neu in ${shelf.library.name}") }
                    item(key = "r" + shelf.library.id) {
                        LazyRow(modifier = androidx.compose.ui.Modifier.focusRestorer(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                            items(shelf.items, key = { it.id }) { PosterCard(it, onClick = { onOpen(it) }) }
                        }
                    }
                }
            }
            var menu by remember { mutableStateOf(false) }
            if (LocalContext.current.isTv()) Box(Modifier.align(Alignment.TopEnd).statusBarsPadding()) {
                IconButton(onClick = { menu = true }, modifier = Modifier.focusRequester(menuFocus)
                    .onPreviewKeyEvent { e ->
                        if (e.key == Key.DirectionDown || e.key == Key.DirectionLeft) {
                            if (e.type == KeyEventType.KeyDown) runCatching { heroFocus.requestFocus() }
                            true
                        } else false
                    }
                    .tvRing()) { Icon(Icons.Default.MoreVert, "Menü") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Abmelden (${c.session.userName})") }, onClick = { menu = false; onLogout() })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Hero(items: List<BaseItem>, onOpen: (BaseItem) -> Unit, onPlay: (BaseItem) -> Unit, menuFocus: androidx.compose.ui.focus.FocusRequester? = null, heroFocus: androidx.compose.ui.focus.FocusRequester? = null) {
    val context = LocalContext.current
    val api = context.container.api
    val tv = remember { context.isTv() }
    val pager = rememberPagerState { items.size }
    var touched by remember { mutableIntStateOf(0) }
    // Auto-advance; restarts the timer after any manual swipe.
    LaunchedEffect(items.size, pager.settledPage, touched) {
        if (items.size > 1) {
            delay(6000)
            if (pager.isScrollInProgress) return@LaunchedEffect
            val next = pager.settledPage + 1
            // Wrapping around jumps directly instead of animating through all pages.
            if (tv) pager.scrollToPage(if (next < items.size) next else 0)
            else if (next < items.size) pager.animateScrollToPage(next, animationSpec = androidx.compose.animation.core.tween(500))
            else pager.scrollToPage(0)
        }
    }
    val size = if (tv) Modifier.fillMaxWidth().height(340.dp) else Modifier.fillMaxWidth().aspectRatio(16f / 10f)
    Box(size.clip(RoundedCornerShape(0.dp))) {
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = if (tv) 0 else 1, userScrollEnabled = !tv) { i ->
            val item = items[i]
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize().then(if (tv) Modifier else Modifier.tvFocus(RoundedCornerShape(0.dp), scaleOnFocus = false).combinedClickable(onClick = { onOpen(item) }, onLongClick = { menu = true }))) {
                ItemMenu(item, menu, { menu = false }, false)
                val active = pager.settledPage == i
                val zoom by androidx.compose.animation.core.animateFloatAsState(
                    if (active && !tv) 1.08f else 1f, androidx.compose.animation.core.tween(if (active) 8000 else 0, easing = androidx.compose.animation.core.LinearEasing), label = "zoom",
                )
                AsyncImage(
                    api.backdropUrl(item), null,
                    Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom }, contentScale = ContentScale.Crop,
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0f to Color(0x66000000), 0.35f to Color.Transparent, 0.97f to Bg, 1f to Bg)
                    )
                )
                Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                    // Backdrop first, then the logo fade in.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = active,
                        enter = if (tv) androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)) else
                            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(800, delayMillis = 500)) +
                            androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(800, delayMillis = 500)) { it / 5 },
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(250)),
                    ) {
                        TitleLogo(item, item.name, maxHeight = 80.dp)
                    }
                }
            }
        }
        // TV: one focus target; left/right change the slide programmatically instead of moving focus between pages.
        if (tv) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            Box(
                Modifier.fillMaxSize()
                    .onPreviewKeyEvent { e ->
                        if (e.key == Key.DirectionUp && menuFocus != null) {
                            if (e.type == KeyEventType.KeyDown) runCatching { menuFocus.requestFocus() }
                            return@onPreviewKeyEvent true
                        }
                        val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                        if (d == 0) return@onPreviewKeyEvent false
                        val target = pager.currentPage + d
                        if (e.type == KeyEventType.KeyDown && target in items.indices) {
                            touched++
                            scope.launch { pager.scrollToPage(target) }
                        }
                        target in items.indices
                    }
                    .then(if (heroFocus != null) Modifier.focusRequester(heroFocus) else Modifier)
                    .tvFocus(RoundedCornerShape(0.dp), scaleOnFocus = false)
                    .combinedClickable(onClick = { onOpen(items[pager.currentPage]) }, onLongClick = { onPlay(items[pager.currentPage]) })
            )
        }
        if (items.size > 1) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        ) {
            items.indices.forEach { i ->
                val on = i == pager.currentPage
                val w by androidx.compose.animation.core.animateDpAsState(if (on) 20.dp else 6.dp, androidx.compose.animation.core.spring(dampingRatio = 0.7f), label = "dot")
                Box(Modifier.height(6.dp).width(w).clip(CircleShape).background(if (on) Accent else Color(0x88FFFFFF)))
            }
        }
    }
}
