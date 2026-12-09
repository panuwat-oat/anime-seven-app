package local.animeseven

import local.animeseven.tv.isTv
import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import local.animeseven.data.AnimeSevenClient
import local.animeseven.data.HdrServerChoice
import local.animeseven.data.EpisodeThumbs
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.HdrCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.download.Downloads
import local.animeseven.download.PinStore
import local.animeseven.download.PinnedLruEvictor
import local.animeseven.download.Prefetch
import local.animeseven.download.PrefetchStatus
import local.animeseven.stats.AniListHttp
import local.animeseven.stats.GenreStore
import local.animeseven.stats.StatsStore
import local.animeseven.sync.EventSync
import local.animeseven.sync.EventsSync
import local.animeseven.sync.firebase.FirebaseEvents
import local.animeseven.sync.GistSync
import local.animeseven.sync.SyncRouter
import local.animeseven.sync.firebase.FirebaseAuth
import local.animeseven.sync.firebase.FirebaseConfig
import local.animeseven.sync.firebase.FirebaseUrls
import local.animeseven.sync.firebase.Migration
import local.animeseven.sync.firebase.MigrationRunner
import local.animeseven.sync.firebase.FirebaseSync
import local.animeseven.sync.firebase.OkHttpRestApi
import local.animeseven.sync.OkHttpGitHubApi
import local.animeseven.sync.HistoryPushWorker
import local.animeseven.sync.HistoryStore
import local.animeseven.sync.SecretStore
import local.animeseven.sync.SyncAlert
import java.io.File

/** Single place that builds the app's long-lived objects. Get it with `context.container`. */
class AnimeSevenApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as AnimeSevenApp).container

