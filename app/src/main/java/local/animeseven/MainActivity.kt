package local.animeseven

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import local.animeseven.tv.TvTopBar
import local.animeseven.tv.applyTvScale
import local.animeseven.tv.isTv
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import local.animeseven.ui.theme.Motion
import local.animeseven.ui.theme.rememberReducedMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import local.animeseven.sync.SyncAlertBar
import local.animeseven.sync.SyncPill
import local.animeseven.sync.rememberSyncPillMode
import local.animeseven.ui.downloads.DownloadsScreen
import local.animeseven.ui.home.HomeScreen
import local.animeseven.ui.search.SearchScreen
import local.animeseven.ui.series.SeriesPane
import local.animeseven.ui.settings.SettingsScreen
import local.animeseven.ui.stats.StatsScreen
import local.animeseven.ui.theme.AnimeSevenTheme
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.accentSoft
import local.animeseven.ui.theme.bg
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.surface
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text3
import local.animeseven.update.UpdateChecker
import local.animeseven.update.UpdatePrompt
import local.animeseven.update.UpdateToast
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import local.animeseven.download.EpState
import okhttp3.OkHttpClient

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private const val SERIES_ROUTE = "series/{id}"
private const val DOWNLOADS_ROUTE = "downloads"
private const val STATS_ROUTE = "stats"

private val tabs = listOf(
    Tab("home", "หน้าแรก", Icons.Outlined.Home),
    Tab("search", "ค้นหา", Icons.Outlined.Search),
    Tab(DOWNLOADS_ROUTE, "ที่โหลดไว้", Icons.Outlined.Download),
    Tab("settings", "ตั้งค่า", Icons.Outlined.Settings),
)

