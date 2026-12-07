package local.animeseven.tv

import android.app.UiModeManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.onFocusedBoundsChanged
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.unit.dp
import java.io.File

private var cached: Boolean? = null

/** Running on an Android TV: remote-control layouts, focus ring, bigger text. */
val Context.isTv: Boolean
    get() = cached ?: detectTv(this).also { cached = it }

private fun detectTv(c: Context): Boolean {
    val ui = c.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    if (ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    if (c.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return true
    // debug builds only: `run-as local.animeseven touch files/force_tv` tries TV mode on a phone emulator
    return c.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 && File(c.filesDir, "force_tv").exists()
}

/** A TV is watched from the sofa: everything is laid out on an 800 dp wide screen (normally 960), dialogs and sheets included. */
private const val TV_WIDTH_DP = 800

/** Call from `attachBaseContext` after super; does nothing on phones. */
fun ContextThemeWrapper.applyTvScale(base: Context) {
    if (!base.isTv) return
    val dm = base.resources.displayMetrics
    val dpi = maxOf(dm.widthPixels, dm.heightPixels) * 160 / TV_WIDTH_DP
    applyOverrideConfiguration(
        Configuration().apply {
            densityDpi = dpi
            screenWidthDp = dm.widthPixels * 160 / dpi
            screenHeightDp = dm.heightPixels * 160 / dpi
            smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
        },
    )
}

/** Focus once the target is laid out (a lazy list item or an entering overlay takes a few frames). */
suspend fun FocusRequester.requestWhenReady() {
    repeat(120) {
        withFrameNanos { }
        if (runCatching { requestFocus(FocusDirection.Enter) }.getOrDefault(false)) return
    }
}

/**
 * TV only: draws one white ring around whatever is focused in this window. Sheets, menus and dialogs are windows of
 * their own, so there the focused item is marked by a strong white ripple tint instead.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun TvFocusRing(content: @Composable () -> Unit) {
    if (!LocalContext.current.isTv) {
        content()
        return
    }
    // an app opened without a key press (adb, voice) starts in touch mode, where nothing can be focused
    val input = LocalInputModeManager.current
    LaunchedEffect(Unit) {
        repeat(120) {
            withFrameNanos { }
            if (input.requestInputMode(InputMode.Keyboard)) return@LaunchedEffect
        }
    }
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var focused by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var moved by remember { mutableIntStateOf(0) }
    var frame by remember { mutableIntStateOf(0) }
    // follow the scroll / grow animation that a focus change starts, then stop redrawing
    LaunchedEffect(moved) {
        repeat(30) {
            withFrameNanos { }
            frame++
        }
    }
    val ripple = RippleConfiguration(
        color = Color.White,
        rippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.22f, hoveredAlpha = 0.08f, pressedAlpha = 0.3f),
    )
    CompositionLocalProvider(LocalRippleConfiguration provides ripple) {
        Box(
            Modifier.fillMaxSize()
                .onGloballyPositioned { root = it }
                .onFocusedBoundsChanged { focused = it; moved++ }
                .drawWithContent {
                    drawContent()
                    frame // read: redraw on every tick
                    val r = root?.takeIf { it.isAttached } ?: return@drawWithContent
                    val f = focused?.takeIf { it.isAttached } ?: return@drawWithContent
                    val b = r.localBoundingBoxOf(f)
                    if (b.isEmpty) return@drawWithContent
                    val w = 3.dp.toPx()
                    drawRoundRect(
                        Color.White, Offset(b.left - w / 2, b.top - w / 2), Size(b.width + w, b.height + w),
                        CornerRadius(12.dp.toPx()), style = Stroke(w),
                    )
                },
        ) { content() }
    }
}