@OptIn(UnstableApi::class)
class AppContainer(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val client = AnimeSevenClient(app)
    /** Same OkHttp (cookie jar shared with the Cloudflare WebView) for everything. */
    val okHttp get() = client.http
    val history = HistoryStore(app)
    val secrets = SecretStore(app)
    val gist = GistSync(history, secrets, okHttp, scope)
    private val restApi = OkHttpRestApi(okHttp)
    val firebaseAuth = FirebaseAuth(restApi, FirebaseConfig.fromBuildConfig(), secrets)
    val firebase = FirebaseSync(history, firebaseAuth, restApi, FirebaseUrls.dbBase(FirebaseConfig.fromBuildConfig().databaseURL), scope)
    /** History sync for the UI and workers: gist until signed in to Firebase, then Firebase. */
    val sync = SyncRouter(gist, firebase, firebaseAuth, history, scope)
    val syncAlert = SyncAlert(sync, scope, tv = app.isTv)
    val prefs = AppPrefs(app)
    /** 123-hdr: dub / sub pick per series (device-local). */
    val hdrServer = HdrServerChoice(app)

    /** Raw viewing log (filesDir/events/YYYY-MM.jsonl), its own secret gist, and the AniList genre cache. All device-local except the gist. */
    val stats = StatsStore(File(app.filesDir, "events"), File(app.filesDir, "stats-state.json"))
    val eventSync = EventSync(
        stats, OkHttpGitHubApi(okHttp) { secrets.token },
        token = { secrets.token }, gistId = { secrets.eventsGistId }, setGistId = { secrets.eventsGistId = it }, scope = scope,
    )
    val firebaseEvents = FirebaseEvents(stats, firebaseAuth, restApi, FirebaseUrls.dbBase(FirebaseConfig.fromBuildConfig().databaseURL), scope)
    /** Event-log sync for the app: gist until signed in to Firebase, then Firebase. [eventSync] stays for the gist id in ExportSheet. */
    val events: EventsSync get() = if (sync.usingFirebase) firebaseEvents else eventSync
    /** First Firebase sign-in: pulls the old gist once, then drops the GitHub token. Run by the connect sheet. */
    private val migrationImpl = Migration(
        secrets, gist, eventSync, firebase, firebaseEvents, firebaseAuth, restApi,
        FirebaseUrls.dbBase(FirebaseConfig.fromBuildConfig().databaseURL),
        seriesCount = { history.history.value.values.count { !it.deleted } },
        eventCount = { stats.allEvents().size },
    )
    val migration = MigrationRunner { migrationImpl.run() }
    val genres = GenreStore(
        File(app.filesDir, "genres-cache.json"),
        AniListHttp { json ->
            withContext(Dispatchers.IO) {
                val req = Request.Builder().url("https://graphql.anilist.co")
                    .header("Accept", "application/json")
                    .post(json.toRequestBody("application/json; charset=utf-8".toMediaType())).build()
                okHttp.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
            }
        },
    )

    /** New-episode bookkeeping (device-local, never synced). */
    val newEps by lazy { local.animeseven.ui.home.NewEpisodeStore(app) }

    /** Per-episode 16:9 pictures (filesDir/ep-thumbs.json), local only: never part of the synced history. */
    val epThumbs by lazy { EpisodeThumbs(File(app.filesDir, "ep-thumbs.json")) }

    /** Cache keys of manually downloaded episodes (filesDir/pins.json); must exist before [mediaCache]. */
    val pins = PinStore(File(app.filesDir, "pins.json"))

    /** Video cache: stripped TS segments, LRU (pinned = manual downloads are skipped), size from settings (default 25 GB). Used for playback and prefetch (T8). */
    val mediaCache: SimpleCache by lazy {
        SimpleCache(
            File(app.filesDir, "media-cache"),
            PinnedLruEvictor(prefs.cacheLimitGb.value * 1024L * 1024L * 1024L, pins::isPinned),
            StandaloneDatabaseProvider(app),
        )
    }

    /** Per-episode prefetch status (filesDir/prefetch.json); UI reads it for "downloaded" marks. */
    val prefetchStatus: PrefetchStatus by lazy {
        PrefetchStatus(File(app.filesDir, "prefetch.json")) { mediaCache.cacheSpace }
    }

    init {
        stats.onChange = { now -> events.schedulePush(now) }
        scope.launch {
            while (true) {
                delay(10_000)
                stats.flush()
            }
        }
        syncWhileOnScreen()
        YtCatalog.init(app, okHttp, scope)
        FourHdCatalog.init(app, okHttp, scope)
        HdrCatalog.init(app, okHttp, scope)
        FairyCatalog.init(app, okHttp, scope)
        Prefetch.start(this)
        Downloads.resumeAtStart(this)
    }

    /** Any activity started = poll the history gist; the last one stopped = make sure our own progress gets out. */
    private fun syncWhileOnScreen() {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var started = 0
            private var poll: Job? = null

            override fun onActivityStarted(activity: Activity) {
                if (started++ == 0) poll = scope.launch { sync.liveLoop() }
            }

            override fun onActivityStopped(activity: Activity) {
                if (--started > 0) return
                poll?.cancel()
                if (secrets.gistId != null || firebaseAuth.signedIn) HistoryPushWorker.enqueue(app)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}

/** Start value of the always-full-screen switch: only an explicitly stored old "force landscape = on" carries over. */
fun alwaysFullscreenDefault(hadOldSwitch: Boolean, oldValue: Boolean): Boolean = hadOldSwitch && oldValue

/** Small device-local settings (not synced). */
class AppPrefs(context: Context) {
    private val sp = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    private val _playbackRate = MutableStateFlow(sp.getFloat("playbackRate", 1f))
    val playbackRate: StateFlow<Float> = _playbackRate.asStateFlow()
    fun setPlaybackRate(v: Float) { sp.edit().putFloat("playbackRate", v).apply(); _playbackRate.value = v }

    /** Media volume index used last time in the player on this device, -1 = never set. */
    var playerVolume: Int
        get() = sp.getInt("playerVolume", -1)
        set(v) { sp.edit().putInt("playerVolume", v).apply() }

    private val _autoNext = MutableStateFlow(sp.getBoolean("autoNext", true))
    val autoNext: StateFlow<Boolean> = _autoNext.asStateFlow()
    fun setAutoNext(v: Boolean) { sp.edit().putBoolean("autoNext", v).apply(); _autoNext.value = v }

    /**
     * "เปิดหน้าดูแบบเต็มจอเสมอ": the player starts in forced landscape full screen (back leaves it), no portrait page.
     * Default off; a phone that had turned the old "บังคับแนวนอนตอนเล่น" switch on keeps it on.
     */
    private val _alwaysFullscreen = MutableStateFlow(
        sp.getBoolean("alwaysFullscreen", alwaysFullscreenDefault(sp.contains("forceLandscape"), sp.getBoolean("forceLandscape", false))),
    )
    val alwaysFullscreen: StateFlow<Boolean> = _alwaysFullscreen.asStateFlow()
    fun setAlwaysFullscreen(v: Boolean) { sp.edit().putBoolean("alwaysFullscreen", v).apply(); _alwaysFullscreen.value = v }

    /** Takes effect on next app start (cache evictor is built once). */
    /** Automatic prefetch of the next episodes (Wi-Fi only); starts off on a TV (small storage). Off = [local.animeseven.download.PrefetchWorker] does nothing. */
    private val _prefetchAuto = MutableStateFlow(sp.getBoolean("prefetchAuto", !context.isTv))
    val prefetchAuto: StateFlow<Boolean> = _prefetchAuto.asStateFlow()
    fun setPrefetchAuto(v: Boolean) { sp.edit().putBoolean("prefetchAuto", v).apply(); _prefetchAuto.value = v }

    /** Manual downloads may use mobile data without asking. */
    private val _downloadMetered = MutableStateFlow(sp.getBoolean("downloadMetered", false))
    val downloadMetered: StateFlow<Boolean> = _downloadMetered.asStateFlow()
    fun setDownloadMetered(v: Boolean) { sp.edit().putBoolean("downloadMetered", v).apply(); _downloadMetered.value = v }

    /** The notification permission was already asked for (first manual download, Android 13+). */
    var notificationAsked: Boolean
        get() = sp.getBoolean("notificationAsked", false)
        set(v) { sp.edit().putBoolean("notificationAsked", v).apply() }

    private val _cacheLimitGb = MutableStateFlow(sp.getInt("cacheLimitGb", 25))
    val cacheLimitGb: StateFlow<Int> = _cacheLimitGb.asStateFlow()
    fun setCacheLimitGb(v: Int) { sp.edit().putInt("cacheLimitGb", v).apply(); _cacheLimitGb.value = v }
}
