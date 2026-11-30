package local.animeseven.download

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import local.animeseven.data.Episode
import local.animeseven.sync.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefetchPlannerTest {
    private val now = 1_000_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun rec(ep: Int, done: Boolean, updated: Long, watched: List<Int> = emptyList(), deleted: Boolean = false): Record {
        val m = LinkedHashMap<String, JsonElement>()
        if (deleted) m["deleted"] = JsonPrimitive(true)
        m["updated"] = JsonPrimitive(updated)
        m["ep"] = JsonPrimitive(ep)
        m["done"] = JsonPrimitive(done)
        m["seriesUrl"] = JsonPrimitive("https://www.anime-seven.com/1/")
        m["watched"] = JsonArray(watched.map { JsonPrimitive(it) })
        return Record(JsonObject(m))
    }

    private fun eps(n: Int) = (1..n).map { Episode(it, 1000L + it, "u$it") }

    @Test fun youtube_isNeverACandidate_but4hdIs() {
        fun withUrl(url: String): Record {
            val m = LinkedHashMap<String, JsonElement>()
            m["updated"] = JsonPrimitive(now - day)
            m["ep"] = JsonPrimitive(1)
            m["seriesUrl"] = JsonPrimitive(url)
            return Record(JsonObject(m))
        }
        val h = mapOf(
            "a" to withUrl("https://www.anime-seven.com/1/"),
            "h" to withUrl("https://4hd.me/tvshows/the-mentalist/"),
            "y" to withUrl("https://www.youtube.com/watch?v=abc"),
        )
        assertEquals(setOf("a", "h"), PrefetchPlanner.candidates(h, now).map { it.first }.toSet())
    }

    @Test fun fairy_isACandidate() {
        val m = LinkedHashMap<String, JsonElement>()
        m["updated"] = JsonPrimitive(now - day)
        m["ep"] = JsonPrimitive(1)
        m["seriesUrl"] = JsonPrimitive("https://fairyanime.net/watch/abc.html")
        assertEquals(listOf("f"), PrefetchPlanner.candidates(mapOf("f" to Record(JsonObject(m))), now).map { it.first })
    }

    @Test fun notDone_includesCurrentAndNextThree() {
        val h = mapOf("a" to rec(5, false, now - day))
        val p = PrefetchPlanner.plan(h, mapOf("a" to eps(20)), now)
        assertEquals(listOf(5, 6, 7, 8), p.map { it.ep })
        assertEquals(1005L, p[0].playId)
        assertEquals("u5", p[0].url)
    }

    @Test fun done_onlyNextThree() {
        val h = mapOf("a" to rec(5, true, now - day, listOf(5)))
        val p = PrefetchPlanner.plan(h, mapOf("a" to eps(20)), now)
        assertEquals(listOf(6, 7, 8), p.map { it.ep })
    }

    @Test fun skipsWatched() {
        val h = mapOf("a" to rec(5, true, now, listOf(5, 7)))
        val p = PrefetchPlanner.plan(h, mapOf("a" to eps(20)), now)
        assertEquals(listOf(6, 8), p.map { it.ep })
    }

    @Test fun stopsAtLastEpisode() {
        val h = mapOf("a" to rec(19, true, now))
        assertEquals(listOf(20), PrefetchPlanner.plan(h, mapOf("a" to eps(20)), now).map { it.ep })
    }

    @Test fun ignoresOldDeletedAndUnknown() {
        val h = mapOf(
            "old" to rec(1, false, now - 15 * day),
            "del" to rec(1, false, now, deleted = true),
            "noeps" to rec(1, false, now),
        )
        val p = PrefetchPlanner.plan(h, mapOf("old" to eps(5), "del" to eps(5)), now)
        assertTrue(p.isEmpty())
    }

    @Test fun mostRecentFirstAndCapped() {
        val h = mapOf(
            "old" to rec(1, true, now - 3 * day),
            "new" to rec(1, true, now - 1 * day),
        )
        val e = mapOf("old" to eps(10), "new" to eps(10))
        val p = PrefetchPlanner.plan(h, e, now)
        assertEquals(6, p.size)
        assertEquals(listOf("new", "new", "new", "old", "old", "old"), p.map { it.slug })
        val h2 = h + ("third" to rec(1, false, now - 2 * day))
        val p2 = PrefetchPlanner.plan(h2, e + ("third" to eps(10)), now)
        assertEquals(PrefetchPlanner.MAX_TOTAL, p2.size)
        assertEquals(listOf("new", "new", "new", "third", "third", "third", "third", "old"), p2.map { it.slug })
    }

    @Test fun evictable_keepsTwoMostRecentWatched() {
        val h = mapOf("a" to rec(8, true, now, listOf(3, 4, 5, 6, 7, 8)))
        val held = listOf("a" to 3, "a" to 6, "a" to 7, "a" to 8, "a" to 9, "b" to 1)
        assertEquals(listOf("a" to 3, "a" to 6), PrefetchPlanner.evictable(h, held))
    }

    @Test fun key_roundTrip() {
        assertEquals("swallowed-star" to 12, PrefetchPlanner.parseKey(PrefetchPlanner.key("swallowed-star", 12)))
    }

    @Test fun hls_segmentsAndVariants() {
        val media = "#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:6.0,\nseg1.ts\n#EXTINF:6.0,\nhttps://cdn.x/seg2.ts\n#EXT-X-ENDLIST\n"
        assertEquals(
            listOf("https://h/p/init.mp4", "https://h/p/seg1.ts", "https://cdn.x/seg2.ts"),
            HlsPlaylists.segmentUrls(media, "https://h/p/index.m3u8"),
        )
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nlow.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2400000\nhigh/index.m3u8\n"
        assertTrue(HlsPlaylists.isMaster(master))
        assertEquals("https://h/p/high/index.m3u8", HlsPlaylists.bestVariant(master, "https://h/p/m.m3u8"))
    }
}
