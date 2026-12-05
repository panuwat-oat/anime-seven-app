package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HdrCatalogAssetTest {
    @Test
    fun bundledCatalogParses() {
        val e = HdrCatalog.parse(File("src/main/assets/hdr.json").readText()).first()
        val d = e.series
        assertEquals("hdr-visionquest", d.slug)
        assertEquals(4_000_000, d.id)
        assertTrue(d.hdr && d.sub && d.dub && !d.fourHd && !d.youtube && !d.fairy)
        assertEquals("https://www.123-hdr.com/visionquest", d.pageUrl)
        assertEquals(0 to 0, e.skip)
    }

    @Test
    fun bundledAssetMatchesCatalogFile() {
        assertEquals(File("../catalog/hdr.json").readText(), File("src/main/assets/hdr.json").readText())
    }

    @Test
    fun idRanges_doNotOverlap() {
        assertTrue(HdrCatalog.isHdr(4_000_000) && HdrCatalog.isHdr(4_000_005))
        assertFalse(HdrCatalog.isHdr(3_999_999) || HdrCatalog.isHdr(3113))
        assertTrue(FairyCatalog.isFairy(3_999_999) && !FairyCatalog.isFairy(4_000_000))
        assertFalse(FourHdCatalog.isFourHd(4_000_000) || YtCatalog.isYt(4_000_000))
    }
}
