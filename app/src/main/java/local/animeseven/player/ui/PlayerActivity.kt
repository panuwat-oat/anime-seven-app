package local.animeseven.player.ui

import android.view.KeyEvent
import local.animeseven.tv.applyTvScale
import local.animeseven.tv.isTv
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import local.animeseven.MainActivity
import local.animeseven.R
import local.animeseven.container
import local.animeseven.ui.theme.AnimeSevenTheme

/**
 * Player. Window taller than wide (and not split screen) = portrait watch page (video on top, episodes below,
 * system bars visible); otherwise full screen with immersive bars. The full-screen button forces landscape;
 * back from that forced landscape returns to portrait instead of leaving. Start with [intent].
 */
@UnstableApi
class PlayerActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels {
        viewModelFactory {
            initializer {
                PlayerViewModel(
                    application,
                    slug = intent.getStringExtra(EXTRA_SLUG).orEmpty(),
                    seriesId = intent.getIntExtra(EXTRA_SERIES_ID, 0),
                    startEp = intent.getIntExtra(EXTRA_EP, 1),
                )
            }
        }
    }

    /** Landscape forced: by the full-screen button (back returns to the portrait page) or by the always-full-screen setting (back leaves). */
    private var fullscreenForced by mutableStateOf(false)
    private var forcedByPref = false

    private val exitFullscreenOnBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = exitForcedFullscreen()
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        applyTvScale(newBase)
    }

    /** TV remote: set by [PlayerScreen]; returns true when it used the key. */
    private var onRemoteKey: ((KeyEvent) -> Boolean)? = null
    private var usedKey = 0

    // here and not in Compose: nothing has focus while a video plays, and YouTube's WebView must not get the keys
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (onRemoteKey?.invoke(event) == true) {
                usedKey = event.keyCode
                return true
            }
        } else if (event.action == KeyEvent.ACTION_UP && usedKey == event.keyCode) {
            usedKey = 0
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // dark status / navigation bars: the page is black even when the phone is in light mode
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // watch page slides up from the bottom (300 ms) and back down (250 ms)
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.slide_up_in, R.anim.hold)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.hold, R.anim.slide_down_out)
        } else if (savedInstanceState == null) {
            @Suppress("DEPRECATION") overridePendingTransition(R.anim.slide_up_in, R.anim.hold)
        }
        fullscreenForced = savedInstanceState?.getBoolean(STATE_FULLSCREEN) == true
        forcedByPref = savedInstanceState?.getBoolean(STATE_BY_PREF) == true
        if (savedInstanceState == null && (isTv || !isInMultiWindowMode && container.prefs.alwaysFullscreen.value)) {
            fullscreenForced = true
            forcedByPref = true
        }
        exitFullscreenOnBack.isEnabled = fullscreenForced && !forcedByPref
        onBackPressedDispatcher.addCallback(this, exitFullscreenOnBack)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        applyWindowMode()

        setContent {
            AnimeSevenTheme {
                PlayerScreen(
                    vm = vm,
                    multiWindow = { isInMultiWindowMode },
                    fullscreenForced = fullscreenForced,
                    onRemote = if (isTv) ({ onRemoteKey = it }) else null,
                    onBack = { if (fullscreenForced && !forcedByPref) exitForcedFullscreen() else finish() },
                    onFullscreen = ::enterForcedFullscreen,
                    onOpenSeries = ::openSeriesPage,
                    onConnectSync = ::openSyncSettings,
                    onOpenWeb = { url ->
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: Exception) {
                        }
                    },
                )
            }
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < 34) @Suppress("DEPRECATION") overridePendingTransition(R.anim.hold, R.anim.slide_down_out)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_FULLSCREEN, fullscreenForced)
        outState.putBoolean(STATE_BY_PREF, forcedByPref)
    }

    private fun onWatchPage(cfg: Configuration = resources.configuration): Boolean =
        watchLayoutFor(cfg.screenWidthDp, cfg.screenHeightDp, isInMultiWindowMode, fullscreenForced) != WatchLayout.Full

    /**
     * Orientation follows the sensor / the phone's own lock, except while the full-screen button has forced landscape.
     * System bars: shown on the portrait page and in split screen, hidden (immersive) in full screen.
     */
    private fun applyWindowMode(cfg: Configuration = resources.configuration) {
        val want =
            if (fullscreenForced && !isInMultiWindowMode) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (requestedOrientation != want) requestedOrientation = want
        if (isInMultiWindowMode || onWatchPage(cfg)) showSystemBars() else hideSystemBars()
    }

    // configChanges covers screenSize, so rotation, entering/leaving split screen and divider drags land here (no recreate).
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyWindowMode(newConfig)
    }

    private fun enterForcedFullscreen() {
        fullscreenForced = true
        forcedByPref = false
        exitFullscreenOnBack.isEnabled = true
        applyWindowMode()
    }

    private fun exitForcedFullscreen() {
        fullscreenForced = false
        exitFullscreenOnBack.isEnabled = false
        applyWindowMode()
    }

    /** "หน้าเรื่อง": close the player and show that series' page in the main screen. */
    private fun openSeriesPage() {
        val id = vm.seriesId
        if (id > 0) startActivity(MainActivity.openSeriesIntent(this, id))
        finish()
    }

    /** The sync pill's "ตั้งค่า" (token expired): close the player and open the connect sheet. */
    private fun openSyncSettings() {
        container.syncAlert.connectRequested.value = true
        startActivity(MainActivity.frontIntent(this))
        finish()
    }

    private fun showSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isInMultiWindowMode && !onWatchPage()) hideSystemBars()
    }

    // Player volume is remembered per device: entering the player applies the media volume used here last
    // time, leaving it saves that level and puts back the volume other apps had.
    // onResume/onPause, not onStart/onStop: Android ignores setStreamVolume once the app is in the background.
    private var systemVolume = -1

    override fun onResume() {
        super.onResume()
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        systemVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val saved = container.prefs.playerVolume
        if (saved >= 0 && saved != systemVolume) {
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0) }
        }
    }

    override fun onPause() {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        container.prefs.playerVolume = now
        if (systemVolume >= 0 && systemVolume != now) {
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, systemVolume, 0) }
        }
        systemVolume = -1
        super.onPause()
    }

    override fun onStop() {
        vm.onLeave()
        container.stats.flush()
        container.eventSync.schedulePush(true)
        super.onStop()
    }

    companion object {
        const val EXTRA_SLUG = "slug"
        const val EXTRA_SERIES_ID = "seriesId"
        const val EXTRA_EP = "ep"
        private const val STATE_FULLSCREEN = "fullscreenForced"
        private const val STATE_BY_PREF = "forcedByPref"

        /** seriesId = anime-seven series id (`/3113/`), ep = episode number to play. */
        fun intent(context: Context, slug: String, seriesId: Int, ep: Int): Intent =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_SLUG, slug).putExtra(EXTRA_SERIES_ID, seriesId).putExtra(EXTRA_EP, ep)
    }
}
