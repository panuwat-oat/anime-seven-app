package local.animeseven.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FairyParsersTest {
    private fun fx(name: String) =
        javaClass.getResourceAsStream("/fixtures/fairy/$name")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test fun baseJs_givesPlaybackKey() {
        assertEquals("uHQk1CqN", FairyParsers.parseBaseKey(fx("base-0i4HauYIHD.js")))
    }

    @Test fun playbackHtml_givesHostAndVideoId_andManifest() {
        val (host, vid) = FairyParsers.parsePlayback(fx("playback-v-uHQk1CqN.html"))!!
        assertEquals("anime.tonytonychopper.net", host)
        assertEquals("JnvXvJf3", vid)
        assertEquals("https://anime.tonytonychopper.net/file2/JnvXvJf3/", FairyParsers.manifestUrl(host, vid))
    }

    @Test fun nullKeyAndMissingKey_areErrors() {
        assertNull(FairyParsers.parseBaseKey("null"))
        assertNull(FairyParsers.parseBaseKey(" null\n"))
        assertNull(FairyParsers.parseBaseKey(""))
        assertNull(FairyParsers.parseBaseKey("var url = webmainapp + \"playback/f/null/\";"))
        assertNull(FairyParsers.parseBaseKey("var webmainapp = 'x'; no key here"))
        assertNull(FairyParsers.parsePlayback("null"))
    }

    @Test fun watchUrlRoundTrip() {
        val url = FairyParsers.watchUrl("0i4HauYIHD")
        assertEquals("https://fairyanime.net/watch/0i4HauYIHD.html", url)
        assertEquals("0i4HauYIHD", FairyParsers.watchId(url))
        assertNull(FairyParsers.watchId("https://www.youtube.com/watch?v=abc"))
    }
}
