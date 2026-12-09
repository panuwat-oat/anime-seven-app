package local.animeseven.sync.firebase

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import local.animeseven.sync.HistoryStore
import local.animeseven.sync.Record
import local.animeseven.sync.SecretStore
import local.animeseven.sync.SyncState
import local.animeseven.sync.parseHistory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files

fun memPrefs(): SharedPreferences {
    val m = mutableMapOf<String, String>()
    val editor = Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { p, method, a ->
        when (method.name) {
            "putString" -> { m[a[0] as String] = a[1] as String; p }
            "remove" -> { m.remove(a[0] as String); p }
            "clear" -> { m.clear(); p }
            else -> null
        }
    }
    return Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, a ->
        when (method.name) {
            "getString" -> m[a[0] as String] ?: a[1]
            "edit" -> editor
            else -> error("unexpected ${method.name}")
        }
    } as SharedPreferences
}

class FirebaseSyncTest {
    private lateinit var root: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cfg = FirebaseConfig("p", "KEY", "https://db", "web", "tv", "S")

    @Before fun setUp() { root = Files.createTempDirectory("fbsync").toFile() }
    @After fun tearDown() { scope.cancel(); root.deleteRecursively() }

    private class Req(val method: String, val url: String, val body: String?)

    /** RTDB handler + a securetoken endpoint that hands out T1, T2, ...; streams are served from [streams] in order. */
    private class Fake(val handler: (Req) -> RestResponse) : RestApi {
        val reqs = mutableListOf<Req>()
        val streams = ArrayDeque<() -> Flow<SseEvent>>()
        val streamUrls = mutableListOf<String>()
        var tokens = 0
        override suspend fun send(method: String, url: String, body: String?, contentType: String): RestResponse {
            if (url.startsWith("https://securetoken")) return RestResponse(200, """{"id_token":"T${++tokens}","refresh_token":"r","expires_in":"3600"}""")
            val r = Req(method, url, body); reqs += r; return handler(r)
        }
        override fun stream(url: String): Flow<SseEvent> { streamUrls += url; return streams.removeFirst()() }
        fun patches() = reqs.filter { it.method == "PATCH" }
    }

    private fun rec(updated: Long, extra: String = "") = """{"title":"x","updated":$updated$extra}"""
    private fun store(json: String) = HistoryStore(File(root, "h.json").apply { writeText(json) })
    private val sleeps = mutableListOf<Long>()

    private fun sync(api: Fake, s: HistoryStore): FirebaseSync {
        val secrets = SecretStore(memPrefs()).apply { fbUid = "u1"; fbRefreshToken = "r" }
        val auth = FirebaseAuth(api, cfg, secrets, { 0L }) { }
        return FirebaseSync(s, auth, api, "https://db", scope, throttleMs = 10) { sleeps += it; delay(5) }
    }

    private fun bodyKeys(r: Req) = (Json.parseToJsonElement(r.body!!) as JsonObject).keys

