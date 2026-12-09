package local.animeseven.sync.firebase

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import local.animeseven.stats.StatsStore
import local.animeseven.sync.EventsSync
import local.animeseven.sync.HistoryStore
import local.animeseven.sync.HistorySync
import local.animeseven.sync.Record
import local.animeseven.sync.SecretStore
import local.animeseven.sync.SyncState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class MigrationTest {
    private lateinit var root: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cfg = FirebaseConfig("p", "KEY", "https://db", "web", "tv", "S")

    @Before fun setUp() { root = Files.createTempDirectory("fbmig").toFile() }
    @After fun tearDown() { scope.cancel(); root.deleteRecursively() }

    private class Req(val method: String, val url: String, val body: String?)

    /** A tiny stateful RTDB: history slugs and events as raw JSON, PATCH merges children. */
    private class Server(var history: Map<String, String> = emptyMap(), var events: Map<String, String> = emptyMap()) : RestApi {
        val reqs = mutableListOf<Req>()
        override suspend fun send(method: String, url: String, body: String?, contentType: String): RestResponse {
            if (url.startsWith("https://securetoken")) return RestResponse(200, """{"id_token":"T","refresh_token":"r","expires_in":"3600"}""")
            reqs += Req(method, url, body)
            val isHist = url.contains("/history.json")
            val isEv = url.contains("/events.json")
            if (method == "GET") {
                val m = if (isHist) history else if (isEv) events else return RestResponse(200, "null")
                return RestResponse(200, if (m.isEmpty()) "null" else m.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" })
            }
            if (isHist || isEv) {
                val add = (Json.parseToJsonElement(body!!) as JsonObject).mapValues { it.value.toString() }
                if (isHist) history = history + add else events = events + add
            }
            return RestResponse(200, "{}")
        }
        override fun stream(url: String): Flow<SseEvent> = error("no stream")
        fun patches() = reqs.filter { it.method == "PATCH" }
        fun metaWrites() = reqs.filter { it.url.contains("/meta/") }
    }

    private class GistHist(val store: HistoryStore, val remote: Map<String, Record>, val fail: Boolean = false) : HistorySync {
        var pulls = 0
        override val state: StateFlow<SyncState> = MutableStateFlow(SyncState.Off)
        override suspend fun pull() { pulls++; if (fail) throw IOException("no net"); store.mergeRemote(remote) }
        override suspend fun push() {}
        override suspend fun syncNow() {}
        override fun schedulePush(now: Boolean) {}
        override suspend fun liveLoop() {}
    }

    private class GistEv(val ok: Boolean = true) : EventsSync {
        var pulls = 0
        override suspend fun pull(): Boolean { pulls++; return ok }
        override suspend fun push() = true
        override fun schedulePush(now: Boolean) {}
    }

    private fun rec(updated: Long) = """{"title":"x","updated":$updated}"""
    private fun records(json: String) = local.animeseven.sync.parseHistory(json)

    private class Rig(val api: Server, val secrets: SecretStore, val hist: HistoryStore, val gh: GistHist, val ge: GistEv, val m: Migration)

    private fun rig(
        server: Server = Server(),
        local: String = """{"s2":${rec(50)}}""",
        gist: Map<String, Record> = records("""{"s1":${rec(100)}}"""),
        token: String? = "ghp",
        gistFails: Boolean = false,
        eventsOk: Boolean = true,
    ): Rig {
        val secrets = SecretStore(memPrefs()).apply { fbUid = "u1"; fbRefreshToken = "r"; this.token = token; gistId = "g1"; eventsGistId = "g2" }
        val hist = HistoryStore(File(root, "h.json").apply { writeText(local) })
        val stats = StatsStore(File(root, "events"), File(root, "state.json"), clock = { 500L })
        val auth = FirebaseAuth(server, cfg, secrets, { 0L }) { }
        val fh = FirebaseSync(hist, auth, server, "https://db", scope)
        val fe = FirebaseEvents(stats, auth, server, "https://db", scope)
        val gh = GistHist(hist, gist, gistFails)
        val ge = GistEv(eventsOk)
        return Rig(server, secrets, hist, gh, ge, Migration(secrets, gh, ge, fh, fe, auth, server, "https://db", { hist.history.value.size }, { stats.allEvents().size }, { 777L }))
    }

    @Test fun migrate_mergesGistIntoFirebase() = runBlocking {
        val r = rig()
        assertEquals(MigrateResult.Done(2, 0), r.m.run())
        assertEquals(setOf("s1", "s2"), r.api.history.keys)
        val meta = r.api.metaWrites().single()
        assertEquals("PATCH", meta.method)
        assertTrue(meta.url.contains("/users/u1/meta/migratedFrom.json"))
        assertEquals("""{"gistId":"g1","eventsGistId":"g2","at":777}""", meta.body)
        assertNull(r.secrets.token)
        assertNull(r.secrets.gistId)
        assertNull(r.secrets.eventsGistId)
    }

    @Test fun migrate_gistFailsKeepsToken() = runBlocking {
        val r = rig(gistFails = true)
        assertTrue(r.m.run() is MigrateResult.Partial)
        assertEquals("ghp", r.secrets.token)
        assertEquals("g1", r.secrets.gistId)
        assertTrue(r.api.history.containsKey("s2"))
        assertTrue(r.api.metaWrites().isEmpty())
    }

    @Test fun migrate_eventsGistFailsKeepsToken() = runBlocking {
        val r = rig(eventsOk = false)
        assertTrue(r.m.run() is MigrateResult.Partial)
        assertEquals("ghp", r.secrets.token)
        assertTrue(r.api.history.containsKey("s2"))
        assertTrue(r.api.metaWrites().isEmpty())
    }

    @Test fun migrate_noTokenSkipsGist() = runBlocking {
        val r = rig(token = null)
        assertEquals(MigrateResult.Done(1, 0), r.m.run())
        assertEquals(0, r.gh.pulls)
        assertEquals(0, r.ge.pulls)
        assertEquals(setOf("s2"), r.api.history.keys) // local history went up
        assertTrue(r.api.metaWrites().isEmpty())
    }

    @Test fun migrate_isIdempotent() = runBlocking {
        val r = rig()
        r.m.run()
        val before = r.api.patches().size
        assertEquals(MigrateResult.Done(2, 0), r.m.run())
        assertEquals(before, r.api.patches().size)
        assertEquals(1, r.api.metaWrites().size)
    }

    @Test fun migrate_keepsNewerFirebaseRecords() = runBlocking {
        val r = rig(server = Server(history = mapOf("s1" to rec(300))))
        r.m.run()
        assertEquals(300L, r.hist.history.value["s1"]!!.updated)
        assertEquals(rec(300), r.api.history["s1"]) // the older gist copy never overwrote it
    }
}
