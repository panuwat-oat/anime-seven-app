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

/** Engine rate equals the chosen one (float noise from YouTube / ExoPlayer ignored). */
fun rateMatches(actual: Float, want: Float): Boolean = kotlin.math.abs(actual - want) < 0.01f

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

/**
 * Portrait watch page (video on top, info + episode list below): only when the window itself is taller than
 * wide and the app is not in split screen. Otherwise the full-screen player (landscape / split screen) is used.
 */
fun isWatchPage(widthDp: Int, heightDp: Int, multiWindow: Boolean): Boolean =
    !multiWindow && widthDp > 0 && heightDp > widthDp

/** Watch layouts outside split screen: [Full] = video only, immersive; [Portrait] = video on top, list below; [Wide] = video + info left, episode column right. */
enum class WatchLayout { Full, Portrait, Wide }

/**
 * [forcedFullscreen] (full-screen button / always-full-screen setting) = [WatchLayout.Full]. Windows at least 600dp wide
 * and 480dp tall (unfolded foldable) = [WatchLayout.Wide]; other taller-than-wide windows = [WatchLayout.Portrait].
 */
fun watchLayoutFor(widthDp: Int, heightDp: Int, multiWindow: Boolean, forcedFullscreen: Boolean): WatchLayout = when {
    multiWindow || forcedFullscreen -> WatchLayout.Full
    widthDp >= 600 && heightDp >= 480 -> WatchLayout.Wide
    isWatchPage(widthDp, heightDp, false) -> WatchLayout.Portrait
    else -> WatchLayout.Full
}

/** Line under the watch page title: "anime-seven · พากย์ไทย · 1080p"; empty parts (and an unknown height) are left out. */
fun watchSubtitle(source: String, lang: String, heightPx: Int): String =
    listOf(source, lang, if (heightPx > 0) "${heightPx}p" else "").filter { it.isNotBlank() }.joinToString(" · ")

/** Episodes of the watch page list: the current one and the ones after it (ascending), then the earlier ones, nearest first. */
data class WatchEpisodes(val upcoming: List<Int>, val earlier: List<Int>)

fun watchEpisodes(eps: List<Int>, current: Int): WatchEpisodes {
    val sorted = eps.distinct().sorted()
    return WatchEpisodes(sorted.filter { it >= current }, sorted.filter { it < current }.reversed())
}

/** Words on an episode row of the watch page. */
fun episodeRowStatus(isCurrent: Boolean, watched: Boolean): String = when {
    isCurrent -> "กำลังเล่น"
    watched -> "ดูแล้ว"
    else -> "ยังไม่ดู"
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

// ---------------------------------------------------------------- video quality

/** Quality choice for the current episode only; every new episode starts at [Best]. */
sealed interface QualityChoice {
    /** Sharpest rendition (default; forceHighestSupportedBitrate). */
    object Best : QualityChoice
    /** A fixed rendition other than the sharpest one. */
    data class Fixed(val height: Int) : QualityChoice
    /** ExoPlayer's adaptive selection (follows network speed). */
    object Auto : QualityChoice
}

/** One row of the quality menu; [hint] is the small grey text on the right (may be empty). */
data class QualityMenuItem(val choice: QualityChoice, val label: String, val hint: String, val selected: Boolean)

/** Distinct positive heights of the stream's video renditions, highest first. */
fun videoHeightsOf(heights: List<Int>): List<Int> = heights.filter { it > 0 }.distinct().sortedDescending()

/** The picker is only worth showing when there is something to choose between. */
fun hasQualityChoice(heights: List<Int>): Boolean = heights.size > 1

/** Height being shown now: the decoded size when known, else what the choice implies, else 0. */
fun currentHeightOf(videoSizeHeight: Int, choice: QualityChoice, heights: List<Int>): Int = when {
    videoSizeHeight > 0 -> videoSizeHeight
    choice is QualityChoice.Fixed -> choice.height
    choice is QualityChoice.Best -> heights.firstOrNull() ?: 0
    else -> 0
}

/** Pill text: "1080p" for best/fixed, "อัตโนมัติ · 360p" (or just "อัตโนมัติ" while unknown) for auto. */
fun qualityPillLabel(choice: QualityChoice, heights: List<Int>, currentHeight: Int): String = when (choice) {
    QualityChoice.Best -> "${heights.firstOrNull() ?: currentHeight}p"
    is QualityChoice.Fixed -> "${choice.height}p"
    QualityChoice.Auto -> if (currentHeight > 0) "อัตโนมัติ · ${currentHeight}p" else "อัตโนมัติ"
}

/** Menu rows, highest first: "ชัดสุด · Np" (default), fixed lower heights (lowest = "ประหยัดเน็ต"), then "อัตโนมัติ". */
fun qualityMenuItems(heights: List<Int>, choice: QualityChoice, currentHeight: Int): List<QualityMenuItem> {
    if (heights.isEmpty()) return emptyList()
    val top = heights.first()
    val low = heights.last()
    val items = ArrayList<QualityMenuItem>()
    items += QualityMenuItem(QualityChoice.Best, "ชัดสุด · ${top}p", "ค่าเริ่มต้น", choice == QualityChoice.Best)
    heights.drop(1).forEach { h ->
        items += QualityMenuItem(
            QualityChoice.Fixed(h), "${h}p", if (h == low) "ประหยัดเน็ต" else "",
            (choice as? QualityChoice.Fixed)?.height == h,
        )
    }
    val auto = choice == QualityChoice.Auto
    items += QualityMenuItem(
        QualityChoice.Auto, "อัตโนมัติ",
        if (auto && currentHeight > 0) "ตอนนี้ ${currentHeight}p" else "ตามความเร็วเน็ต", auto,
    )
    return items
}

const val SLOW_NET_BUFFER_MS = 4000L

/** Hint when buffering for over 4 s on a non-auto choice that is not already the lowest rendition (once per episode). */
fun shouldHintSlowNet(
    choice: QualityChoice, heights: List<Int>, currentHeight: Int, bufferingMs: Long, alreadyShown: Boolean,
): Boolean =
    !alreadyShown && choice != QualityChoice.Auto && heights.size > 1 && currentHeight > heights.last() &&
        bufferingMs > SLOW_NET_BUFFER_MS

fun slowNetHint(currentHeight: Int, lowestHeight: Int): String =
    "กำลังโหลด ${currentHeight}p… เน็ตช้าเลือก ${lowestHeight}p ได้ที่ปุ่มบนขวา"
