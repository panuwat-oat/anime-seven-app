package local.animeseven.ui.home

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.YtCatalog
import local.animeseven.download.EpState
import local.animeseven.download.EpStatus
import local.animeseven.sync.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class HomeFeedTest {
    private val yt = YtCatalog.BASE
    private val fa = FairyCatalog.BASE + 3
    private val fh = FourHdCatalog.BASE + 1

    private val history = listOf(
        HistoryRef("swallowed-star", 3113),
        HistoryRef("yt-dr-stone", yt),
        HistoryRef("4hd-mentalist", fh),
    )
    private val catalog = listOf(
        CatalogRef(yt, "yt-dr-stone"), CatalogRef(yt + 1, "yt-other"),
        CatalogRef(fa, "fa-x"),
        CatalogRef(fh, "4hd-mentalist"), CatalogRef(fh + 1, "4hd-other"),
    )
    private val web = listOf(3113, 500, 501, 500)

    private fun keys(f: HomeFilter, d: DownloadIndex = DownloadIndex.Empty) =
        buildFeed(f, history, catalog, web, d).map { it.key }

    @Test fun all_isHistoryThenWeb_withoutDuplicatesOrCatalog() {
        assertEquals(listOf("h:swallowed-star", "h:yt-dr-stone", "h:4hd-mentalist", "w:500", "w:501"), keys(HomeFilter.All))
    }

    @Test fun continueWatching_isHistoryOnly() {
        assertEquals(listOf("h:swallowed-star", "h:yt-dr-stone", "h:4hd-mentalist"), keys(HomeFilter.Continue))
    }

    @Test fun thaiDub_isYoutubeAndFairy_historyFirst_noRepeat() {
        assertEquals(listOf("h:yt-dr-stone", "c:${yt + 1}", "c:$fa"), keys(HomeFilter.ThaiDub))
    }

    @Test fun western_isFourHd() {
        assertEquals(listOf("h:4hd-mentalist", "c:${fh + 1}"), keys(HomeFilter.Western))
    }

    @Test fun downloaded_anySourceWithAFinishedEpisode() {
        val st = mapOf(
            "swallowed-star#10" to EpStatus(EpState.Done),
            "yt-other#1" to EpStatus(EpState.Done),
            "4hd-other#2" to EpStatus(EpState.Queued),
            "web-only#1" to EpStatus(EpState.Done, seriesId = 501),
        )
        assertEquals(
            listOf("h:swallowed-star", "c:${yt + 1}", "w:501"),
            keys(HomeFilter.Downloaded, downloadIndex(st)),
        )
        assertEquals(emptyList<String>(), keys(HomeFilter.Downloaded))
    }

    @Test fun downloadIndex_countsDoneOnly_bySlugAndSeries() {
        val i = downloadIndex(
            mapOf(
                "a#1" to EpStatus(EpState.Done, seriesId = 7), "a#2" to EpStatus(EpState.Done, seriesId = 7),
                "a#3" to EpStatus(EpState.Failed, seriesId = 7), "b#1" to EpStatus(EpState.Paused),
            ),
        )
        assertEquals(2, i.countFor("a", null))
        assertEquals(2, i.countFor(null, 7))
        assertEquals(0, i.countFor("b", 99))
    }

    @Test fun filterNames_roundTrip_unknownFallsBackToContinue() {
        HomeFilter.entries.forEach { assertEquals(it, HomeFilter.of(it.name)) }
        assertEquals(HomeFilter.Continue, HomeFilter.of("nope"))
        assertEquals(HomeFilter.Continue, HomeFilter.of(null))
        assertEquals(listOf("ดูต่อ", "ทั้งหมด", "พากย์ไทย", "ซีรีส์ฝรั่ง", "โหลดไว้"), HomeFilter.entries.map { it.label })
    }

    @Test fun sourceOfId() {
        assertEquals(FeedSource.AnimeSeven, feedSourceOf(3113))
        assertEquals(FeedSource.AnimeSeven, feedSourceOf(null))
        assertEquals(FeedSource.YouTube, feedSourceOf(yt))
        assertEquals(FeedSource.Fairy, feedSourceOf(fa))
        assertEquals(FeedSource.FourHd, feedSourceOf(fh))
    }

    private fun rec(ep: Int, pos: Double, dur: Double, done: Boolean, next: String? = null) = Record(
        JsonObject(
            buildMap {
                put("ep", JsonPrimitive(ep)); put("pos", JsonPrimitive(pos)); put("dur", JsonPrimitive(dur))
                put("done", JsonPrimitive(done))
                if (next != null) put("nextUrl", JsonPrimitive(next))
            },
        ),
    )

    @Test fun cardState_inProgress() {
        val s = cardStateOf(rec(245, 725.0, 1245.0, false))
        assertEquals(245, s.ep)
        assertEquals("12:05 / 20:45", s.timeLabel)
        assertEquals(725f / 1245f, s.progress, 0.0001f)
        assertEquals("ดูค้างไว้ เหลือ 9 นาที", s.status)
    }

    @Test fun cardState_doneWithNext_showsNextEpisode_noBar() {
        val s = cardStateOf(rec(12, 1300.0, 1380.0, true, next = "https://x/13"))
        assertEquals(13, s.ep)
        assertEquals(0f, s.progress, 0f)
        assertEquals(null, s.timeLabel)
        assertEquals("ตอนถัดไปของคุณ", s.status)
    }

    @Test fun cardState_doneLastEpisode_andNoDuration() {
        val d = cardStateOf(rec(24, 1300.0, 1380.0, true))
        assertEquals(24, d.ep); assertEquals(1f, d.progress, 0f); assertEquals("ดูจบแล้ว", d.status)
        val n = cardStateOf(rec(3, 0.0, 0.0, false))
        assertEquals(3, n.ep); assertEquals(0f, n.progress, 0f); assertEquals("ดูค้างไว้", n.status)
        // 20 s left still says 1 minute, never 0
        assertTrue(cardStateOf(rec(1, 1360.0, 1380.0, false)).status.endsWith("เหลือ 1 นาที"))
    }

    @Test fun relativeDay_byCalendarDay() {
        val z = ZoneId.of("Asia/Bangkok")
        val now = java.time.ZonedDateTime.of(2026, 11, 30, 21, 0, 0, 0, z).toInstant().toEpochMilli()
        fun at(d: Int, h: Int) = java.time.ZonedDateTime.of(2026, 11, d, h, 0, 0, 0, z).toInstant().toEpochMilli()
        assertEquals("วันนี้", relativeDay(at(30, 0), now, z))
        assertEquals("เมื่อวาน", relativeDay(at(29, 23), now, z))
        assertEquals("3 วันก่อน", relativeDay(at(27, 12), now, z))
        assertEquals("วันนี้", relativeDay(now + 5_000, now, z))
        assertEquals("2 เดือนก่อน", relativeDay(now - 65L * 86_400_000, now, z))
    }

    @Test fun joinParts_skipsBlank() {
        assertEquals("a · c", joinParts("a", "", null, "c"))
    }

    @Test fun cardActions_downloadOnlyWhenPossible() {
        val all = listOf(CardAction.OpenSeries, CardAction.DownloadNow, CardAction.Skip, CardAction.Finish, CardAction.Delete)
        assertEquals(all, cardActions(FeedSource.AnimeSeven, true, null))
        assertEquals(all, cardActions(FeedSource.FourHd, true, EpState.Failed))
        val without = listOf(CardAction.OpenSeries, CardAction.Skip, CardAction.Finish, CardAction.Delete)
        assertEquals(without, cardActions(FeedSource.YouTube, true, null))
        assertEquals(without, cardActions(FeedSource.Fairy, false, null))
        assertEquals(without, cardActions(FeedSource.AnimeSeven, true, EpState.Done))
        assertEquals(without, cardActions(FeedSource.AnimeSeven, true, EpState.Queued))
    }

    @Test fun finished_goLast_afterWeb_withHeaderFlag() {
        val h = listOf(HistoryRef("a", 3113, finished = true), HistoryRef("b", 500), HistoryRef("c", 3114))
        val all = buildFeed(HomeFilter.All, h, catalog, listOf(3113, 700), DownloadIndex.Empty)
        assertEquals(listOf("h:b", "h:c", "w:700", "h:a"), all.map { it.key })
        assertEquals(listOf(false, false, false, true), all.map { it.finished })
        assertEquals(listOf("h:b", "h:c", "h:a"), buildFeed(HomeFilter.Continue, h, catalog, web, DownloadIndex.Empty).map { it.key })
    }

    @Test fun cardState_finishedSeries_saysSo() {
        val r = Record(JsonObject(mapOf("ep" to JsonPrimitive(160), "done" to JsonPrimitive(true), "finished" to JsonPrimitive(true))))
        assertEquals("ดูจบทั้งเรื่อง", cardStateOf(r).status)
        assertEquals(160, cardStateOf(r).ep)
    }

    @Test fun cardState_newEpisodesAfterLastDone_pointsAtNext() {
        val s = cardStateOf(rec(229, 1300.0, 1380.0, true), newCount = 3)
        assertEquals(230, s.ep); assertEquals("ตอนถัดไปของคุณ", s.status)
    }

    @Test fun latestEpBadge_isTheLastNumber() {
        assertEquals("ตอน 9", latestEpBadge("ตอนที่ 1-9"))
        assertEquals("ตอน 24", latestEpBadge("24 ตอน"))
        assertEquals("ตอน 47", latestEpBadge("ตอนที่ 1-47"))
        assertEquals(null, latestEpBadge(""))
        assertEquals(null, latestEpBadge("จบแล้ว"))
    }

    @Test fun seriesSubline_dropsEmptyParts() {
        assertEquals("anime-seven · ซับไทย · ยังไม่จบ · 250 ตอน · ดูแล้ว 244", seriesSubline("anime-seven", "ซับไทย", "ยังไม่จบ", 250, 244))
        assertEquals("FairyAnime · พากย์ไทย · 12 ตอน", seriesSubline("FairyAnime", "พากย์ไทย", "", 12, 0))
    }

    @Test fun historySeriesId_pageUrlThenCatalogSlug() {
        assertEquals(3113, historySeriesId("swallowed-star", "https://www.anime-seven.com/3113/"))
        assertEquals(null, historySeriesId("unknown", null))
    }
}