    @Test fun push_patchesOnlyChangedSlugs() = runBlocking {
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, """{"s1":${rec(100)}}""") else RestResponse(200, "{}") }
        val s = store("""{"s1":${rec(100)},"s2":${rec(200)}}""")
        val f = sync(api, s)
        f.push()
        assertEquals(1, api.patches().size)
        val p = api.patches()[0]
        assertEquals("https://db/users/u1/history.json?auth=T1", p.url)
        assertEquals(setOf("s2"), bodyKeys(p))
        f.push() // server now known to hold s2: nothing to send
        assertEquals(1, api.patches().size)
    }

    @Test fun push_ruleRejectMergesAndRetries() = runBlocking {
        val api = Fake { r ->
            when {
                r.method == "PATCH" -> RestResponse(401, """{"error":"Permission denied"}""")
                r.url.contains("/history/s1.json") -> RestResponse(200, rec(300))
                else -> RestResponse(200, "null")
            }
        }
        val s = store("""{"s1":${rec(200)}}""")
        sync(api, s).push()
        assertEquals(1, api.patches().size)
        assertEquals(300L, s.history.value["s1"]!!.updated)
    }

    @Test fun push_multiSlugRejectReadsEveryOneThenSendsTheRest() = runBlocking {
        var denied = false
        val api = Fake { r ->
            when {
                r.method == "PATCH" && !denied -> { denied = true; RestResponse(401, """{"error":"Permission denied"}""") }
                r.method == "PATCH" -> RestResponse(200, "{}")
                r.url.contains("/history/s1.json") -> RestResponse(200, rec(300))
                r.url.contains("/history/s2.json") -> RestResponse(200, rec(100))
                else -> RestResponse(200, "null")
            }
        }
        val s = store("""{"s1":${rec(200)},"s2":${rec(200)}}""")
        sync(api, s).push()
        assertEquals(2, api.patches().size)
        assertEquals(setOf("s1", "s2"), bodyKeys(api.patches()[0]))
        assertEquals(setOf("s2"), bodyKeys(api.patches()[1]))
        assertEquals(300L, s.history.value["s1"]!!.updated)
    }

    @Test fun push_refreshesOnExpiredToken() = runBlocking {
        val api = Fake { r ->
            when {
                r.method == "GET" -> RestResponse(200, "null")
                r.url.endsWith("auth=T1") -> RestResponse(401, """{"error":"Auth token is expired"}""")
                else -> RestResponse(200, "{}")
            }
        }
        val s = store("""{"s1":${rec(100)}}""")
        sync(api, s).push()
        assertEquals(listOf("auth=T1", "auth=T2"), api.patches().map { it.url.substringAfter('?') })
        assertEquals(0, api.reqs.count { it.method == "GET" && it.url.contains("/history/") }) // not a rules denial
    }

    @Test fun push_tombstoneAndEncodedKey() = runBlocking {
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, "null") else RestResponse(200, "{}") }
        val s = store("""{"a.b":${rec(100, ",\"deleted\":true")}}""")
        sync(api, s).push()
        val body = Json.parseToJsonElement(api.patches()[0].body!!) as JsonObject
        assertEquals(setOf("a%2Eb"), body.keys)
        assertTrue(body.toString().contains("\"deleted\":true"))
    }

    @Test fun pushAll_sendsOnlySlugsAheadOfServer() = runBlocking {
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, """{"s1":${rec(100)}}""") else RestResponse(200, "{}") }
        val f = sync(api, store("""{"s1":${rec(100)},"s2":${rec(5)}}"""))
        f.pushAll()
        assertEquals(setOf("s2"), bodyKeys(api.patches()[0]))
    }

    @Test fun liveLoop_mergesPutAndPatchWithKeyDecodingAndNullPut() = runBlocking {
        val api = Fake { RestResponse(200, "null") }
        api.streams += { flow {
            emit(SseEvent("put", """{"path":"/","data":null}"""))
            emit(SseEvent("put", """{"path":"/","data":{"s1":${rec(10)}}}"""))
            emit(SseEvent("patch", """{"path":"/","data":{"s2":${rec(20)}}}"""))
            emit(SseEvent("put", """{"path":"/a%2Eb","data":${rec(30)}}"""))
            emit(SseEvent("keep-alive", "null"))
            delay(Long.MAX_VALUE)
        } }
        val s = store("{}")
        val job = scope.launch { sync(api, s).liveLoop() }
        until { s.history.value.keys == setOf("s1", "s2", "a.b") }
        job.cancel()
        assertEquals("https://db/users/u1/history.json?auth=T1", api.streamUrls[0])
    }

    @Test fun liveLoop_reconnectsAfterAuthRevoked() = runBlocking {
        val api = Fake { RestResponse(200, "null") }
        api.streams += { flow { emit(SseEvent("auth_revoked", "null")) } }
        api.streams += { flow { delay(Long.MAX_VALUE) } }
        val job = scope.launch { sync(api, store("{}")).liveLoop() }
        until { api.streamUrls.size == 2 }
        job.cancel()
        assertTrue(api.streamUrls[0].endsWith("auth=T1"))
        assertTrue(api.streamUrls[1].endsWith("auth=T2")) // refreshed, no waiting
        assertTrue(sleeps.isEmpty())
    }

    @Test fun liveLoop_cancelEventReconnectsAfterBackoff() = runBlocking {
        val api = Fake { RestResponse(200, "null") }
        api.streams += { flow { emit(SseEvent("cancel", "null")) } }
        api.streams += { flow { delay(Long.MAX_VALUE) } }
        val job = scope.launch { sync(api, store("{}")).liveLoop() }
        until { api.streamUrls.size == 2 }
        job.cancel()
        assertEquals(listOf(5_000L), sleeps)
    }

    @Test fun liveLoop_repeatedStreamFailuresBackOffEvenWhenPullsSucceed() = runBlocking {
        val api = Fake { RestResponse(200, "null") }
        repeat(5) { api.streams += { flow { throw java.io.IOException("stream down") } } }
        api.streams += { flow { delay(Long.MAX_VALUE) } }
        val job = scope.launch { sync(api, store("{}")).liveLoop() }
        until { api.streamUrls.size == 6 }
        job.cancel()
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L), sleeps)
    }

    @Test fun revokedRefreshToken_showsErrorAndStopsRetrying() = runBlocking {
        val api = object : RestApi {
            var calls = 0
            override suspend fun send(method: String, url: String, body: String?, contentType: String): RestResponse {
                calls++
                return RestResponse(400, """{"error":{"message":"TOKEN_EXPIRED"}}""")
            }
            override fun stream(url: String): Flow<SseEvent> = error("no stream")
        }
        val secrets = SecretStore(memPrefs()).apply { fbUid = "u1"; fbRefreshToken = "r" }
        val f = FirebaseSync(store("""{"s1":${rec(1)}}"""), FirebaseAuth(api, cfg, secrets, { 0L }) { }, api, "https://db", scope, 10) { sleeps += it }
        f.liveLoop() // returns instead of looping
        assertEquals(SyncState.Error("ต้องล็อกอินใหม่"), f.state.value)
        assertTrue(sleeps.isEmpty())
        assertEquals(1, api.calls)
    }

    @Test fun liveLoop_partialPatchAtSlugPullsInsteadOfMerging() = runBlocking {
        var gets = 0
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, if (gets++ == 0) "null" else """{"s1":${rec(999, ",\"ep\":3")}}""") else RestResponse(200, "{}") }
        api.streams += { flow {
            emit(SseEvent("patch", """{"path":"/s1","data":{"updated":999}}"""))
            delay(Long.MAX_VALUE)
        } }
        val s = store("""{"s1":${rec(10, ",\"ep\":1")}}""")
        val job = scope.launch { sync(api, s).liveLoop() }
        until { s.history.value["s1"]!!.updated == 999L }
        job.cancel()
        val r = s.history.value["s1"]!!
        assertEquals("x", r.title)
        assertEquals(3, r.ep)
        assertTrue(api.patches().none { it.body!!.contains("\"updated\":999,") && !it.body!!.contains("title") })
    }

    @Test fun liveLoop_putRootReplacesKnown() = runBlocking {
        val api = Fake { r -> if (r.method == "GET") RestResponse(200, """{"s2":${rec(100)}}""") else RestResponse(200, "{}") }
        api.streams += { flow {
            emit(SseEvent("put", """{"path":"/","data":null}""")) // the server was wiped: s2 is ahead of it again
            delay(Long.MAX_VALUE)
        } }
        val job = scope.launch { sync(api, store("""{"s2":${rec(100)}}""")).liveLoop() }
        until { api.patches().isNotEmpty() }
        job.cancel()
        assertEquals(setOf("s2"), bodyKeys(api.patches()[0]))
    }

    private suspend fun until(ok: () -> Boolean) {
        repeat(200) { if (ok()) return; delay(25) }
        throw AssertionError("timed out")
    }
}