class MainActivity : ComponentActivity() {
    /** Series id the player asked to open (consumed once by [AppRoot]). */
    private val pendingSeries = mutableStateOf<Int?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        applyTvScale(newBase)
    }

    private fun readOpenSeries(i: Intent?) {
        val id = i?.getIntExtra(EXTRA_OPEN_SERIES, 0) ?: 0
        if (id > 0) {
            pendingSeries.value = id
            i?.removeExtra(EXTRA_OPEN_SERIES)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readOpenSeries(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        // Posters go through the app's OkHttp (shared Cloudflare cookies) with a browser User-Agent + Referer.
        val http: OkHttpClient = container.okHttp.newBuilder()
            .addInterceptor { chain ->
                val req = chain.request()
                chain.proceed(
                    req.newBuilder()
                        .header("User-Agent", local.animeseven.data.AnimeSevenClient.USER_AGENT)
                        // the player CDN's episode pictures want the embed page as Referer, the rest the site
                        .header("Referer", local.animeseven.data.Thumbs.refererFor(req.url.host))
                        .build(),
                )
            }
            .build()
        SingletonImageLoader.setSafe { ctx ->
            ImageLoader.Builder(ctx)
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
                .crossfade(local.animeseven.ui.theme.Motion.Crossfade)
                .build()
        }

        readOpenSeries(intent)
        setContent {
            AnimeSevenTheme {
                AppRoot(pendingSeries.value) { pendingSeries.value = null }
                UpdatePrompt()
                UpdateToast()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // stats: bring in the events of the other devices (own gist, own mutex; never blocks the UI)
        container.scope.launch { container.events.pullIfStale() }
    }

    override fun onStop() {
        container.stats.flush()
        container.events.schedulePush(true)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        UpdateChecker.of(this).resumePendingInstall()
    }

    companion object {
        /** Brings the running app forward as it is, closing the player above it. */
        fun frontIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        const val EXTRA_OPEN_SERIES = "openSeries"

        /** Brings the running app forward on the series page [seriesId] (anything above it, e.g. the player, is closed). */
        fun openSeriesIntent(context: Context, seriesId: Int): Intent =
            frontIntent(context).putExtra(EXTRA_OPEN_SERIES, seriesId)
    }
}

private fun NavHostController.goTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun AppRoot(pendingSeries: Int?, onPendingConsumed: () -> Unit) {
    val nav = rememberNavController()
    LaunchedEffect(pendingSeries) {
        if (pendingSeries != null) {
            nav.navigate("series/$pendingSeries")
            onPendingConsumed()
        }
    }
    val syncAlert = LocalContext.current.container.syncAlert
    val connect by syncAlert.connectRequested.collectAsState()
    LaunchedEffect(connect) { if (connect) nav.goTab("settings") }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val updateDot = UpdateChecker.of(LocalContext.current).info.collectAsState().value != null
    val container = LocalContext.current.container
    val downloading by remember { container.prefetchStatus.statuses.map { m -> m.values.any { it.state == EpState.Downloading } }.distinctUntilChanged() }
        .collectAsState(false)
    // Which tab is highlighted: the current one; on a series page keep the last tab.
    var lastTab by remember { mutableStateOf("home") }
    if (route != null && tabs.any { it.route == route }) lastTab = route

    // Motion: pages push in from the right (series), the watch page is its own Activity; tabs crossfade.
    val reduced = rememberReducedMotion()
    val enterSpec = tween<Float>(Motion.Medium, easing = Motion.Enter)
    val exitSpec = tween<Float>(Motion.Fast, easing = Motion.Exit)
    val slideEnter = tween<IntOffset>(Motion.Medium, easing = Motion.Enter)
    val slideExit = tween<IntOffset>(Motion.Medium, easing = Motion.Exit)
    val fadeMs = tween<Float>(Motion.Fast, easing = Motion.Enter)

    val tabIcon: @Composable (Tab) -> Unit = { t ->
        // selected icon pops 0.8 -> 1.12 -> 1 (250 ms) when it becomes the selected tab
        val sel = lastTab == t.route
        val pop = remember { Animatable(1f) }
        var initial by remember { mutableStateOf(true) }
        LaunchedEffect(sel) {
            if (initial) { initial = false; return@LaunchedEffect }
            if (sel && !reduced) {
                pop.snapTo(0.8f)
                pop.animateTo(1.12f, tween(150, easing = Motion.Enter))
                pop.animateTo(1f, tween(100, easing = Motion.Enter))
            } else pop.snapTo(1f)
        }
        BadgedBox(modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, badge = { if ((t.route == "settings" && updateDot) || (t.route == DOWNLOADS_ROUTE && downloading)) Badge() }) {
            Icon(t.icon, contentDescription = t.label + if (t.route == DOWNLOADS_ROUTE && downloading) " (กำลังโหลด)" else "")
        }
    }

    val onSeries = route == SERIES_ROUTE

    val content: @Composable () -> Unit = {
        NavHost(
            nav, startDestination = "home", modifier = Modifier.fillMaxSize(),
            enterTransition = {
                if (targetState.destination.route == SERIES_ROUTE && !reduced) slideInHorizontally(slideEnter) { it } + fadeIn(fadeMs)
                else fadeIn(fadeMs)
            },
            exitTransition = {
                if (targetState.destination.route == SERIES_ROUTE && !reduced) slideOutHorizontally(slideExit) { -it / 5 } + fadeOut(enterSpec, targetAlpha = 0.4f)
                else fadeOut(fadeMs)
            },
            popEnterTransition = {
                if (initialState.destination.route == SERIES_ROUTE && !reduced) slideInHorizontally(slideEnter) { -it / 5 } + fadeIn(enterSpec, initialAlpha = 0.4f)
                else fadeIn(fadeMs)
            },
            popExitTransition = {
                if (initialState.destination.route == SERIES_ROUTE && !reduced) slideOutHorizontally(slideExit) { it } + fadeOut(exitSpec)
                else fadeOut(fadeMs)
            },
        ) {
            composable("home") {
                HomeScreen(
                    wide = wide,
                    onOpenSeries = { nav.navigate("series/$it") },
                    onOpenSearch = { nav.goTab("search") },
                    onOpenSettings = { nav.goTab("settings") },
                )
            }
            composable("search") { SearchScreen(onOpenSeries = { nav.navigate("series/$it") }, onBack = { nav.goTab("home") }) }
            composable("settings") { SettingsScreen(onOpenDownloads = { nav.navigate(DOWNLOADS_ROUTE) }, onOpenStats = { nav.navigate(STATS_ROUTE) }) }
            composable(STATS_ROUTE) { StatsScreen(onBack = { nav.popBackStack() }, onOpenSeries = { nav.navigate("series/$it") }) }
            composable(DOWNLOADS_ROUTE) {
                DownloadsScreen(onOpenSeries = { nav.navigate("series/$it") }, onOpenSettings = { nav.goTab("settings") })
            }
            composable(SERIES_ROUTE, arguments = listOf(navArgument("id") { type = NavType.IntType })) { e ->
                SeriesPane(
                    e.arguments?.getInt("id") ?: 0, inline = false, onBack = { nav.popBackStack() },
                    onOpenDownloads = { nav.navigate(DOWNLOADS_ROUTE) },
                )
            }
        }
    }

    if (LocalContext.current.isTv) {
        // margins: some TVs cut off the picture's edges
        Column(Modifier.fillMaxSize().background(bg).padding(horizontal = 20.dp, vertical = 10.dp)) {
            if (!onSeries) TvTopBar(tabs.filter { it.route != DOWNLOADS_ROUTE }.map { it.route to it.label }, lastTab) { nav.goTab(it) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                content()
                SyncPill(syncAlert, rememberSyncPillMode(syncAlert), Modifier.align(Alignment.BottomStart).padding(bottom = 8.dp), interactive = false)
            }
        }
    } else if (wide) {
        Row(Modifier.fillMaxSize().background(bg)) {
            NavigationRail(containerColor = surface) {
                tabs.forEach { t ->
                    NavigationRailItem(
                        selected = lastTab == t.route,
                        onClick = { nav.goTab(t.route) },
                        icon = { tabIcon(t) },
                        label = { Text(t.label, fontSize = 12.sp) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = accent, selectedTextColor = text,
                            indicatorColor = accentSoft,
                            unselectedIconColor = text3, unselectedTextColor = text3,
                        ),
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
                content()
                SyncAlertBar(syncAlert, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    } else {
        Scaffold(
            containerColor = bg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!onSeries) {
                    NavigationBar(containerColor = surface) {
                        tabs.forEach { t ->
                            NavigationBarItem(
                                selected = lastTab == t.route,
                                onClick = { nav.goTab(t.route) },
                                icon = { tabIcon(t) },
                                label = { Text(t.label, fontSize = 12.sp) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = accent, selectedTextColor = text,
                                    indicatorColor = accentSoft,
                                    unselectedIconColor = text3, unselectedTextColor = text3,
                                ),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                content()
                SyncAlertBar(syncAlert, Modifier.align(Alignment.BottomCenter).then(if (onSeries) Modifier.navigationBarsPadding() else Modifier))
            }
        }
    }
}
