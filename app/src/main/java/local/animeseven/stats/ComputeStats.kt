package local.animeseven.stats

import kotlinx.serialization.json.JsonArray
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class StatsRange(val key: String, val days: Int?) {
    D7("7d", 7), D30("30d", 30), ALL("all", null);

    companion object {
        fun of(key: String): StatsRange = entries.firstOrNull { it.key == key } ?: D7
    }
}

data class StatsBar(val label: String, val sec: Long, val bySeries: Map<String, Long>)
data class TimeOfDay(val morning: Long, val afternoon: Long, val evening: Long, val night: Long) {
    val total: Long get() = morning + afternoon + evening + night
}
data class GenreStat(val genre: String, val sec: Long)
data class SeriesStat(val slug: String, val title: String, val sec: Long, val eps: Int)
data class SkipOpStat(val skipped: Int, val of: Int)
data class SpeedStat(val rate: Double, val sharePct: Int, val otherRate: Double?)
data class AbandonedStat(val slug: String, val title: String, val sec: Long)
data class SearchStat(val q: String, val count: Int)
data class SearchesStat(val total: Int, val top: List<SearchStat>)

data class StatsResult(
    /** `yyyy-MM-dd` (local) of the first day of the range. */
    val rangeStartDay: String,
    val rangeStartDayNum: Long,
    val todayNum: Long,
    val totalSec: Long,
    /** Previous equal-length period; null for [StatsRange.ALL]. */
    val prevTotalSec: Long?,
    val activeDays: Int,
    val daysInRange: Int,
    val avgPerDaySec: Long,
    val episodes: Int,
    val finishedEps: Int,
    val series: Int,
    val newSeries: Int,
    val bars: List<StatsBar>,
    val timeOfDay: TimeOfDay,
    /** All genres, sorted by sec desc then label; the screen shows the top 5, the CSV all. */
    val genres: List<GenreStat>,
    val unknownGenreSeries: List<String>,
    /** Top 5. */
    val topSeries: List<SeriesStat>,
    val skipOp: SkipOpStat,
    val speed: SpeedStat?,
    val abandoned: List<AbandonedStat>,
    val searches: SearchesStat,
    /** Titles of every series with watch time in range (for the unknown-genre row and the picker). */
    val seriesTitles: Map<String, String>,
    /** Local day of the very first event after the clear (null = no events). */
    val firstEventDay: Long?,
    /** Events other than config / clear / genre_set: 0 = nothing collected yet. */
    val contentEvents: Int,
)

private const val DAY_MS = 86_400_000L

private class W(val slug: String, val ep: Int, val sec: Double, val rate: Double, val t: Long, val day: Long)

private fun localDay(t: Long, tzOffsetMin: Int): Long = Math.floorDiv(t + tzOffsetMin * 60_000L, DAY_MS)

private fun localHour(t: Long, tzOffsetMin: Int): Int =
    Math.floorMod(Math.floorDiv(t + tzOffsetMin * 60_000L, 3_600_000L), 24L).toInt()

private fun latestTitles(events: List<StatsEvent>): Map<String, String> {
    val out = HashMap<String, String>()
    for (e in events) { // sorted by t
        val slug = e.str("slug") ?: continue
        val title = e.str("title")?.takeIf { it.isNotBlank() } ?: continue
        out[slug] = title
    }
    return out
}

private fun watchOf(events: List<StatsEvent>, tz: Int): List<W> = events.mapNotNull { e ->
    if (e.type != "watch") return@mapNotNull null
    val slug = e.str("slug") ?: return@mapNotNull null
    val sec = e.dbl("sec") ?: return@mapNotNull null
    if (sec <= 0.0) return@mapNotNull null
    W(slug, e.int("ep") ?: 0, sec, e.dbl("rate") ?: 1.0, e.t, localDay(e.t, tz))
}

private fun startDayOf(range: StatsRange, today: Long, firstDay: Long?): Long = when (range) {
    StatsRange.D7 -> today - 6
    StatsRange.D30 -> today - 29
    StatsRange.ALL -> firstDay ?: today
}

/**
 * Pure stats of the spec §5; the Android and desktop apps must give the same numbers for the same events.
 * [genresOf] returns null when a series' genres are unknown (manual `genre_set` events override it).
 * [titleFallback] is used for a series that has no title in any event (history title).
 */
