package local.animeseven.data

import kotlinx.coroutines.runBlocking
import local.animeseven.player.findTsStart
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Talks to the real 123-hdr.com (read-only). Skipped unless the environment variable A7_LIVE=1 is set. */
class HdrLiveTest {
    @Test
    fun visionquestEp2_resolvesToPlayable1080() = runBlocking {
        assumeTrue(System.getenv("A7_LIVE") == "1")
        val http = OkHttpClient()
        val client = HdrClient(http)
        val base = HdrCatalog.parse(java.io.File("src/main/assets/hdr.json").readText()).first().series
        val page = http.newCall(Request.Builder().url(base.pageUrl).header("User-Agent", AnimeSevenClient.USER_AGENT).build())
            .execute().use { it.body!!.string() }
        val eps = HdrParsers.parseEpisodes(page, base.pageUrl)
        println("LIVE episodes: ${eps.size}")
        assertEquals(8, eps.size)
        val src = client.resolve(eps[1].url)
        println("LIVE server label: ${src.audioLabel}")
        println("LIVE master: ${src.manifestUrl}")
        fun get(url: String, range: String? = null): ByteArray = http.newCall(
            Request.Builder().url(url).header("User-Agent", AnimeSevenClient.USER_AGENT)
                .header("Referer", "https://nya.animenani.com/")
                // the player sends the nya Origin everywhere except to 24playerhd (PlayerFactory.DropOriginFor24Player)
                .apply { if (!url.contains("24playerhd.com")) header("Origin", "https://nya.animenani.com") }
                .apply { if (range != null) header("Range", range) }.build(),
        ).execute().use { r ->
            assertTrue("HTTP ${r.code} $url", r.isSuccessful)
            r.body!!.bytes()
        }
        val rawMaster = String(get(src.manifestUrl))
        val variants = HdrParsers.parseMasterVariants(rawMaster, src.manifestUrl)
        println("LIVE variants: " + variants.joinToString { "${it.height}p" })
        val best = variants.maxBy { it.height }
        assertEquals(1080, best.height)
        val media = String(get(best.url))
        println("LIVE media head: " + media.take(40).replace('\r', ' ').replace('\n', ' '))
        assertTrue(media.trimStart().startsWith("#EXTM3U"))
        val seg = media.lines().first { it.startsWith("http") }
        println("LIVE first segment: " + seg.substringBefore('?'))
        val bytes = get(seg, "bytes=0-65535")
        val ts = findTsStart(bytes, bytes.size)
        println("LIVE segment bytes=${bytes.size} tsStart=$ts")
        assertTrue(ts in 0..4096)
    }
}
