package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersTest {
    private fun fixture(name: String): String =
        javaClass.getResourceAsStream("/fixtures/$name")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun homeCards() {
        val cards = Parsers.parseSeriesCards(fixture("home.html"))
        assertTrue("cards=${cards.size}", cards.size >= 10)
        assertEquals(cards.map { it.id }.toSet().size, cards.size)
        for (c in cards) {
            assertTrue(c.title.isNotBlank())
            assertTrue("poster for ${c.id}", c.posterUrl.startsWith("https://www.anime-seven.com/upload/"))
            assertTrue(c.url == "https://www.anime-seven.com/${c.id}/")
            assertFalse("title not cleaned: ${c.title}", c.title.contains("ตอนที่"))
        }
        val dub = cards.firstOrNull { it.dub }
        assertTrue(dub != null)
        assertTrue(cards.any { it.sub })
        assertTrue(cards.any { it.episodeRangeText.startsWith("ตอนที่") })
    }

    @Test
    fun seriesDetail() {
        val s = Parsers.parseSeriesDetail(fixture("series-3113.html"))
        assertEquals(3113, s.id)
        assertEquals(244, s.episodes.size)
        assertEquals("swallowed-star", s.slug)
        val first = s.episodes.first()
        val last = s.episodes.last()
        assertEquals(1, first.ep)
        assertEquals(211593L, first.playId)
        assertEquals(244, last.ep)
        assertEquals(231714L, last.playId)
        assertEquals("https://www.anime-seven.com/upload/f9a3430db9deb095e27908099c00ed3d.jpg", s.posterUrl)
        assertTrue(s.description.startsWith("ภัยพิบัติ"))
        assertTrue(s.dub)
        assertFalse(s.finished)
        assertEquals("Swallowed Star มหาศึกล้างพิภพ", s.title)
        assertEquals((1..244).toList(), s.episodes.map { it.ep })
    }

    @Test
    fun playerUrls() {
        val urls = Parsers.parsePlayerUrls(fixture("playervy-231451.html"))
        assertEquals("https://nya.animenani.com/embed/mov_AdRMifbEsAjUbj", urls.first())
        assertTrue(urls.size >= 2)
    }

    @Test
    fun embedManifest() {
        val v = Parsers.parseEmbed(fixture("embed.html"))
        assertEquals("https://cat.animenani.com/o/aBO36k-NWAl44y/a", v.manifestUrl)
        assertEquals("https://cat.animenani.com/o/aBO36k-NWAl44y/p", v.posterUrl)
        assertEquals("ready", v.status)
    }

    @Test
    fun percentDecodeKeepsPlus() {
        assertEquals("a+b c", Parsers.percentDecode("a+b%20c"))
        assertEquals("ก", Parsers.percentDecode("%E0%B8%81"))
    }

    @Test
    fun cloudflareDetection() {
        assertTrue(Parsers.isCloudflareChallenge(403, fixture("cloudflare-challenge.html")))
        assertFalse(Parsers.isCloudflareChallenge(200, fixture("home.html")))
    }
}
