package local.animeseven.stats

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parity check with the desktop app: the same fixture must give exactly docs/stats/expected-stats.json. */
class ComputeStatsTest {
    private val now = 1796446800000L
    private val tz = 420

    private fun res(name: String) = javaClass.getResourceAsStream("/stats/$name")!!.readBytes().toString(Charsets.UTF_8)
    private val events = EventLog.parseJsonl(res("fixture-events.jsonl"))
    private val expected = Json.parseToJsonElement(res("expected-stats.json")) as JsonObject

    private fun stats(r: StatsRange) = computeStats(events, r, now, tz, genresOf = { null })

    @Test fun fixtureHasFifteenEvents() = assertEquals(15, events.size)

    @Test fun sevenDays() {
        val e = expected["7d"] as JsonObject
        val s = stats(StatsRange.D7)
        assertEquals(e["rangeStartDay"]!!.jsonPrimitive.content, s.rangeStartDay)
        assertEquals(e["totalSec"]!!.jsonPrimitive.long, s.totalSec)
        assertEquals(e["prevTotalSec"]!!.jsonPrimitive.long, s.prevTotalSec)
        assertEquals(e["activeDays"]!!.jsonPrimitive.int, s.activeDays)
        assertEquals(e["daysInRange"]!!.jsonPrimitive.int, s.daysInRange)
        assertEquals(e["avgPerDaySec"]!!.jsonPrimitive.long, s.avgPerDaySec)
        assertEquals(e["episodes"]!!.jsonPrimitive.int, s.episodes)
        assertEquals(e["finishedEps"]!!.jsonPrimitive.int, s.finishedEps)
        assertEquals(e["series"]!!.jsonPrimitive.int, s.series)
        assertEquals(e["newSeries"]!!.jsonPrimitive.int, s.newSeries)

        val bars = e["bars"] as JsonArray
        assertEquals(bars.size, s.bars.size)
        bars.forEachIndexed { i, b ->
            b as JsonObject
            assertEquals(b["label"]!!.jsonPrimitive.content, s.bars[i].label)
            assertEquals(b["sec"]!!.jsonPrimitive.long, s.bars[i].sec)
            (b["bySeries"] as? JsonObject)?.let { by ->
                assertEquals(by.mapValues { it.value.jsonPrimitive.long }, s.bars[i].bySeries)
            }
        }

        val tod = e["timeOfDay"] as JsonObject
        assertEquals(tod["morning"]!!.jsonPrimitive.long, s.timeOfDay.morning)
        assertEquals(tod["afternoon"]!!.jsonPrimitive.long, s.timeOfDay.afternoon)
        assertEquals(tod["evening"]!!.jsonPrimitive.long, s.timeOfDay.evening)
        assertEquals(tod["night"]!!.jsonPrimitive.long, s.timeOfDay.night)

        assertEquals(
            (e["genres"] as JsonArray).map { (it as JsonObject)["genre"]!!.jsonPrimitive.content to it["sec"]!!.jsonPrimitive.long },
            s.genres.map { it.genre to it.sec },
        )
        assertEquals((e["unknownGenreSeries"] as JsonArray).map { it.jsonPrimitive.content }, s.unknownGenreSeries)

        assertEquals(
            (e["topSeries"] as JsonArray).map { o -> o as JsonObject; listOf(o["slug"]!!.jsonPrimitive.content, o["title"]!!.jsonPrimitive.content, o["sec"]!!.jsonPrimitive.long, o["eps"]!!.jsonPrimitive.int) },
            s.topSeries.map { listOf(it.slug, it.title, it.sec, it.eps) },
        )

        val so = e["skipOp"] as JsonObject
        assertEquals(so["skipped"]!!.jsonPrimitive.int, s.skipOp.skipped)
        assertEquals(so["of"]!!.jsonPrimitive.int, s.skipOp.of)

        val sp = e["speed"] as JsonObject
        assertEquals(sp["rate"]!!.jsonPrimitive.content.toDouble(), s.speed!!.rate, 0.0)
        assertEquals(sp["sharePct"]!!.jsonPrimitive.int, s.speed!!.sharePct)
        assertEquals(sp["otherRate"]!!.jsonPrimitive.content.toDouble(), s.speed!!.otherRate!!, 0.0)

        assertTrue(s.abandoned.isEmpty())

        val se = e["searches"] as JsonObject
        assertEquals(se["total"]!!.jsonPrimitive.int, s.searches.total)
        assertEquals(
            (se["top"] as JsonArray).map { (it as JsonObject)["q"]!!.jsonPrimitive.content to it["count"]!!.jsonPrimitive.int },
            s.searches.top.map { it.q to it.count },
        )
    }

