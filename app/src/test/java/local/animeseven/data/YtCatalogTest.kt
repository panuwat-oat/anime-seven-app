package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YtCatalogTest {
    private val json = """{"version":1,"series":[{"key":"x","title":"X","channel":"Ch","poster":"p","introEnd":90,"outroSkip":60,
      "seasons":[{"name":"ภาค 1","videos":[{"id":"aaaaaaaaaaa"},{"id":"bbbbbbbbbbb"}]},
                 {"name":"ภาค 2","compilation":true,"videos":[{"id":"ccccccccccc","title":"รวม"}]},
                 {"name":"ภาค 3","videos":[{"id":"ddddddddddd"}]}]}]}"""

    @Test fun numbersEpisodesGloballyAcrossSeasons() {
        val (d, skip) = YtCatalog.parse(json).single()
        assertEquals(YtCatalog.BASE, d.id)
        assertEquals("yt-x", d.slug)
        assertEquals(listOf(1, 2, 3, 4), d.episodes.map { it.ep })
        assertEquals(listOf(1, 1, 2, 3), d.episodes.map { it.season })
        assertEquals(listOf("ภาค 1 ตอน 1", "ภาค 1 ตอน 2", "รวม", "ภาค 3 ตอน 1"), d.episodes.map { it.label })
        assertTrue(d.episodes[2].compilation && !d.episodes[3].compilation)
        assertEquals("https://www.youtube.com/watch?v=ccccccccccc", d.episodes[2].url)
        assertEquals(90 to 60, skip)
    }

    @Test fun perEpisodeOpWindowAndEd() {
        val j = """{"series":[{"key":"y","title":"Y","channel":"C","poster":"p","seasons":[{"name":"S","videos":[
            {"id":"aaaaaaaaaaa","op":[95,184],"ed":88},{"id":"bbbbbbbbbbb"},{"id":"ccccccccccc","op":[50,40]}]}]}]}"""
        val eps = YtCatalog.parse(j).single().first.episodes
        assertEquals(Triple(95, 184, 88), Triple(eps[0].opStart, eps[0].opEnd, eps[0].edBeforeEnd))
        assertEquals(null, eps[1].opEnd)
        assertEquals(null, eps[2].opEnd) // invalid window ignored
    }
}
