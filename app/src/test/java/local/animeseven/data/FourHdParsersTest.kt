package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FourHdParsersTest {
    private fun fx(name: String) =
        javaClass.getResourceAsStream("/fixtures/4hd/$name")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test fun showPage_sevenSeasons_151Episodes() {
        val seasons = FourHdParsers.parseShowPage(fx("show-mentalist.html"))
        assertEquals(7, seasons.size)
        assertEquals("ซีซั่น 1", seasons[0].name)
        assertEquals("ซีซั่น 7", seasons[6].name)
        assertEquals(151, seasons.sumOf { it.episodes.size })
        assertEquals(1, seasons[0].episodes[0].first)
        assertTrue(seasons[0].episodes[0].second.startsWith("https://4hd.me/episodes/"))
    }

    @Test fun withEpisodes_numbersAcrossSeasons() {
        val base = FourHdCatalog.parse(java.io.File("src/main/assets/4hd.json").readText()).single().series
        val d = FourHdClient.withEpisodes(base, FourHdParsers.parseShowPage(fx("show-mentalist.html")))
        assertEquals((1..151).toList(), d.episodes.map { it.ep })
        assertEquals(7, d.seasons.size)
        assertEquals("ซีซั่น 1 ตอน 1", d.episodes[0].label)
        assertEquals(1, d.episodes[0].season)
        assertEquals(7, d.episodes.last().season)
        assertTrue(d.episodes.last().label.startsWith("ซีซั่น 7 ตอน "))
        assertTrue(d.episodes.all { it.playId == 0L && it.url.startsWith("https://4hd.me/") })
    }

    @Test fun playerOption_firstThaiDub() {
        val o = FourHdParsers.parsePlayerOption(fx("episode-s1e1.html"))
        assertEquals(FourHdParsers.PlayerOption("tv", "75820", "1"), o)
        assertNull(FourHdParsers.parsePlayerOption("<html></html>"))
    }

    @Test fun embedUrl_and_ids() {
        val embed = FourHdParsers.parseEmbedUrl(fx("admin-ajax.json"))
        assertEquals("https://4hd.player-247.com/tv/796511/1", embed)
        assertEquals(FourHdParsers.EmbedIds("796511", "1"), FourHdParsers.parseEmbedIds(embed!!))
        assertNull(FourHdParsers.parseEmbedUrl("not json"))
        assertNull(FourHdParsers.parseEmbedIds("https://x/movie/1"))
    }

    @Test fun sources_and_plasmaCode() {
        val src = FourHdParsers.parseSources(fx("get-sources-s3.json"))
        assertEquals("https://plasmaplayer.com/e/i9iao6svusff", src)
        assertEquals("i9iao6svusff", FourHdParsers.parsePlasmaCode(src!!))
        assertNull(FourHdParsers.parseSources("{\"sources\":\"nope\"}"))
    }

    @Test fun unpack_plasma_findsMasterM3u8() {
        val unpacked = FourHdParsers.unpack(fx("plasma-dl.html"))
        assertTrue(unpacked.contains("jwplayer"))
        val m3u8 = FourHdParsers.extractM3u8(unpacked)
        assertNotNull(m3u8)
        assertTrue(m3u8!!, m3u8.startsWith("https://") && m3u8.contains("plasmacdn.com/hls2/") && m3u8.contains("master.m3u8?t="))
        assertTrue(m3u8.contains("e=10800"))
        assertEquals(m3u8, FourHdParsers.parseMasterUrl(fx("plasma-dl.html")))
        assertTrue(unpacked.contains("2709.12"))
    }

    @Test fun unpack_smallPackedScript() {
        val js = "eval(function(p,a,c,k,e,d){}('0 1(\\'2\\')',3,3,'alert|f|x'.split('|')))"
        assertEquals("alert f('x')", FourHdParsers.unpack(js).trim())
    }

    @Test fun masterPlaylist_hasThaiDefaultAndEnglishAudio() {
        val m = fx("master.m3u8")
        assertTrue(m.contains("NAME=\"ภาษาไทย\",LANGUAGE=\"th\",AUTOSELECT=YES,DEFAULT=YES"))
        assertTrue(m.contains("LANGUAGE=\"en\""))
    }
}
