package local.animeseven.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import local.animeseven.stats.EventLog
import local.animeseven.stats.StatsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** A fake GitHub: gists with files {name -> content}; every call is recorded. No real network. */
private class FakeGitHub : GitHubApi {
    val gists = LinkedHashMap<String, LinkedHashMap<String, String>>()
    val calls = ArrayList<String>()
    var failWith: GitHubHttpException? = null
    var truncateRaw = false

    override suspend fun call(method: String, path: String, body: JsonElement?): JsonElement {
        calls.add("$method $path")
        failWith?.let { throw it }
        val o = body as? JsonObject
        return when {
            method == "GET" && path.startsWith("/gists?") -> JsonArray(
                gists.map { (id, files) -> JsonObject(mapOf("id" to JsonPrimitive(id), "files" to JsonObject(files.mapValues { JsonObject(emptyMap()) }))) },
            )
            method == "POST" && path == "/gists" -> {
                val id = "g${gists.size + 1}"
                gists[id] = LinkedHashMap()
                applyFiles(id, o!!["files"] as JsonObject)
                JsonObject(mapOf("id" to JsonPrimitive(id)))
            }
            method == "GET" && path.startsWith("/gists/") -> {
                val id = path.removePrefix("/gists/")
                val files = gists[id] ?: throw GitHubHttpException(404, "GitHub 404")
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(id),
                        "files" to JsonObject(
                            files.mapValues { (n, c) ->
                                JsonObject(
                                    buildMap {
                                        put("size", JsonPrimitive(c.toByteArray().size))
                                        if (truncateRaw) {
                                            put("truncated", JsonPrimitive(true)); put("raw_url", JsonPrimitive("https://raw/$id/$n")); put("content", JsonPrimitive(""))
                                        } else put("content", JsonPrimitive(c))
                                    },
                                )
                            },
                        ),
                    ),
                )
            }
            method == "PATCH" -> {
                applyFiles(path.removePrefix("/gists/"), o!!["files"] as JsonObject)
                JsonObject(emptyMap())
            }
            else -> error("unexpected $method $path")
        }
    }

    override suspend fun raw(url: String): String {
        calls.add("RAW $url")
        val (id, name) = url.removePrefix("https://raw/").split("/", limit = 2)
        return gists[id]!![name]!!
    }

    private fun applyFiles(id: String, files: JsonObject) {
        for ((n, v) in files) {
            if (v is JsonNull) gists[id]!!.remove(n) else gists[id]!![n] = ((v as JsonObject)["content"] as JsonPrimitive).content
        }
    }
}

class EventSyncTest {
    private lateinit var root: File
    private var now = 1796446800000L // 2026-12-05
    private val api = FakeGitHub()
    private var token: String? = "tok"
    private var gistId: String? = null

    @Before fun setUp() { root = Files.createTempDirectory("evsync").toFile() }
    @After fun tearDown() { root.deleteRecursively() }

    private fun store(name: String) = StatsStore(File(root, "$name/events"), File(root, "$name/state.json"), { now }, devPrefix = name)
    private fun sync(s: StatsStore, id: Array<String?> = arrayOf(gistId)) =
        EventSync(s, api, { token }, { id[0] }, { id[0] = it })

    private fun remoteMonth(id: String, month: String) = api.gists[id]?.get("anime-seven-events-$month.jsonl")

    @Test fun createsASecretGistWithReadmeAndMonthFileOnFirstPush() = runBlocking {
        val s = store("a")
        s.emit("pause")
        val id = arrayOf<String?>(null)
        assertTrue(sync(s, id).push())
        val gid = id[0]!!
        assertTrue(api.gists[gid]!!.containsKey("anime-seven-events-README.md"))
        assertEquals(s.monthContent("2026-12"), remoteMonth(gid, "2026-12"))
        assertTrue(s.dirtySnapshot().isEmpty())
    }

    @Test fun findsAnExistingEventsGistByItsReadme() = runBlocking {
        api.gists["old"] = linkedMapOf("anime-seven-events-README.md" to "x")
        api.gists["hist"] = linkedMapOf("anime-seven-history.json" to "{}")
        val s = store("a")
        s.emit("pause")
        val id = arrayOf<String?>(null)
        sync(s, id).push()
        assertEquals("old", id[0])
        assertFalse(api.calls.any { it == "POST /gists" })
    }

