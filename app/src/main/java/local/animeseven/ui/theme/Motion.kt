package local.animeseven.ui.theme

import local.animeseven.tv.isTv
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Motion tokens (mockup v10-motion): durations in ms and the two easings. */
object Motion {
    const val Press = 100
    const val Fast = 150
    const val Medium = 250
    const val Slow = 300

    /** Coil image crossfade. */
    const val Crossfade = 200

    /** Things arriving: quick start, long soft landing. */
    val Enter = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Things leaving: slow start, quick finish. */
    val Exit = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    /** Stagger between list items when a feed changes. */
    const val Stagger = 30
    const val StaggerCap = 8
}

/** True when the system animation scale is 0 ("remove animations"): use fades only, no movement. */
@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

/** Press feedback: scales to 0.97 while [interactionSource] is pressed (keeps the ripple of the clickable). TV: grows a little while focused. */
fun Modifier.pressScale(interactionSource: InteractionSource, pressed: Float = 0.97f): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val grow = isFocused && LocalContext.current.isTv
    val s by animateFloatAsState(
        if (reduced) 1f else if (isPressed) pressed else if (grow) 1.04f else 1f,
        tween(Motion.Press, easing = Motion.Enter), label = "pressScale",
    )
    graphicsLayer { scaleX = s; scaleY = s }
}

/** A fresh [MutableInteractionSource] to share between `clickable(interactionSource = …)` and [pressScale]. */
@Composable
fun rememberPressSource(): MutableInteractionSource = remember { MutableInteractionSource() }

/** clickable + long-click with [pressScale] feedback and the normal ripple. Scale is applied outside any later clip. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressClickable(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    shape: Shape? = null,
    onClickLabel: String? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    pressScale(src).then(if (shape != null) Modifier.clip(shape) else Modifier).combinedClickable(
        interactionSource = src, indication = LocalIndication.current, enabled = enabled, role = role,
        onClickLabel = onClickLabel, onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = onClick,
    )
}

/**
 * Feed item entrance: fades in and rises 10dp over 250ms, staggered 30ms per item (first [Motion.StaggerCap] only).
 * [play] false = already shown, appear at once (scrolling back, recomposition).
 */
fun Modifier.enterRise(play: Boolean, index: Int): Modifier = composed {
    val reduced = rememberReducedMotion()
    val a = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (play) a.animateTo(1f, tween(Motion.Medium, delayMillis = index.coerceIn(0, Motion.StaggerCap) * Motion.Stagger, easing = Motion.Enter))
    }
    graphicsLayer {
        alpha = a.value
        if (!reduced) translationY = (1f - a.value) * 10.dp.toPx()
    }
}
