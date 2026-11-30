package local.animeseven

import android.app.Application
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import local.animeseven.data.AnimeSevenClient
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.download.Prefetch
import local.animeseven.download.PrefetchStatus
import local.animeseven.sync.GistSync
import local.animeseven.sync.HistoryStore
import local.animeseven.sync.SecretStore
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
    val prefs = AppPrefs(app)

    /** Video cache: stripped TS segments, LRU, size from settings (default 25 GB). Used for playback and prefetch (T8). */
    val mediaCache: SimpleCache by lazy {
        SimpleCache(
            File(app.filesDir, "media-cache"),
            LeastRecentlyUsedCacheEvictor(prefs.cacheLimitGb.value * 1024L * 1024L * 1024L),
            StandaloneDatabaseProvider(app),
        )
    }

    /** Per-episode prefetch status (filesDir/prefetch.json); UI reads it for "downloaded" marks. */
    val prefetchStatus: PrefetchStatus by lazy {
        PrefetchStatus(File(app.filesDir, "prefetch.json")) { mediaCache.cacheSpace }
    }

    init {
        YtCatalog.init(app, okHttp, scope)
        FourHdCatalog.init(app, okHttp, scope)
        FairyCatalog.init(app, okHttp, scope)
        Prefetch.start(this)
    }
}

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

    private val _forceLandscape = MutableStateFlow(sp.getBoolean("forceLandscape", true))
    val forceLandscape: StateFlow<Boolean> = _forceLandscape.asStateFlow()
    fun setForceLandscape(v: Boolean) { sp.edit().putBoolean("forceLandscape", v).apply(); _forceLandscape.value = v }

    /** Takes effect on next app start (cache evictor is built once). */
    private val _cacheLimitGb = MutableStateFlow(sp.getInt("cacheLimitGb", 25))
    val cacheLimitGb: StateFlow<Int> = _cacheLimitGb.asStateFlow()
    fun setCacheLimitGb(v: Int) { sp.edit().putInt("cacheLimitGb", v).apply(); _cacheLimitGb.value = v }
}