    @Test fun nothingDirtyMeansNoNetwork() = runBlocking {
        val s = store("a")
        assertTrue(sync(s, arrayOf("g")).push())
        assertTrue(api.calls.isEmpty())
    }

    @Test fun noTokenKeepsEventsLocal() = runBlocking {
        token = null
        val s = store("a")
        s.emit("pause")
        sync(s).push()
        assertTrue(api.calls.isEmpty())
        assertEquals(setOf("2026-12"), s.dirtySnapshot().keys)
    }

    @Test fun twoDevicesMergeThroughTheGist() = runBlocking {
        val id = arrayOf<String?>(null)
        val a = store("a"); val b = store("d")
        a.emit("pause"); now += 1000
        sync(a, id).push()
        b.emit("seek"); now += 1000
        val sb = sync(b, id)
        sb.push() // pulls A's event, then writes the union
        assertEquals(2, b.allEvents().size)
        sync(a, id).pull()
        assertEquals(2, a.allEvents().size)
        assertEquals(a.allEvents().map { it.id }, b.allEvents().map { it.id })
        assertEquals(2, EventLog.parseJsonl(remoteMonth(id[0]!!, "2026-12")!!).size)
    }

    @Test fun unchangedRemoteSizeIsNotReadAgain() = runBlocking {
        val id = arrayOf<String?>(null)
        val a = store("a"); a.emit("pause")
        val sa = sync(a, id); sa.push()
        api.calls.clear()
        api.truncateRaw = true
        sa.pull()
        assertFalse(api.calls.any { it.startsWith("RAW") }) // size matches what we pushed
    }

    @Test fun truncatedFilesAreReadFromRawUrl() = runBlocking {
        val id = arrayOf<String?>(null)
        val a = store("a"); a.emit("pause"); sync(a, id).push()
        val b = store("d")
        api.truncateRaw = true
        sync(b, id).pull()
        assertEquals(1, b.allEvents().size)
        assertTrue(api.calls.any { it.startsWith("RAW") })
    }

    @Test fun clearDeletesOlderMonthFilesRemotely() = runBlocking {
        val id = arrayOf<String?>(null)
        val a = store("a")
        now = 1793000000000L // 2026-10-26
        a.emit("pause")
        sync(a, id).push()
        now = 1796446800000L
        a.emit("pause")
        sync(a, id).push()
        assertNotNull(remoteMonth(id[0]!!, "2026-10"))
        now += 1000
        a.clearAll()
        sync(a, id).push()
        assertNull(remoteMonth(id[0]!!, "2026-10"))
        val dec = EventLog.parseJsonl(remoteMonth(id[0]!!, "2026-12")!!)
        assertEquals(listOf("clear"), dec.map { it.type })
        assertNull(a.pendingClearT())
        // another device that still has old events drops them on its next pull
        val b = store("d")
        sync(b, id).pull()
        assertEquals(listOf("clear"), b.allEvents().map { it.type })
    }

    @Test fun errorsNeverThrowAndAreRetriedOnTheNextTrigger() = runBlocking {
        val s = store("a")
        s.emit("pause")
        val id = arrayOf<String?>("g1")
        val es = sync(s, id)
        api.failWith = GitHubHttpException(500, "GitHub 500")
        assertFalse(es.push())
        assertEquals("GitHub 500", es.lastError)
        assertEquals(setOf("2026-12"), s.dirtySnapshot().keys)
        api.failWith = null
        api.gists["g1"] = linkedMapOf("anime-seven-events-README.md" to "x")
        assertTrue(es.push())
        assertNull(es.lastError)
        assertTrue(s.dirtySnapshot().isEmpty())
    }

    @Test fun aDeletedGistIdIsForgotten() = runBlocking {
        val s = store("a")
        s.emit("pause")
        val id = arrayOf<String?>("gone")
        assertFalse(sync(s, id).push())
        assertNull(id[0])
        assertTrue(sync(s, id).push()) // next trigger finds / creates a new one
        assertNotNull(id[0])
    }
}
