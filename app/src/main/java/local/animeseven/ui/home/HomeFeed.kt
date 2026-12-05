package local.animeseven.ui.home

import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.HdrCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.download.EpState
import local.animeseven.download.EpStatus
import local.animeseven.download.PrefetchPlanner
import local.animeseven.sync.Record
import local.animeseven.sync.resumeTarget
import local.animeseven.ui.fmtTime
import local.animeseven.ui.seriesIdOf
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** Pure logic of the home feed (no Android, no Compose) so it can be unit tested on the JVM. */

/** Filter chips, in display order. */
enum class HomeFilter(val label: String) {
    Continue("ดูต่อ"),
    All("ทั้งหมด"),
    ThaiDub("พากย์ไทย"),
    Western("ซีรีส์ฝรั่ง"),
    Downloaded("โหลดไว้");

    companion object {
        fun of(name: String?): HomeFilter = entries.firstOrNull { it.name == name } ?: Continue
    }
}

enum class FeedSource { AnimeSeven, YouTube, Fairy, FourHd, Hdr }

fun feedSourceOf(seriesId: Int?): FeedSource = when {
    seriesId == null -> FeedSource.AnimeSeven
    YtCatalog.isYt(seriesId) -> FeedSource.YouTube
    FairyCatalog.isFairy(seriesId) -> FeedSource.Fairy
    FourHdCatalog.isFourHd(seriesId) -> FeedSource.FourHd
    HdrCatalog.isHdr(seriesId) -> FeedSource.Hdr
    else -> FeedSource.AnimeSeven
}

/** Name shown in the card's second line ([channel] = the YouTube channel when known). */
fun sourceName(src: FeedSource, channel: String? = null): String = when (src) {
    FeedSource.AnimeSeven -> "anime-seven"
    FeedSource.YouTube -> if (channel.isNullOrBlank()) "YouTube" else "YouTube · $channel"
    FeedSource.Fairy -> "FairyAnime"
    FeedSource.FourHd -> "4hd.me"
    FeedSource.Hdr -> "123-HD"
}

enum class FeedKind {
    /** A series in the watch history: tap on the picture resumes it. */
    History,
    /** A catalog series (YouTube / FairyAnime / 4hd) never watched: opens the series page. */
    Catalog,
    /** A "latest on the web" series never watched: opens the series page. */
    Web,
}

data class FeedRef(
    val key: String, val kind: FeedKind, val seriesId: Int?, val slug: String?, val source: FeedSource,
    /** A history card marked "ดูจบทั้งเรื่อง": listed last, under its own section header. */
    val finished: Boolean = false,
)

data class HistoryRef(val slug: String, val seriesId: Int?, val finished: Boolean = false, val newCount: Int = 0)
data class CatalogRef(val seriesId: Int, val slug: String)

/** Finished downloads counted per series slug (history / catalog rows) and per series id (web rows). */
class DownloadIndex(private val bySlug: Map<String, Int>, private val bySeries: Map<Int, Int>) {
    fun countFor(slug: String?, seriesId: Int?): Int =
        maxOf(slug?.let { bySlug[it] } ?: 0, seriesId?.let { bySeries[it] } ?: 0)

    companion object {
        val Empty = DownloadIndex(emptyMap(), emptyMap())
    }
}

fun downloadIndex(statuses: Map<String, EpStatus>): DownloadIndex {
    val bySlug = HashMap<String, Int>()
    val bySeries = HashMap<Int, Int>()
    for ((k, v) in statuses) {
        if (v.state != EpState.Done) continue
        PrefetchPlanner.parseKey(k)?.first?.let { bySlug.merge(it, 1, Int::plus) }
        if (v.seriesId > 0) bySeries.merge(v.seriesId, 1, Int::plus)
    }
    return DownloadIndex(bySlug, bySeries)
}

/**
 * The cards of the feed, in order. [history] is already newest first; [catalog] = every catalog series
 * (YouTube, then FairyAnime, then 4hd); [web] = ids of the "latest on the web" series.
 * A series that is in the history is shown once, as its history card.
 *
 * - All: history, then the web's latest. Continue: history only.
 * - ThaiDub: YouTube + FairyAnime series (history ones first). Western: 4hd + 123-HD series.
 * - Downloaded: any series (history, catalog or web) with at least one finished download.
 * - History cards with new episodes ([HistoryRef.newCount] > 0) come first, keeping their relative order;
 *   cards marked finished come last of everything (after the web's latest), whatever the filter.
 */
