package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class YtCatalogAssetTest {
    @Test
    fun bundledCatalogParses() {
        val p = YtCatalog.parse(File("src/main/assets/youtube.json").readText())
        val d = p.single().first
        assertEquals("yt-dr-stone", d.slug)
        assertEquals(96, d.episodes.size)
        assertEquals("ภาค 2 ตอน 1", d.episodes[24].label)
    }
}
