package local.animeseven.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventLogTest {
    private fun ev(id: String, t: Long, type: String = "watch", extra: String = "") =
        EventLog.parseLine("""{"id":"$id","t":$t,"dev":"a-x","type":"$type"$extra}""")!!

    @Test fun parseKeepsUnknownFieldsAndTypes() {
        val line = """{"id":"a-1","t":5,"dev":"a","type":"future_type","weird":{"k":[1,2]},"n":1.5}"""
        val e = EventLog.parseLine(line)!!
        assertEquals("future_type", e.type)
        assertEquals(line, EventLog.toLine(e))
    }

    @Test fun parseSkipsGarbage() {
        assertNull(EventLog.parseLine(""))
        assertNull(EventLog.parseLine("not json"))
        assertNull(EventLog.parseLine("""{"t":1,"type":"x"}"""))
        assertNull(EventLog.parseLine("""{"id":"a","t":"1","type":"x"}"""))
        assertEquals(2, EventLog.parseJsonl("""{"id":"a","t":1,"type":"x"}""" + "\nbad\n" + """{"id":"b","t":2,"type":"x"}""" + "\n").size)
    }

    @Test fun unionByIdAndSorted() {
        val a = listOf(ev("b", 20), ev("a", 10))
        val b = listOf(ev("a", 10), ev("c", 10), ev("d", 5))
        val u = EventLog.union(a, b)
        assertEquals(listOf("d", "a", "c", "b"), u.map { it.id })
    }

    @Test fun jsonlIsSortedWithTrailingNewline() {
        val text = EventLog.toJsonl(listOf(ev("b", 20), ev("a", 10)))
        assertTrue(text.endsWith("\n"))
        assertEquals(listOf("a", "b"), EventLog.parseJsonl(text).map { it.id })
        assertEquals("", EventLog.toJsonl(emptyList()))
    }

    @Test fun monthIsUtc() {
        // 2026-11-30 23:59:59.999 UTC vs one ms later
        assertEquals("2026-11", EventLog.monthOf(1796083199999L))
        assertEquals("2026-12", EventLog.monthOf(1796083200000L))
    }

    @Test fun clearDropsOlderEventsButKeepsItself() {
        val list = listOf(ev("a", 10), ev("b", 20), ev("c", 20, "clear"), ev("d", 30))
        assertEquals(20L, EventLog.latestClear(list))
        assertEquals(listOf("b", "c", "d"), EventLog.afterClear(list).map { it.id }.sorted())
        // two clears: the newest wins
        val two = list + ev("e", 25, "clear")
        assertEquals(listOf("d", "e"), EventLog.afterClear(two).map { it.id }.sorted())
    }

    @Test fun collectingFollowsTheLatestConfig() {
        assertTrue(EventLog.isCollecting(emptyList()))
        val off = ev("a", 10, "config", ""","collect":false""")
        val on = ev("b", 20, "config", ""","collect":true""")
        assertFalse(EventLog.isCollecting(listOf(off)))
        assertTrue(EventLog.isCollecting(listOf(off, on)))
        assertFalse(EventLog.isCollecting(listOf(on, off.copy(json = kotlinx.serialization.json.JsonObject(off.json + mapOf("t" to kotlinx.serialization.json.JsonPrimitive(30)))))))
        // a clear drops an older "off" config
        assertTrue(EventLog.isCollecting(listOf(off, ev("c", 15, "clear"))).also { assertNotNull(it) })
    }

    @Test fun genreOverridesLatestWins() {
        val g1 = ev("a", 10, "genre_set", ""","slug":"s","genres":["ตลก"]""")
        val g2 = ev("b", 20, "genre_set", ""","slug":"s","genres":["ดราม่า","ลึกลับ"]""")
        assertEquals(mapOf("s" to listOf("ดราม่า", "ลึกลับ")), EventLog.genreOverrides(listOf(g2, g1)))
    }
}