fun computeStats(
    eventsIn: Collection<StatsEvent>,
    range: StatsRange,
    nowMs: Long,
    tzOffsetMin: Int,
    genresOf: (String) -> List<String>?,
    titleFallback: (String) -> String? = { null },
): StatsResult {
    val events = EventLog.afterClear(eventsIn)
    val today = localDay(nowMs, tzOffsetMin)
    val firstDay = events.minOfOrNull { localDay(it.t, tzOffsetMin) }
    val startDay = startDayOf(range, today, firstDay)
    val daysInRange = range.days ?: (today - startDay + 1).toInt().coerceAtLeast(1)
    fun inRange(day: Long) = day in startDay..today

    val watch = watchOf(events, tzOffsetMin)
    val wIn = watch.filter { inRange(it.day) }
    val titles = latestTitles(events)
    fun titleOf(slug: String) = titles[slug] ?: titleFallback(slug) ?: slug

    // ---- tiles
    val totalD = wIn.sumOf { it.sec }
    val prevTotal = range.days?.let { n ->
        watch.filter { it.day in (startDay - n)..(startDay - 1) }.sumOf { it.sec }.roundToLong()
    }
    val activeDays = wIn.map { it.day }.toSet().size
    val epSet = wIn.map { it.slug to it.ep }.toSet()
    val seriesSet = wIn.map { it.slug }.toSet()
    val finishedEps = events.filter { it.type == "ep_end" && inRange(localDay(it.t, tzOffsetMin)) }
        .mapNotNull { e -> e.str("slug")?.let { it to (e.int("ep") ?: 0) } }.toSet().size
    val firstSeen = HashMap<String, Long>()
    for (e in events) { // sorted: first occurrence = earliest
        val slug = e.str("slug") ?: continue
        firstSeen.putIfAbsent(slug, e.t)
    }
    val newSeries = seriesSet.count { s -> firstSeen[s]?.let { inRange(localDay(it, tzOffsetMin)) } == true }

    // ---- bars
    fun bar(label: String, lo: Long, hi: Long): StatsBar {
        val by = HashMap<String, Double>()
        for (w in wIn) if (w.day in lo..hi) by.merge(w.slug, w.sec, Double::plus)
        return StatsBar(label, by.values.sum().roundToLong(), by.mapValues { it.value.roundToLong() })
    }
    val bars: List<StatsBar> = when (range) {
        StatsRange.D7 -> (0..6).map { i ->
            val d = today - 6 + i
            val wd = LocalDate.ofEpochDay(d).dayOfWeek.value % 7
            bar(if (i == 6) "วันนี้" else THAI_WEEKDAY_SHORT[wd], d, d)
        }
        StatsRange.D30 -> (4 downTo 0).mapNotNull { k ->
            val hi = today - 7L * k
            val lo = maxOf(today - 7L * k - 6, startDay)
            if (hi < startDay) null else bar(thaiShortDate(lo), lo, hi)
        }
        StatsRange.ALL -> {
            val first = LocalDate.ofEpochDay(startDay)
            val cur = LocalDate.ofEpochDay(today)
            val curIdx = cur.year * 12 + cur.monthValue - 1
            val firstIdx = maxOf(first.year * 12 + first.monthValue - 1, curIdx - 11)
            (firstIdx..curIdx).map { idx ->
                val lo = LocalDate.of(idx / 12, idx % 12 + 1, 1)
                bar(THAI_MONTH_SHORT[idx % 12], lo.toEpochDay(), lo.plusMonths(1).toEpochDay() - 1)
            }
        }
    }

    // ---- time of day
    var mo = 0.0; var af = 0.0; var ev = 0.0; var ni = 0.0
    for (w in wIn) when (localHour(w.t, tzOffsetMin)) {
        in 6..11 -> mo += w.sec
        in 12..17 -> af += w.sec
        in 18..21 -> ev += w.sec
        else -> ni += w.sec
    }
    val tod = TimeOfDay(mo.roundToLong(), af.roundToLong(), ev.roundToLong(), ni.roundToLong())

    // ---- genres
    val secBySeries = HashMap<String, Double>()
    for (w in wIn) secBySeries.merge(w.slug, w.sec, Double::plus)
    val overrides = EventLog.genreOverrides(events)
    val genreSec = HashMap<String, Double>()
    val unknown = ArrayList<String>()
    for ((slug, sec) in secBySeries) {
        val gs = overrides[slug]?.takeIf { it.isNotEmpty() } ?: genresOf(slug)
        if (gs == null) unknown.add(slug) else for (g in gs.distinct()) genreSec.merge(g, sec, Double::plus)
    }
    val genres = genreSec.map { GenreStat(it.key, it.value.roundToLong()) }
        .sortedWith(compareByDescending<GenreStat> { it.sec }.thenBy { it.genre })
    val unknownSorted = unknown.sortedWith(compareByDescending<String> { secBySeries[it] }.thenBy { it })

    // ---- top series
    val epsBySeries = wIn.groupBy({ it.slug }, { it.ep }).mapValues { it.value.toSet().size }
    val top = secBySeries.entries
        .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
        .take(5)
        .map { SeriesStat(it.key, titleOf(it.key), it.value.roundToLong(), epsBySeries[it.key] ?: 0) }

    // ---- behaviour
    val skipSet = events.filter { it.type == "skip_op" }
        .mapNotNull { e -> e.str("slug")?.let { it to (e.int("ep") ?: 0) } }.toSet()
    val skipOp = SkipOpStat(epSet.count { it in skipSet }, epSet.size)

    val byRate = HashMap<Double, Double>()
    for (w in wIn) byRate.merge((w.rate * 100).roundToLong() / 100.0, w.sec, Double::plus)
    val rates = byRate.entries.sortedWith(compareByDescending<Map.Entry<Double, Double>> { it.value }.thenBy { it.key })
    val speed = rates.firstOrNull()?.let { top1 ->
        val share = if (totalD > 0) (top1.value / totalD * 100).roundToInt() else 0
        SpeedStat(top1.key, share, rates.getOrNull(1)?.key)
    }

    val allSec = watch.groupBy { it.slug }.mapValues { e -> e.value.sumOf { it.sec } }
    val playsBySlug = events.filter { it.type == "play" }.mapNotNull { e -> e.str("slug")?.let { it to e.t } }
        .groupBy({ it.first }, { it.second })
    val abandoned = playsBySlug.mapNotNull { (slug, ts) ->
        val first = ts.min()
        val fDay = localDay(first, tzOffsetMin)
        val ok = inRange(fDay) && first <= nowMs - 7 * DAY_MS && (allSec[slug] ?: 0.0) < 300.0 &&
            ts.none { localDay(it, tzOffsetMin) > fDay }
        if (ok) first to AbandonedStat(slug, titleOf(slug), (allSec[slug] ?: 0.0).roundToLong()) else null
    }.sortedByDescending { it.first }.map { it.second }

    // ---- searches
    val qs = events.filter { it.type == "search" && inRange(localDay(it.t, tzOffsetMin)) }
    val count = HashMap<String, Int>()
    val lastT = HashMap<String, Long>()
    for (e in qs) {
        val q = e.str("q")?.trim()?.lowercase().orEmpty()
        if (q.isEmpty()) continue
        count.merge(q, 1, Int::plus)
        lastT[q] = maxOf(lastT[q] ?: 0L, e.t)
    }
    val topQ = count.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { lastT[it.key] })
        .take(5).map { SearchStat(it.key, it.value) }

    val content = events.count { it.type !in META_TYPES }

    return StatsResult(
        rangeStartDay = isoDay(startDay),
        rangeStartDayNum = startDay,
        todayNum = today,
        totalSec = totalD.roundToLong(),
        prevTotalSec = prevTotal,
        activeDays = activeDays,
        daysInRange = daysInRange,
        avgPerDaySec = (totalD / daysInRange).roundToLong(),
        episodes = epSet.size,
        finishedEps = finishedEps,
        series = seriesSet.size,
        newSeries = newSeries,
        bars = bars,
        timeOfDay = tod,
        genres = genres,
        unknownGenreSeries = unknownSorted,
        topSeries = top,
        skipOp = skipOp,
        speed = speed,
        abandoned = abandoned,
        searches = SearchesStat(qs.size, topQ),
        seriesTitles = secBySeries.keys.associateWith(::titleOf),
        firstEventDay = firstDay,
        contentEvents = content,
    )
}

