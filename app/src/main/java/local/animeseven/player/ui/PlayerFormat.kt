package local.animeseven.player.ui

import kotlin.math.floor

/** Pure helpers for the player UI (no Android) so they can be unit tested on the JVM. */

/** "m:ss" (minutes are not wrapped into hours: 65 min -> "65:00"). Negative / NaN -> "0:00". */
fun formatTime(sec: Double): String {
    val s = if (sec.isNaN() || sec.isInfinite() || sec < 0) 0L else floor(sec).toLong()
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/** "−m:ss" (U+2212 minus) for the time left; never below 0. */
fun formatRemaining(posSec: Double, durSec: Double): String =
    "−" + formatTime((durSec - posSec).coerceAtLeast(0.0))

/** "1.5×", "1×", "1.25×". */
fun formatRate(rate: Float): String {
    val r = Math.round(rate * 100f) / 100f
    val txt = if (r == Math.floor(r.toDouble()).toFloat()) r.toInt().toString()
    else r.toString().trimEnd('0').trimEnd('.')
    return "$txt×"
}

val PLAYBACK_RATES = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)


/** A [start, end] fraction pair (0..1) of the seek bar. */
data class Segment(val start: Float, val end: Float)

data class SeekSegments(val op: Segment?, val ed: Segment?)

/**
 * OP segment = introStart..introEnd, ED segment = dur-outroSkip..dur, as fractions of [durSec].
 * A segment is null when the duration is unknown or its length setting is 0.
 */
fun seekSegments(durSec: Double, introEnd: Double, outroSkip: Double, introStart: Double = 0.0): SeekSegments {
    if (durSec <= 0.0 || durSec.isNaN() || durSec.isInfinite()) return SeekSegments(null, null)
    val op = if (introEnd > 0) Segment((introStart / durSec).coerceIn(0.0, 1.0).toFloat(), (introEnd / durSec).coerceIn(0.0, 1.0).toFloat()) else null
    val ed = if (outroSkip > 0) Segment(((durSec - outroSkip) / durSec).coerceIn(0.0, 1.0).toFloat(), 1f) else null
    return SeekSegments(op, ed)
}

/** pos/dur as a 0..1 fraction (0 when unknown). */
fun fraction(posSec: Double, durSec: Double): Float =
    if (durSec <= 0.0 || durSec.isNaN()) 0f else (posSec / durSec).coerceIn(0.0, 1.0).toFloat()

/** Closest ep to [ep] strictly below / above in a sorted list of episode numbers. */
fun neighbourEp(sortedEps: List<Int>, ep: Int, forward: Boolean): Int? =
    if (forward) sortedEps.firstOrNull { it > ep } else sortedEps.lastOrNull { it < ep }

/** "Swallowed Star มหาศึกล้างพิภพ" -> ("Swallowed Star", "มหาศึกล้างพิภพ"): split at the first Thai letter. */
fun splitTitle(title: String): Pair<String, String> {
    val i = title.indexOfFirst { it in '฀'..'๿' }
    if (i <= 0) return title.trim() to ""
    return title.substring(0, i).trim() to title.substring(i).trim()
}

enum class PlayerLayout { Panel, Overlay, OverlayCompact }

/**
 * Split-screen layout from the player window's own size: much taller than 16:9 (h/w > 0.75) -> controls panel
 * under the video; otherwise floating controls, without the centre +-10 buttons when under 480dp tall.
 */
fun playerLayoutFor(widthDp: Int, heightDp: Int): PlayerLayout = when {
    widthDp > 0 && heightDp.toFloat() / widthDp > 0.75f -> PlayerLayout.Panel
    heightDp < 480 -> PlayerLayout.OverlayCompact
    else -> PlayerLayout.Overlay
}

/** One audio rendition of the current stream (e.g. Thai / English dub). */
data class AudioOption(val label: String, val language: String?, val selected: Boolean)

/** Name in the menu: the stream's own label ("ภาษาไทย", "English"), else the language code, else "เสียง <n>". */
fun audioMenuLabel(label: String?, language: String?, index: Int): String =
    label?.takeIf { it.isNotBlank() } ?: language?.takeIf { it.isNotBlank() && it != "und" }?.let { audioShortName(it, null) }
        ?: "เสียง ${index + 1}"

/** Short name for the button: "ไทย" / "อังกฤษ", else the stream label. */
fun audioShortName(language: String?, label: String?): String = when (language?.lowercase()?.substringBefore('-')) {
    "th", "tha" -> "ไทย"
    "en", "eng" -> "อังกฤษ"
    else -> label?.takeIf { it.isNotBlank() } ?: language.orEmpty()
}
