package local.animeseven.stats

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GenreStoreTest {
    private lateinit var dir: File
    private var now = 1_000_000_000_000L
    private val sent = ArrayList<String>()
    private var reply: Pair<Int, String> = 200 to ""

    @Before fun setUp() { dir = Files.createTempDirectory("genres").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun store() = GenreStore(File(dir, "genres-cache.json"), { body -> sent.add(body); reply }, { now })

    private val hit = """{"data":{"Media":{"id":154587,"genres":["Adventure","Drama","Fantasy","Ecchi"],"title":{"romaji":"Sousou no Frieren"}}}}"""
    private val miss = """{"errors":[{"message":"Not Found.","status":404}],"data":{"Media":null}}"""

    @Test fun mapsAniListGenresToThaiAndDropsTheRest() = runBlocking {
        reply = 200 to hit
        val s = store()
        s.fetch("frieren", "Frieren คำอธิษฐานในวันที่จากลา")
        assertEquals(listOf("ผจญภัย", "ดราม่า", "แฟนตาซี"), s.genresOf("frieren"))
        assertTrue(sent.single().contains("\"q\":\"Frieren\""))
        assertEquals(listOf("ผจญภัย", "ดราม่า", "แฟนตาซี"), store().genresOf("frieren")) // survives a restart
    }

    @Test fun aMissIsCachedForSevenDays() = runBlocking {
        reply = 404 to miss
        val s = store()
        assertTrue(s.needsFetch("x", "Some Show"))
        s.fetch("x", "Some Show")
        assertNull(s.genresOf("x"))
        assertFalse(s.needsFetch("x", "Some Show"))
        now += GenreStore.MISS_TTL_MS + 1
        assertTrue(s.needsFetch("x", "Some Show"))
    }

    @Test fun errorsAreNotCached() = runBlocking {
        reply = 429 to "{}"
        val s = store()
        try { s.fetch("x", "Some Show"); fail() } catch (_: AniListException) {}
        assertTrue(s.needsFetch("x", "Some Show"))
    }

    @Test fun thaiOnlyTitleNeverCallsAniList() = runBlocking {
        val s = store()
        assertFalse(s.needsFetch("x", "สัประยุทธ์ทะลุฟ้า"))
        s.fetch("x", "สัประยุทธ์ทะลุฟ้า")
        assertTrue(sent.isEmpty())
        assertNull(s.genresOf("x"))
    }
}