fun buildFeed(
    filter: HomeFilter,
    history: List<HistoryRef>,
    catalog: List<CatalogRef>,
    web: List<Int>,
    downloads: DownloadIndex,
): List<FeedRef> {
    val inHistory = history.mapNotNull { it.seriesId }.toSet()
    fun ref(it: HistoryRef) = FeedRef("h:${it.slug}", FeedKind.History, it.seriesId, it.slug, feedSourceOf(it.seriesId), it.finished)
    val active = history.filter { !it.finished }
    val hist = (active.filter { it.newCount > 0 } + active.filter { it.newCount <= 0 }).map(::ref)
    val fin = history.filter { it.finished }.map(::ref)
    val cat = catalog.filter { it.seriesId !in inHistory }
        .map { FeedRef("c:${it.seriesId}", FeedKind.Catalog, it.seriesId, it.slug, feedSourceOf(it.seriesId)) }
    val webRefs = web.distinct().filter { it !in inHistory }
        .map { FeedRef("w:$it", FeedKind.Web, it, null, FeedSource.AnimeSeven) }
    return when (filter) {
        HomeFilter.All -> hist + webRefs + fin
        HomeFilter.Continue -> hist + fin
        HomeFilter.ThaiDub -> (hist + cat + fin).filter { it.source == FeedSource.YouTube || it.source == FeedSource.Fairy }
        HomeFilter.Western -> (hist + cat + fin).filter { it.source == FeedSource.FourHd || it.source == FeedSource.Hdr }
        HomeFilter.Downloaded -> (hist + cat + webRefs + fin).filter { downloads.countFor(it.slug, it.seriesId) > 0 }
    }
}

/** What a history card shows: the episode to play, bar fill, "12:05 / 20:45" label and the status words. */
data class CardState(val ep: Int, val progress: Float, val timeLabel: String?, val status: String)

/**
 * [newCount] > 0 (new episodes beyond a finished last episode) points the card at the episode after it.
 * A series marked finished says so in the status words, whatever else is known.
 */
fun cardStateOf(r: Record, newCount: Int = 0): CardState {
    val s = progressStateOf(r, newCount)
    return if (r.finished) s.copy(status = "ดูจบทั้งเรื่อง") else s
}

private fun progressStateOf(r: Record, newCount: Int): CardState {
    val rt = resumeTarget(r)
    return when {
        r.done && r.nextUrl != null -> CardState(rt.ep, 0f, null, "ตอนถัดไปของคุณ")
        r.done && newCount > 0 -> CardState(r.ep + 1, 0f, null, "ตอนถัดไปของคุณ")
        r.done -> CardState(r.ep, 1f, null, "ดูจบแล้ว")
        r.dur > 0 -> {
            val left = ceil((r.dur - r.pos).coerceAtLeast(0.0) / 60).toInt().coerceAtLeast(1)
            CardState(r.ep, (r.pos / r.dur).toFloat().coerceIn(0f, 1f), "${fmtTime(r.pos)} / ${fmtTime(r.dur)}", "ดูค้างไว้ เหลือ $left นาที")
        }
        else -> CardState(r.ep, 0f, null, "ดูค้างไว้")
    }
}

/** "วันนี้" / "เมื่อวาน" / "3 วันก่อน" … by calendar day in [zone]. */
fun relativeDay(updatedMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val days = ChronoUnit.DAYS.between(
        Instant.ofEpochMilli(updatedMs).atZone(zone).toLocalDate(),
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate(),
    ).coerceAtLeast(0)
    return when {
        days == 0L -> "วันนี้"
        days == 1L -> "เมื่อวาน"
        days < 30 -> "$days วันก่อน"
        days < 365 -> "${days / 30} เดือนก่อน"
        else -> "${days / 365} ปีก่อน"
    }
}

/** Second line of a card: parts that are blank are left out. */
fun joinParts(vararg parts: String?): String = parts.filter { !it.isNullOrBlank() }.joinToString(" · ")

/** Actions in a history card's ⋮ / long-press sheet, top to bottom. */
enum class CardAction { OpenSeries, DownloadNow, Skip, Finish, Delete }

/**
 * "โหลดตอนนี้เก็บไว้" is offered only for a source that can download (not YouTube), when the series and the
 * episode are known ([canResolveEpisode]) and the episode has no download yet ([download] null or failed).
 */
fun cardActions(source: FeedSource, canResolveEpisode: Boolean, download: EpState?): List<CardAction> = buildList {
    add(CardAction.OpenSeries)
    if (source != FeedSource.YouTube && canResolveEpisode && (download == null || download == EpState.Failed)) add(CardAction.DownloadNow)
    add(CardAction.Skip)
    add(CardAction.Finish)
    add(CardAction.Delete)
}

/** "ตอนที่ 1-9" -> "ตอน 9", "24 ตอน" -> "ตอน 24": the last number in the range text, null when there is none. */
fun latestEpBadge(rangeText: String): String? =
    Regex("""\d+""").findAll(rangeText).lastOrNull()?.value?.let { "ตอน $it" }

/** Series a history record belongs to (anime-seven page url, else a catalog slug). */
fun historySeriesId(slug: String, seriesUrl: String?): Int? =
    seriesIdOf(seriesUrl) ?: YtCatalog.idForSlug(slug) ?: FourHdCatalog.idForSlug(slug) ?: HdrCatalog.idForSlug(slug) ?: FairyCatalog.idForSlug(slug)

/** Line under the series page title: "<source> · dub/sub · status · N ตอน · ดูแล้ว M" (watched left out when 0). */
fun seriesSubline(source: String, lang: String, extra: String, total: Int, watched: Int): String =
    joinParts(source, lang, extra, if (total > 0) "$total ตอน" else null, if (watched > 0) "ดูแล้ว $watched" else null)