private val META_TYPES = setOf("config", "clear", "genre_set")

/**
 * CSV of the summary for [range]: one row per (local date, series) with watch time.
 * `date,slug,title,genres,watch_min,episodes,finished_eps`, genres joined with `|`, minutes with 1 decimal.
 */
fun buildStatsCsv(
    eventsIn: Collection<StatsEvent>,
    range: StatsRange,
    nowMs: Long,
    tzOffsetMin: Int,
    genresOf: (String) -> List<String>?,
    titleFallback: (String) -> String? = { null },
): String {
    val events = EventLog.afterClear(eventsIn)
    val today = localDay(nowMs, tzOffsetMin)
    val startDay = startDayOf(range, today, events.minOfOrNull { localDay(it.t, tzOffsetMin) })
    val titles = latestTitles(events)
    val overrides = EventLog.genreOverrides(events)
    val wIn = watchOf(events, tzOffsetMin).filter { it.day in startDay..today }
    val ends = events.filter { it.type == "ep_end" }.mapNotNull { e ->
        e.str("slug")?.let { Triple(localDay(e.t, tzOffsetMin), it, e.int("ep") ?: 0) }
    }
    val rows = wIn.groupBy { it.day to it.slug }.entries
        .sortedWith(compareBy<Map.Entry<Pair<Long, String>, List<W>>>({ it.key.first }, { it.key.second }))
        .map { (k, ws) ->
            val (day, slug) = k
            val genres = overrides[slug]?.takeIf { it.isNotEmpty() } ?: genresOf(slug) ?: emptyList()
            listOf(
                isoDay(day), slug, titles[slug] ?: titleFallback(slug) ?: slug, genres.joinToString("|"),
                String.format(java.util.Locale.ROOT, "%.1f", ws.sumOf { it.sec } / 60.0),
                ws.map { it.ep }.toSet().size.toString(),
                ends.filter { it.first == day && it.second == slug }.map { it.third }.toSet().size.toString(),
            )
        }
    return csvOf(listOf("date", "slug", "title", "genres", "watch_min", "episodes", "finished_eps"), rows)
}

/** "ข้อมูลดิบทั้งหมด": every event after the latest clear, sorted by t, as one JSON array. */
fun exportEventsJson(eventsIn: Collection<StatsEvent>): String =
    JsonArray(EventLog.afterClear(eventsIn).map { it.json }).toString()
