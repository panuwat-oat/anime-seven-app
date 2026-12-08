package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class YtCatalogAssetTest {
    @Test
    fun bundledCatalogParses() {
        val p = YtCatalog.parse(File("src/main/assets/youtube.json").readText())
        val d = p[0].first // history and ids depend on this order: append new series
        assertEquals("yt-dr-stone", d.slug)
        assertEquals(96, d.episodes.size)
        assertEquals("ภาค 2 ตอน 1", d.episodes[24].label)
        val rz = p[1].first
        assertEquals("yt-re-zero", rz.slug)
        assertEquals(listOf(26, 25, 16), rz.episodes.groupBy { it.season }.values.map { it.size })
        assertEquals(25, rz.episodes.count { it.opEnd != null })
        assertEquals(19, rz.episodes.count { it.edBeforeEnd!! > 0 })
    }
}
