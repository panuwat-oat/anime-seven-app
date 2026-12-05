package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SeriesStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun detail(id: Int) = SeriesDetail(
        id = id, title = "VISIONQUEST", fullTitle = "VISIONQUEST (2026) วิกฤตวิชั่น", posterUrl = "p", description = "d",
        slug = "hdr-visionquest", episodes = listOf(Episode(1, 0, "https://www.123-hdr.com/visionquest", label = "ตอน 1")),
        dub = true, sub = true, finished = false, pageUrl = "https://www.123-hdr.com/visionquest", hdr = true,
    )

    @Test fun roundTrip() {
        val s = SeriesStore(tmp.root)
        s.save(detail(4_000_000))
        assertEquals(detail(4_000_000), s.load(4_000_000))
        assertNull(s.load(4_000_001))
    }

    @Test fun keepsNewestOnly() {
        val s = SeriesStore(tmp.root, max = 2)
        s.save(detail(1)); Thread.sleep(20)
        s.save(detail(2)); Thread.sleep(20)
        s.save(detail(3))
        assertNull(s.load(1))
        assertEquals(3, s.load(3)?.id)
    }

    @Test fun corruptFileIsIgnored() {
        tmp.root.resolve("7.json").writeText("{not json")
        assertNull(SeriesStore(tmp.root).load(7))
    }
}
