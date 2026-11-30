package local.animeseven

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import local.animeseven.ui.downloads.DownloadsScreen
import local.animeseven.ui.home.HomeScreen
import local.animeseven.ui.search.SearchScreen
import local.animeseven.ui.series.SeriesPane
import local.animeseven.ui.settings.SettingsScreen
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import local.animeseven.download.EpState
import okhttp3.OkHttpClient

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private const val SERIES_ROUTE = "series/{id}"
private const val DOWNLOADS_ROUTE = "downloads"

private val tabs = listOf(
    Tab("home", "หน้าแรก", Icons.Outlined.Home),
    Tab("search", "ค้นหา", Icons.Outlined.Search),
    Tab(DOWNLOADS_ROUTE, "ที่โหลดไว้", Icons.Outlined.Download),
    Tab("settings", "ตั้งค่า", Icons.Outlined.Settings),
)

class MainActivity : ComponentActivity() {
    /** Series id the player asked to open (consumed once by [AppRoot]). */
    private val pendingSeries = mutableStateOf<Int?>(null)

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
                .crossfade(true)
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

    override fun onResume() {
        super.onResume()
        UpdateChecker.of(this).resumePendingInstall()
    }

    companion object {
        const val EXTRA_OPEN_SERIES = "openSeries"

        /** Brings the running app forward on the series page [seriesId] (anything above it, e.g. the player, is closed). */
        fun openSeriesIntent(context: Context, seriesId: Int): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_SERIES, seriesId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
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
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val updateDot = UpdateChecker.of(LocalContext.current).info.collectAsState().value != null
    val container = LocalContext.current.container
    val downloading by remember { container.prefetchStatus.statuses.map { m -> m.values.any { it.state == EpState.Downloading } }.distinctUntilChanged() }
        .collectAsState(false)
    val tabIcon: @Composable (Tab) -> Unit = { t ->
        BadgedBox(badge = { if ((t.route == "settings" && updateDot) || (t.route == DOWNLOADS_ROUTE && downloading)) Badge() }) {
            Icon(t.icon, contentDescription = t.label + if (t.route == DOWNLOADS_ROUTE && downloading) " (กำลังโหลด)" else "")
        }
    }

    // Which tab is highlighted: the current one; on a series page keep the last tab.
    var lastTab by remember { mutableStateOf("home") }
    if (route != null && tabs.any { it.route == route }) lastTab = route
    val onSeries = route == SERIES_ROUTE

    val content: @Composable () -> Unit = {
        NavHost(nav, startDestination = "home", modifier = Modifier.fillMaxSize()) {
            composable("home") {
                HomeScreen(
                    wide = wide,
                    onOpenSeries = { nav.navigate("series/$it") },
                    onOpenSearch = { nav.goTab("search") },
                    onOpenSettings = { nav.goTab("settings") },
                )
            }
            composable("search") { SearchScreen(onOpenSeries = { nav.navigate("series/$it") }, onBack = { nav.goTab("home") }) }
            composable("settings") { SettingsScreen(onOpenDownloads = { nav.navigate(DOWNLOADS_ROUTE) }) }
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

    if (wide) {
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
            Box(Modifier.weight(1f).fillMaxSize()) { content() }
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
            Box(Modifier.padding(padding).fillMaxSize()) { content() }
        }
    }
}
