package local.animeseven.player.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import androidx.window.layout.WindowMetricsCalculator
import local.animeseven.container
import local.animeseven.ui.theme.AnimeSevenTheme
import kotlin.math.max
import kotlin.math.min

/** Full-screen landscape player. Start with [intent]. */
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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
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
                    onBack = { finish() },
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

    /** Split screen: free orientation + visible system bars. Full screen: landscape + immersive (as before). */
    private fun applyWindowMode() {
        applyOrientation()
        if (isInMultiWindowMode) showSystemBars() else hideSystemBars()
    }

    // configChanges covers screenSize, so entering/leaving split screen and divider drags land here (no recreate).
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyWindowMode()
    }

    /** Landscape unless the user turned it off, the screen is nearly square (unfolded foldable) or we are in split screen. */
    private fun applyOrientation() {
        val b = WindowMetricsCalculator.getOrCreate().computeMaximumWindowMetrics(this).bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val aspect = if (min(w, h) > 0f) max(w, h) / min(w, h) else 2f
        val force = !isInMultiWindowMode && container.prefs.forceLandscape.value && aspect >= 1.3f
        val want =
            if (force) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (requestedOrientation != want) requestedOrientation = want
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
        if (hasFocus && !isInMultiWindowMode) hideSystemBars()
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
        super.onStop()
    }

    companion object {
        const val EXTRA_SLUG = "slug"
        const val EXTRA_SERIES_ID = "seriesId"
        const val EXTRA_EP = "ep"

        /** seriesId = anime-seven series id (`/3113/`), ep = episode number to play. */
        fun intent(context: Context, slug: String, seriesId: Int, ep: Int): Intent =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_SLUG, slug).putExtra(EXTRA_SERIES_ID, seriesId).putExtra(EXTRA_EP, ep)
    }
}
