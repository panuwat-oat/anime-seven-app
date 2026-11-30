package local.animeseven.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Talks to the real 4hd.me. Skipped unless the environment variable A7_LIVE=1 is set. */
class FourHdLiveTest {
    @Test
    fun mentalistS1E1_resolvesToPlayableM3u8() = runBlocking {
        assumeTrue(System.getenv("A7_LIVE") == "1")
        val http = OkHttpClient()
        val client = FourHdClient(http)
        val base = FourHdCatalog.parse(java.io.File("src/main/assets/4hd.json").readText()).single().series
        val seasons = FourHdParsers.parseShowPage(
            http.newCall(Request.Builder().url(base.pageUrl).header("User-Agent", AnimeSevenClient.USER_AGENT).build())
                .execute().use { it.body!!.string() },
        )
        assertEquals(7, seasons.size)
        val ep1 = seasons[0].episodes[0].second
        val src = client.resolve(ep1)
        println("LIVE manifest: " + src.manifestUrl.substringBefore('?'))
        http.newCall(
            Request.Builder().url(src.manifestUrl).header("User-Agent", AnimeSevenClient.USER_AGENT)
                .header("Referer", "https://nya.animenani.com/").header("Origin", "https://nya.animenani.com").build(),
        ).execute().use { r ->
            val body = r.body!!.string()
            println("LIVE m3u8 status=" + r.code + " bytes=" + body.length)
            assertEquals(200, r.code)
            assertTrue(body.startsWith("#EXTM3U") && body.contains("LANGUAGE=\"th\"") && body.contains("LANGUAGE=\"en\""))
        }
    }
}
