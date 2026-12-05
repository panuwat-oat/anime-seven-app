package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FairyCatalogTest {
    private val json = """{"version":1,"updated":"2026-11-30","series":[
      {"key":"a","title":"A เอ","poster":"p","eps":[{"w":"w1","label":"ตอนที่ 1"},{"w":"w2","label":"ตอนที่ 5 (30)"}]},
      {"key":"b","title":"B","poster":"","eps":[{"w":"w3","label":"ตอนที่ 2"}]}]}"""

    @Test fun parse_idsSlugsAndEpisodes() {
        val s = FairyCatalog.parse(json)
        assertEquals(listOf(FairyCatalog.BASE, FairyCatalog.BASE + 1), s.map { it.id })
        val a = s[0]
        assertEquals("fa-a", a.slug)
        assertEquals("พากย์ไทยจาก FairyAnime", a.description)
        assertTrue(a.dub && !a.sub && !a.finished && a.fairy && !a.youtube && !a.fourHd)
        assertEquals(listOf(1, 2), a.episodes.map { it.ep })
        assertEquals(listOf("ตอนที่ 1", "ตอนที่ 5 (30)"), a.episodes.map { it.label })
        assertEquals("https://fairyanime.net/watch/w2.html", a.episodes[1].url)
        assertEquals(0L, a.episodes[0].playId)
        assertEquals("", s[1].posterUrl)
    }

    @Test fun bundledAsset_parsesAndMatchesCatalogFile() {
        val text = File("src/main/assets/fairy.json").readText()
        assertEquals(File("../catalog/fairy.json").readText(), text)
        val s = FairyCatalog.parse(text)
        assertTrue(s.isNotEmpty() && s.all { it.episodes.isNotEmpty() })
        assertTrue(s.all { it.slug.startsWith("fa-") && it.title.isNotBlank() })
        assertEquals(s.size, s.map { it.slug }.toSet().size)
    }

    @Test fun idRanges_doNotOverlap() {
        assertTrue(YtCatalog.isYt(1_000_000) && YtCatalog.isYt(1_999_999))
        assertFalse(YtCatalog.isYt(2_000_000) || YtCatalog.isYt(FairyCatalog.BASE))
        assertTrue(FourHdCatalog.isFourHd(2_000_000) && FourHdCatalog.isFourHd(2_999_999))
        assertFalse(FourHdCatalog.isFourHd(FairyCatalog.BASE) || FourHdCatalog.isFourHd(1_000_000))
        assertTrue(FairyCatalog.isFairy(FairyCatalog.BASE))
        assertFalse(FairyCatalog.isFairy(2_999_999) || FairyCatalog.isFairy(3113) || FairyCatalog.isFairy(HdrCatalog.BASE))
    }
}
