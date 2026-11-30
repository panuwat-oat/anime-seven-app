package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FourHdCatalogAssetTest {
    @Test
    fun bundledCatalogParses() {
        val e = FourHdCatalog.parse(File("src/main/assets/4hd.json").readText()).single()
        val d = e.series
        assertEquals("4hd-the-mentalist", d.slug)
        assertEquals(2_000_000, d.id)
        assertTrue(d.fourHd && d.dub && !d.youtube)
        assertTrue(d.pageUrl.startsWith("https://4hd.me/tvshows/"))
        assertEquals(0 to 0, e.skip)
        assertEquals(7, e.seasons)
    }

    @Test
    fun bundledAssetMatchesCatalogFile() {
        assertEquals(File("../catalog/4hd.json").readText(), File("src/main/assets/4hd.json").readText())
    }

    @Test
    fun idRanges_doNotOverlap() {
        assertTrue(YtCatalog.isYt(1_000_000) && !FourHdCatalog.isFourHd(1_000_000))
        assertTrue(FourHdCatalog.isFourHd(2_000_000) && !YtCatalog.isYt(2_000_000))
        assertFalse(YtCatalog.isYt(3113) || FourHdCatalog.isFourHd(3113))
    }
}
