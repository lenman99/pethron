package de.pethron.ui

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Headphones
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.pethron.container
import de.pethron.data.BaseItem

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Start", Icons.Default.Home),
    Tab("search", "Suche", Icons.Default.Search),
    Tab("livetv", "Live TV", Icons.Default.LiveTv),
)

private val seerrTab = Tab("seerr", "Anfragen", Icons.Default.Movie)
private val absTab = Tab("audiobooks", "Hörbücher", Icons.Default.Headphones)

@Composable
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
fun AppNav() {
    val context = LocalContext.current
    val c = context.container
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val tv = remember { context.isTv() }

    fun open(item: BaseItem) {
        when (item.type) {
            "Movie", "Series", "Episode" -> nav.navigate("item/${item.id}")
            "Season" -> nav.navigate("item/${item.seriesId ?: item.id}")
            else -> nav.navigate("library/${item.id}/${Uri.encode(libraryTypes(item.collectionType) ?: "-")}/${Uri.encode(item.name)}")
        }
    }

    fun play(id: String, fromStart: Boolean = false) = nav.navigate("player/$id/$fromStart")

    val isAdmin by c.isAdmin.collectAsState()
    val liveTvOn by c.liveTvOn.collectAsState()
    LaunchedEffect(route == "home", route == "login") {
        if (c.session.loggedIn) {
            val (admin, live) = c.api.refreshPolicy()
            c.isAdmin.value = admin; c.liveTvOn.value = live
        } else { c.isAdmin.value = false; c.liveTvOn.value = true }
    }
    val seerrOn by c.seerrOn.collectAsState()
    val absOn by c.absOn.collectAsState()
    LaunchedEffect(route == "home", route == "login") {
        c.absOn.value = c.abs.configured
    }
    LaunchedEffect(route == "home", route == "login") { c.seerrOn.value = c.seerr.configured }
    val visibleTabs = tabs.filter { liveTvOn || it.route != "livetv" } + listOfNotNull(seerrTab.takeIf { seerrOn }, absTab.takeIf { absOn })
    val onTab = route in visibleTabs.map { it.route } || route == "settings" || route == "seerr" || route == "audiobooks"
    val nowPlaying by c.audio.now.collectAsState()
    val fullscreen = route == null || route == "login" || route == "audioplayer" || route.startsWith("player/") || route.startsWith("live/")
    val miniVisible = nowPlaying != null && !fullscreen
    // Top bar hides while scrolling down and returns when scrolling up.
    var barHidden by remember { mutableStateOf(false) }
    LaunchedEffect(route) { barHidden = false }
    val currentRoute = androidx.compose.runtime.rememberUpdatedState(route)
    val barScroll = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (currentRoute.value != "home") return androidx.compose.ui.geometry.Offset.Zero
                if (available.y < -12f) barHidden = true else if (available.y > 12f) barHidden = false
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    val statusTop = androidx.compose.foundation.layout.WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // The home hero and a hidden bar let content run under the status bar (full screen).
    val barPad by androidx.compose.animation.core.animateDpAsState(
        if (barHidden || route == "home") 0.dp else statusTop + 56.dp, tween(220), label = "barPad",
    )
    // true = reachable, false = configured but unreachable, null = not set up
    var embyUp by remember { mutableStateOf<Boolean?>(null) }
    var seerrUp by remember { mutableStateOf<Boolean?>(null) }
    var absUp by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(c.session.loggedIn, seerrOn, absOn) {
        while (c.session.loggedIn) {
            embyUp = runCatching { c.api.ping() }.isSuccess
            seerrUp = if (seerrOn) runCatching { c.seerr.ping() }.isSuccess else null
            absUp = if (absOn) runCatching { c.abs.ping() }.isSuccess else null
            kotlinx.coroutines.delay(30_000)
        }
    }
    val drawer = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
    val drawerScope = androidx.compose.runtime.rememberCoroutineScope()
    // A tab that is already in the back stack (e.g. Start below an opened movie) is returned to by popping the pages above it.
    fun goTab(r: String) {
        if (nav.popBackStack(r, inclusive = false)) return
        nav.navigate(r) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun go(r: String) {
        drawerScope.launch { drawer.close() }
        nav.navigate(r) { launchSingleTop = true }
    }

    CompositionLocalProvider(LocalItemActions provides ItemActions(::play, ::open, { id, name -> nav.navigate("person/$id/${Uri.encode(name)}") })) {
    androidx.compose.material3.ModalNavigationDrawer(
        drawerState = drawer, gesturesEnabled = onTab && tv,
        drawerContent = {
            androidx.compose.material3.ModalDrawerSheet {
                Text("Pethron", Modifier.padding(horizontal = 24.dp, vertical = 20.dp), style = MaterialTheme.typography.titleLarge)
                DrawerEntry("Downloads", Icons.Default.Download, route == "downloads") { go("downloads") }
                if (isAdmin) DrawerEntry("Admin-Panel", Icons.Default.AdminPanelSettings, route == "admin") { go("admin") }
            }
        },
    ) {
    Box(Modifier.fillMaxSize().imePadding()) {
    androidx.compose.animation.SharedTransitionLayout {
    CompositionLocalProvider(LocalSharedScope provides this) {
    Scaffold(
        containerColor = Bg,
        bottomBar = {
            Column(Modifier.pointerInput(Unit) { detectTapGestures { } }) {
            androidx.compose.animation.AnimatedVisibility(miniVisible, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
                CompositionLocalProvider(LocalAnimScope provides this) { MiniPlayer(onOpen = { nav.navigate("audioplayer") { launchSingleTop = true } }) }
            }
            val imeOpen = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            if (!tv && !fullscreen && !imeOpen) NavigationBar(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
                visibleTabs.forEach { t ->
                    NavigationBarItem(
                        selected = route == t.route,
                        onClick = { goTab(t.route) },
                        icon = { Icon(t.icon, t.label) },
                        label = { Text(t.label, maxLines = 1, softWrap = false, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.Black, indicatorColor = Accent,
                        ),
                    )
                }
            }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize()) {
        if (tv && onTab) NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
            NavigationRailItem(
                selected = false, onClick = { drawerScope.launch { drawer.open() } },
                icon = { Icon(Icons.Default.Menu, "Mehr") }, label = { Text("Mehr") },
            )
            visibleTabs.forEach { t ->
                NavigationRailItem(
                    selected = route == t.route,
                    onClick = { goTab(t.route) },
                    icon = { Icon(t.icon, t.label) },
                    label = { Text(t.label) },
                    colors = NavigationRailItemDefaults.colors(selectedIconColor = Color.Black, indicatorColor = Accent),
                )
            }
        }
        val tabInsets = if (!tv && onTab) androidx.compose.foundation.layout.PaddingValues(top = barPad, bottom = padding.calculateBottomPadding()) else androidx.compose.foundation.layout.PaddingValues()
        CompositionLocalProvider(
            LocalTabInsets provides tabInsets,
            *(if (tv) arrayOf(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides TvBringIntoViewSpec) else emptyArray()),
        ) {
        NavHost(
            nav, startDestination = if (c.session.loggedIn) "home" else "login",
            enterTransition = { if (tv) fadeIn(tween(150)) else fadeIn(tween(340)) + slideInHorizontally(tween(340)) { it / 14 } + androidx.compose.animation.scaleIn(tween(340), initialScale = 0.96f) },
            exitTransition = { fadeOut(tween(if (tv) 100 else 200)) },
            popEnterTransition = { if (tv) fadeIn(tween(150)) else fadeIn(tween(320)) + androidx.compose.animation.scaleIn(tween(320), initialScale = 1.03f) },
            popExitTransition = { if (tv) fadeOut(tween(100)) else fadeOut(tween(220)) + slideOutHorizontally(tween(260)) { it / 14 } },
            modifier = Modifier.weight(1f)
                .then(if (!tv && onTab) Modifier.nestedScroll(barScroll) else Modifier)
                .padding(if (tv && miniVisible) padding else if (!tv && !onTab && !fullscreen) androidx.compose.foundation.layout.PaddingValues(bottom = padding.calculateBottomPadding()) else androidx.compose.foundation.layout.PaddingValues()),
        ) {
            composable("login") {
                LoginScreen(onLoggedIn = {
                    nav.navigate("home") { popUpTo("login") { inclusive = true } }
                })
            }
            composable("home") { CompositionLocalProvider(LocalAnimScope provides this) {
                HomeScreen(
                    onOpen = ::open,
                    onPlay = { play(it.id) },
                    onLibrary = ::open,
                    onLogout = {
                        c.session.logout()
                        nav.navigate("login") { popUpTo(0) }
                    },
                )
            } }
            composable("livetv") { LiveTvScreen(onPlay = { nav.navigate("live/$it") }) }
            composable("search") { CompositionLocalProvider(LocalAnimScope provides this) { SearchScreen(onOpen = ::open) } }
            composable("settings") {
                SettingsScreen(onLogout = {
                    c.session.logout()
                    nav.navigate("login") { popUpTo(0) }
                }, onAdmin = { nav.navigate("admin") }, onDownloads = { nav.navigate("downloads") })
            }
            composable("seerr") { SeerrScreen(onOpen = { nav.navigate("item/$it") }) }
            composable("audiobooks") {
                CompositionLocalProvider(LocalAnimScope provides this) {
                    AudiobooksScreen(onOpen = { nav.navigate("audiobook/$it") }, onSeries = { lib, id -> nav.navigate("audioseries/$lib/$id") })
                }
            }
            composable("audiobook/{id}", listOf(navArgument("id") { type = NavType.StringType })) {
                CompositionLocalProvider(LocalAnimScope provides this) {
                    AudiobookDetailScreen(
                        it.arguments!!.getString("id")!!, onBack = { nav.popBackStack() },
                        onPlayer = { nav.navigate("audioplayer") { launchSingleTop = true } },
                        onSeries = { lib, id -> nav.navigate("audioseries/$lib/$id") },
                    )
                }
            }
            composable(
                "audioseries/{lib}/{id}",
                listOf(navArgument("lib") { type = NavType.StringType }, navArgument("id") { type = NavType.StringType }),
            ) {
                CompositionLocalProvider(LocalAnimScope provides this) {
                    AudiobookSeriesScreen(
                        it.arguments!!.getString("lib")!!, it.arguments!!.getString("id")!!,
                        onBack = { nav.popBackStack() }, onOpen = { id -> nav.navigate("audiobook/$id") },
                    )
                }
            }
            composable(
                "audioplayer",
                enterTransition = { fadeIn(tween(300)) + slideInVertically(tween(380)) { it / 5 } },
                exitTransition = { fadeOut(tween(200)) },
                popEnterTransition = { fadeIn(tween(200)) },
                popExitTransition = { fadeOut(tween(300)) + slideOutVertically(tween(340)) { it / 3 } },
            ) {
                CompositionLocalProvider(LocalAnimScope provides this) { AudiobookPlayerScreen(onBack = { nav.popBackStack() }) }
            }
            composable("admin") { AdminScreen(onBack = { nav.popBackStack() }) }
            composable("downloads") { DownloadsScreen(onPlay = { play(it) }, onBack = { nav.popBackStack() }) }
            composable(
                "person/{id}/{name}",
                listOf(navArgument("id") { type = NavType.StringType }, navArgument("name") { type = NavType.StringType }),
            ) {
                PersonScreen(it.arguments!!.getString("id")!!, it.arguments!!.getString("name")!!, { nav.popBackStack() }, ::open)
            }
            composable(
                "item/{id}", listOf(navArgument("id") { type = NavType.StringType }),
                enterTransition = { fadeIn(tween(300)) }, exitTransition = { fadeOut(tween(200)) },
                popEnterTransition = { fadeIn(tween(300)) }, popExitTransition = { fadeOut(tween(250)) },
            ) {
                CompositionLocalProvider(LocalAnimScope provides this) {
                    DetailScreen(
                        it.arguments!!.getString("id")!!, onBack = { nav.popBackStack() },
                        onPlay = { id, fromStart -> play(id, fromStart) },
                    )
                }
            }
            composable(
                "library/{id}/{types}/{name}",
                listOf(
                    navArgument("id") { type = NavType.StringType },
                    navArgument("types") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType },
                ),
            ) {
                val a = it.arguments!!
                CompositionLocalProvider(LocalAnimScope provides this) { LibraryScreen(
                    parentId = a.getString("id")!!, title = a.getString("name")!!,
                    types = a.getString("types")!!.takeIf { t -> t != "-" },
                    onBack = { nav.popBackStack() }, onOpen = ::open,
                ) }
            }
            composable("live/{id}", listOf(navArgument("id") { type = NavType.StringType })) {
                PlayerScreen(it.arguments!!.getString("id")!!, false, live = true, onBack = { nav.popBackStack() })
            }
            composable(
                "player/{id}/{fromStart}",
                listOf(
                    navArgument("id") { type = NavType.StringType },
                    navArgument("fromStart") { type = NavType.BoolType },
                ),
            ) {
                PlayerScreen(
                    it.arguments!!.getString("id")!!, it.arguments!!.getBoolean("fromStart"),
                    onSwitch = { id -> nav.navigate("player/$id/false") { popUpTo("player/{id}/{fromStart}") { inclusive = true } } },
                    onBack = { nav.popBackStack() },
                )
            }
        }
        }
        }
    }
    }
    }
    // The first appearance (right after the splash) must not slide in, or the wordmark seems to fade out and in.
    var barEverShown by remember { mutableStateOf(false) }
    LaunchedEffect(!tv && onTab) { if (!tv && onTab) barEverShown = true }
    androidx.compose.animation.AnimatedVisibility(
        visible = !tv && onTab && !barHidden,
        modifier = Modifier.align(androidx.compose.ui.Alignment.TopStart),
        enter = if (barEverShown) slideInVertically(tween(220)) { -it } else androidx.compose.animation.EnterTransition.None, exit = slideOutVertically(tween(220)) { -it },
    ) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp).height(48.dp).padding(horizontal = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(start = 12.dp), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
            val a = if (SplashState.played) 1f else 0f
            WordmarkText(Modifier.graphicsLayer { alpha = a })
        }
        Row(
            Modifier.background(Color(0x66000000), androidx.compose.foundation.shape.RoundedCornerShape(50))
                .clickable { nav.navigate("settings") { launchSingleTop = true } }.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            StatusDot("Emby", embyUp)
            StatusDot("Seerr", seerrUp)
            StatusDot("ABS", absUp)
        }
        Box(Modifier.weight(1f), contentAlignment = androidx.compose.ui.Alignment.CenterEnd) {
        run {
            var userMenu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            Box {
                Text(
                    c.session.userName, color = Color.White, fontSize = 13.sp, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 110.dp)
                        .background(Color(0x99000000), androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .clickable { userMenu = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
                androidx.compose.material3.DropdownMenu(userMenu, { userMenu = false }) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Abmelden") },
                        onClick = { userMenu = false; c.session.logout(); nav.navigate("login") { popUpTo(0) } },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Downloads") },
                        onClick = { userMenu = false; nav.navigate("downloads") { launchSingleTop = true } },
                    )
                    if (isAdmin) androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Admin-Panel") },
                        onClick = { userMenu = false; nav.navigate("admin") { launchSingleTop = true } },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Einstellungen") },
                        onClick = { userMenu = false; nav.navigate("settings") { launchSingleTop = true } },
                    )
                }
            }
        }
        }
    }
    }
    }
    }
    }
}

@Composable
private fun DrawerEntry(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.NavigationDrawerItem(
        label = { Text(label) }, icon = { Icon(icon, null) }, selected = selected, onClick = onClick,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}

@Composable
private fun StatusDot(label: String, up: Boolean?) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(
            Modifier.size(8.dp).background(
                when (up) { true -> Color(0xFF3DDC84); false -> Color(0xFFFF5252); null -> Color(0xFF888888) },
                androidx.compose.foundation.shape.CircleShape,
            ),
        )
        Text(label, Modifier.padding(start = 4.dp), fontSize = 11.sp, color = Color.White)
    }
}
