package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class EpisodeThumbsTest {
    @Test fun key_isSlugHashEp() {
        assertEquals("swallowed-star#245", Thumbs.key("swallowed-star", 245))
    }

    @Test fun spec_youtubeWins_thenSavedPoster_thenNothing() {
        val yt = Thumbs.spec("abcDEF12345", "https://x/saved.jpg", "https://x/poster.jpg")
        assertEquals("https://i.ytimg.com/vi/abcDEF12345/mqdefault.jpg", yt.primary)
        assertEquals("https://x/poster.jpg", yt.fallback)

        val saved = Thumbs.spec(null, "https://x/saved.jpg", "https://x/poster.jpg")
        assertEquals("https://x/saved.jpg", saved.primary)

        val none = Thumbs.spec(null, "", "https://x/poster.jpg")
        assertNull(none.primary)
        assertEquals("https://x/poster.jpg", none.fallback)

        val bare = Thumbs.spec(" ", null, "")
        assertNull(bare.primary)
        assertNull(bare.fallback)
    }

    @Test fun referer_playerCdnGetsEmbedPage_othersGetSite() {
        assertEquals("https://nya.animenani.com/", Thumbs.refererFor("cat.animenani.com"))
        assertEquals("https://nya.animenani.com/", Thumbs.refererFor("animenani.com"))
        assertEquals(AnimeSevenClient.BASE + "/", Thumbs.refererFor("www.anime-seven.com"))
        assertEquals(AnimeSevenClient.BASE + "/", Thumbs.refererFor("notanimenani.com"))
        assertEquals(AnimeSevenClient.BASE + "/", Thumbs.refererFor("i.ytimg.com"))
    }

    @Test fun encodeDecode_roundTrip_andBadInput() {
        val m = linkedMapOf("a#1" to "https://x/1.jpg", "a#2" to "https://x/2.jpg")
        assertEquals(m, EpisodeThumbs.decode(EpisodeThumbs.encode(m)))
        assertEquals(emptyMap<String, String>(), EpisodeThumbs.decode("not json"))
        assertEquals(emptyMap<String, String>(), EpisodeThumbs.decode("[1,2]"))
    }

    @Test fun trim_dropsOldestFirst() {
        val m = linkedMapOf("a" to "1", "b" to "2", "c" to "3")
        assertEquals(listOf("b", "c"), EpisodeThumbs.trim(m, 2).keys.toList())
        assertEquals(m, EpisodeThumbs.trim(m, 3))
    }

    @Test fun store_putGetPersists_andIgnoresBlank() {
        val f = File.createTempFile("ep-thumbs", ".json")
        try {
            val s = EpisodeThumbs(f)
            s.put("slug", 3, "https://x/3.jpg")
            s.put("slug", 4, "")
            assertEquals("https://x/3.jpg", s.get("slug", 3))
            assertNull(s.get("slug", 4))
            assertEquals("https://x/3.jpg", EpisodeThumbs(f).get("slug", 3))
        } finally {
            f.delete()
        }
    }
}
