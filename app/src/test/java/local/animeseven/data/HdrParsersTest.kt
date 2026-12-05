package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HdrParsersTest {
    private fun fx(name: String) =
        javaClass.getResourceAsStream("/fixtures/hdr/$name")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }

    private val series = "https://www.123-hdr.com/visionquest"
    private val master1 = "https://main.24playerhd.com/newplaylist/46291ed40b25057fafd11ac5/46291ed40b25057fafd11ac5.m3u8"

    @Test fun episodes_eightFromSequelTable() {
        val eps = HdrParsers.parseEpisodes(fx("series-visionquest.html"), series)
        assertEquals((1..8).toList(), eps.map { it.ep })
        assertEquals("ตอน 1", eps[0].label)
        assertEquals("ตอน 8", eps[7].label)
        assertEquals(series, eps[0].url)
        assertEquals("https://www.123-hdr.com/visionquest-ep-2", eps[1].url)
        assertTrue(eps.all { it.playId == 0L && it.season == 0 })
    }

    @Test fun episodes_noTableIsAMovie() {
        val eps = HdrParsers.parseEpisodes("<html><body><h1>Movie</h1></body></html>", "https://www.123-hdr.com/some-movie")
        assertEquals(1, eps.size)
        assertEquals("เต็มเรื่อง", eps[0].label)
        assertEquals("https://www.123-hdr.com/some-movie", eps[0].url)
        assertEquals(1, eps[0].ep)
    }

    @Test fun episodePage_nonceTwoServersDeduped() {
        val p = HdrParsers.parseEpisodePage(fx("episode-visionquest-ep-2.html"))!!
        assertEquals("c50e18c0b8", p.nonce)
        assertEquals("199417", p.postId)
        assertEquals(
            listOf(HdrParsers.Server(1, "0", "พากย์ไทย"), HdrParsers.Server(2, "0", "ซับไทย")),
            p.servers,
        )
        assertNull(HdrParsers.parseEpisodePage("<html></html>"))
    }

    @Test fun orderServers_dubFirst() {
        val s = listOf(HdrParsers.Server(1, "0", "ซับไทย"), HdrParsers.Server(2, "0", "พากย์ไทย"), HdrParsers.Server(3, "0", "ซับไทย"))
        assertEquals(listOf(2, 1, 3), HdrParsers.orderServers(s).map { it.number })
        assertEquals(listOf(1), HdrParsers.orderServers(s.take(1)).map { it.number })
    }

    @Test fun orderServers_preferredThenDubThenRest() {
        val s = listOf(HdrParsers.Server(1, "0", "ซับไทย"), HdrParsers.Server(2, "0", "พากย์ไทย"), HdrParsers.Server(3, "0", "ซับไทย"))
        assertEquals(listOf(1, 3, 2), HdrParsers.orderServers(s, "ซับไทย").map { it.number })
        assertEquals(listOf(2, 1, 3), HdrParsers.orderServers(s, "พากย์ไทย").map { it.number })
        // a label the episode lacks: silently the default order
        assertEquals(listOf(2, 1, 3), HdrParsers.orderServers(s, "อื่นๆ").map { it.number })
        assertEquals(listOf(2, 1, 3), HdrParsers.orderServers(s, null).map { it.number })
        assertEquals(listOf("ซับไทย", "พากย์ไทย"), HdrParsers.serverLabels(s))
    }

    @Test fun serverChoice_perSeries() {
        val m = HashMap<String, String>()
        val c = local.animeseven.data.HdrServerChoice({ m[it] }, { k, v -> m[k] = v })
        assertNull(c.get("hdr-a"))
        c.set("hdr-a", "ซับไทย")
        c.set("hdr-b", "พากย์ไทย")
        c.set("hdr-c", "")
        assertEquals("ซับไทย", c.get("hdr-a"))
        assertEquals("พากย์ไทย", c.get("hdr-b"))
        assertNull(c.get("hdr-c"))
    }

    @Test fun playerRef_fromGetFragment() {
        val r1 = HdrParsers.parsePlayerRef(fx("get-ep2-server1.html"))
        assertEquals(HdrParsers.PlayerRef("46291ed40b25057fafd11ac5", false), r1)
        assertEquals(master1, HdrParsers.masterUrl(r1!!))
        val r2 = HdrParsers.parsePlayerRef(fx("get-ep2-server2.html"))
        assertNotNull(r2)
        assertTrue(HdrParsers.masterUrl(HdrParsers.PlayerRef("abc", true)).endsWith("/newplaylist_g/abc/abc.m3u8"))
        assertNull(HdrParsers.parsePlayerRef("<p>nothing</p>"))
    }

    @Test fun master_malformedGivesTwoCleanVariants() {
        val vs = HdrParsers.parseMasterVariants(fx("master-server1.m3u8"), master1)
        assertEquals(2, vs.size)
        assertEquals(listOf(360, 1080), vs.map { it.height })
        assertEquals(listOf(480, 1920), vs.map { it.width })
        assertEquals(listOf(500_000, 3_000_000), vs.map { it.bandwidth })
        assertEquals("https://main.24playerhd.com/m3u8/46291ed40b25057fafd11ac5/46291ed40b25057fafd11ac5168.m3u8", vs[0].url)
        assertEquals("https://main.24playerhd.com/m3u8/46291ed40b25057fafd11ac5/46291ed40b25057fafd11ac5438.m3u8", vs[1].url)
    }

    @Test fun master_server2AlsoTwo() {
        val url = "https://main.24playerhd.com/newplaylist/x/x.m3u8"
        assertEquals(listOf(360, 1080), HdrParsers.parseMasterVariants(fx("master-server2.m3u8"), url).map { it.height })
    }

    @Test fun sanitizedMaster_isWellFormed() {
        val clean = HdrParsers.sanitizeMaster(fx("master-server1.m3u8"), master1)!!
        val lines = clean.trimEnd().split('\n')
        assertEquals(5, lines.size)
        assertEquals("#EXTM3U", lines[0])
        assertTrue(lines[1].startsWith("#EXT-X-STREAM-INF:BANDWIDTH=500000,RESOLUTION=480x360"))
        assertTrue(lines[3].startsWith("#EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1920x1080"))
        assertTrue(lines[2].startsWith("https://") && lines[2].endsWith("168.m3u8"))
        assertTrue(lines[4].startsWith("https://") && lines[4].endsWith("438.m3u8"))
        assertTrue(clean.none { it == '\r' } && !clean.contains("m3u8#"))
        assertNull(HdrParsers.sanitizeMaster("#EXTM3U\n", master1))
    }

    @Test fun masterPath() {
        assertTrue(HdrParsers.isMasterPath("/newplaylist/abc/abc.m3u8"))
        assertTrue(HdrParsers.isMasterPath("/newplaylist_g/abc/abc.m3u8"))
        assertTrue(!HdrParsers.isMasterPath("/m3u8/abc/abc438.m3u8"))
    }
}