    @Test fun thirtyDays() {
        val e = expected["30d"] as JsonObject
        val s = stats(StatsRange.D30)
        assertEquals(e["rangeStartDay"]!!.jsonPrimitive.content, s.rangeStartDay)
        assertEquals(e["totalSec"]!!.jsonPrimitive.long, s.totalSec)
        assertEquals(e["episodes"]!!.jsonPrimitive.int, s.episodes)
        assertEquals(e["finishedEps"]!!.jsonPrimitive.int, s.finishedEps)
        assertEquals(e["series"]!!.jsonPrimitive.int, s.series)
        assertEquals(e["newSeries"]!!.jsonPrimitive.int, s.newSeries)
        assertEquals(e["barsCount"]!!.jsonPrimitive.int, s.bars.size)
        assertEquals("6 พ.ย.", s.bars.first().label)
        assertEquals(
            (e["abandoned"] as JsonArray).map { o -> o as JsonObject; Triple(o["slug"]!!.jsonPrimitive.content, o["title"]!!.jsonPrimitive.content, o["sec"]!!.jsonPrimitive.long) },
            s.abandoned.map { Triple(it.slug, it.title, it.sec) },
        )
    }

    @Test fun allRangeUsesFirstEventAndMonthlyBars() {
        val s = stats(StatsRange.ALL)
        assertNull(s.prevTotalSec)
        assertEquals(1500, s.totalSec)
        assertEquals(16, s.daysInRange) // 2026-11-20 .. 2026-12-05
        assertEquals("ธ.ค.", s.bars.last().label)
        assertEquals("พ.ย.", s.bars[s.bars.size - 2].label)
    }

    @Test fun manualGenresOverrideAndFeedTheGenreList() {
        val s = computeStats(events, StatsRange.D7, now, tz, genresOf = { if (it == "swallowed-star") listOf("แอ็กชัน") else null })
        assertTrue(s.unknownGenreSeries.isEmpty())
        assertEquals("แอ็กชัน", s.genres.first().genre)
        assertEquals(1200, s.genres.first().sec)
    }

    @Test fun clearDropsEverythingOlder() {
        val clear = EventLog.parseLine("""{"id":"a-1-1796440000000-99","t":1796440000000,"dev":"a-1","type":"clear"}""")!!
        val s = computeStats(events + clear, StatsRange.D7, now, tz, genresOf = { null })
        assertEquals(0, s.totalSec)
        assertEquals(0, s.contentEvents)
    }

    @Test fun csvHasOneRowPerDayAndSeries() {
        val csv = buildStatsCsv(events, StatsRange.D7, now, tz, genresOf = { null })
        assertTrue(csv.startsWith("﻿date,slug,title,genres,watch_min,episodes,finished_eps\r\n"))
        val rows = csv.removePrefix("﻿").trim().split("\r\n")
        assertEquals(3, rows.size)
        assertEquals("2026-12-04,swallowed-star,Swallowed Star มหาศึกล้างพิภพ,,20.0,1,1", rows[1])
        assertEquals("2026-12-05,frieren,Frieren คำอธิษฐานในวันที่จากลา,แฟนตาซี|ผจญภัย,2.0,1,0", rows[2])
    }
}
