package local.animeseven.sync.firebase

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import local.animeseven.stats.StatsStore
import local.animeseven.sync.SecretStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FirebaseEventsTest {
    private lateinit var root: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cfg = FirebaseConfig("p", "KEY", "https://db", "web", "tv", "S")

    @Before fun setUp() { root = Files.createTempDirectory("fbev").toFile() }
    @After fun tearDown() { scope.cancel(); root.deleteRecursively() }

    private class Req(val method: String, val url: String, val body: String?)

    private class Fake(val handler: (Req) -> RestResponse) : RestApi {
        val reqs = mutableListOf<Req>()
        override suspend fun send(method: String, url: String, body: String?, contentType: String): RestResponse {
            if (url.startsWith("https://securetoken")) return RestResponse(200, """{"id_token":"T","refresh_token":"r","expires_in":"3600"}""")
            val r = Req(method, url, body); reqs += r; return handler(r)
        }
        override fun stream(url: String): Flow<SseEvent> = error("no stream")
        fun patches() = reqs.filter { it.method == "PATCH" }
    }

    private fun ev(id: String, t: Long) = """{"id":"$id","t":$t,"dev":"a","type":"play"}"""
    private fun store() = StatsStore(File(root, "events"), File(root, "state.json"), clock = { 500L })
    private fun events(api: Fake, s: StatsStore): FirebaseEvents {
        val secrets = SecretStore(memPrefs()).apply { fbUid = "u1"; fbRefreshToken = "r" }
        return FirebaseEvents(s, FirebaseAuth(api, cfg, secrets, { 0L }) { }, api, "https://db", scope)
    }

    @Test fun pull_mergesRemoteEvents() = runBlocking {
        val api = Fake { RestResponse(200, """{"e1":${ev("e1", 100)},"e2":${ev("e2", 200)}}""") }
        val s = store()
        assertTrue(events(api, s).pull())
        assertEquals("https://db/users/u1/events.json?auth=T", api.reqs[0].url)
        assertEquals(setOf("e1", "e2"), s.allEvents().map { it.id }.toSet())
    }

    @Test fun push_patchesDirtyMonthEvents() = runBlocking {
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, """{"old":${ev("old", 100)}}""") else RestResponse(200, "{}") }
        val s = store()
        val mine = s.emit("play")!!
        assertTrue(events(api, s).push())
        assertEquals(1, api.patches().size)
        assertEquals(setOf(mine.id), (Json.parseToJsonElement(api.patches()[0].body!!) as JsonObject).keys)
        assertTrue(s.dirtySnapshot().isEmpty())
        events(api, s).push() // nothing dirty: no second PATCH
        assertEquals(1, api.patches().size)
    }

    @Test fun push_secondPushMakesNoGetAndSendsOnlyNewIds() = runBlocking {
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, """{"old":${ev("old", 100)}}""") else RestResponse(200, "{}") }
        val s = store()
        val f = events(api, s)
        s.emit("play")!!
        assertTrue(f.push())
        val b = s.emit("watch")!!
        assertTrue(f.push())
        assertEquals(1, api.reqs.count { it.method == "GET" })
        assertEquals(setOf(b.id), (Json.parseToJsonElement(api.patches()[1].body!!) as JsonObject).keys)
    }

    @Test fun failedPatchIsNotRemembered() = runBlocking {
        var fail = true
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, "null") else if (fail) RestResponse(500, "x") else RestResponse(200, "{}") }
        val s = store()
        val f = events(api, s)
        val a = s.emit("play")!!
        assertFalse(f.push())
        fail = false
        assertTrue(f.push())
        assertEquals(setOf(a.id), (Json.parseToJsonElement(api.patches()[1].body!!) as JsonObject).keys)
    }

    @Test fun pullIfStale_skipsWithinTenMinutes() = runBlocking {
        val api = Fake { RestResponse(200, "null") }
        var now = 1_000L
        val secrets = SecretStore(memPrefs()).apply { fbUid = "u1"; fbRefreshToken = "r" }
        val f = FirebaseEvents(store(), FirebaseAuth(api, cfg, secrets, { 0L }) { }, api, "https://db", scope, clock = { now })
        f.pullIfStale()
        now += 9 * 60_000L
        f.pullIfStale()
        assertEquals(1, api.reqs.size)
        now += 2 * 60_000L
        f.pullIfStale()
        assertEquals(2, api.reqs.size)
        f.pull() // the stats screen's own pull is unconditional
        assertEquals(3, api.reqs.size)
    }

    @Test fun push_clearDeletesOlderRemote() = runBlocking {
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, """{"e1":${ev("e1", 100)},"e2":${ev("e2", 600)}}""") else RestResponse(200, "{}") }
        val s = store()
        s.clearAll() // clear event at t=500
        assertEquals(500L, s.pendingClearT())
        assertTrue(events(api, s).push())
        val body = api.patches().single().body!!
        assertTrue(body.contains("\"e1\":null"))
        assertFalse(body.contains("\"e2\":null"))
        assertNull(s.pendingClearT())
    }

    @Test fun pushAll_sendsOnlyIdsMissingOnServer() = runBlocking {
        val s = store()
        s.merge(listOf(StatsStoreEvent.of(ev("a", 100)), StatsStoreEvent.of(ev("b", 200))))
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, """{"a":${ev("a", 100)}}""") else RestResponse(200, "{}") }
        events(api, s).pushAll()
        assertEquals(setOf("b"), (Json.parseToJsonElement(api.patches().single().body!!) as JsonObject).keys)
    }
}

private object StatsStoreEvent {
    fun of(line: String) = local.animeseven.stats.EventLog.parseLine(line)!!
}
