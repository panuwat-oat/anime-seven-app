package local.animeseven.sync

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

private const val FILE = "anime-seven-history.json"

/** GitHub as an OkHttp interceptor: one gist file, ETag bumped per PATCH. No real network. */
private class GistServer(@Volatile var content: String) : Interceptor {
    val calls = CopyOnWriteArrayList<String>()
    @Volatile var offline = false
    @Volatile var readOnly = false
    @Volatile private var rev = 0

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        if (offline) { calls.add("FAIL"); throw IOException("offline") }
        if (readOnly && req.method == "PATCH") {
            calls.add("DENIED")
            return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).message("x").code(403).body("{}".toResponseBody()).build()
        }
        val etag = "\"r$rev\""
        val unchanged = req.method == "GET" && req.header("If-None-Match") == etag
        calls.add(if (unchanged) "304" else req.method)
        if (req.method == "PATCH") {
            val b = Buffer().also { req.body!!.writeTo(it) }.readUtf8()
            val files = (Json.parseToJsonElement(b) as JsonObject)["files"] as JsonObject
            content = ((files[FILE] as JsonObject)["content"] as JsonPrimitive).content
            rev++
        }
        val body = JsonObject(mapOf("files" to JsonObject(mapOf(FILE to JsonObject(mapOf("content" to JsonPrimitive(content)))))))
        return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).message("x")
            .code(if (unchanged) 304 else 200).header("ETag", etag)
            .body((if (unchanged) "" else body.toString()).toResponseBody()).build()
    }

    fun count(m: String) = calls.count { it == m }
}

class GistSyncTest {
    private lateinit var root: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = GistServer("{}")

    @Before fun setUp() { root = Files.createTempDirectory("gist").toFile() }
    @After fun tearDown() { scope.cancel(); root.deleteRecursively() }

    private val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, m, a ->
        if (m.name == "getString") mapOf("token" to "t", "gistId" to "g")[a[0]] else error(m.name)
    } as SharedPreferences

    private fun store(json: String) = HistoryStore(File(root, "h.json").apply { writeText(json) })
    /** The router owns store.onChange in the app; here the gist stands in for it. */
    private fun sync(s: HistoryStore) =
        GistSync(s, SecretStore(prefs), OkHttpClient.Builder().addInterceptor(server).build(), scope, throttleMs = 100)
            .also { g -> s.onChange = { now -> g.schedulePush(now) } }

    private suspend fun until(what: String, ok: () -> Boolean) {
        repeat(100) { if (ok()) return; delay(50) }
        throw AssertionError("timed out: $what, calls=${server.calls}")
    }

    @Test fun pullSendsWhatTheGistLacksThenGoesQuiet() = runBlocking {
        server.content = """{"a":{"ep":4,"updated":1000,"watched":[3]}}"""
        val s = store("""{"a":{"ep":5,"updated":2000,"watched":[4]}}""")
        val g = sync(s)
        g.pull()
        until("heal push") { server.count("PATCH") == 1 }
        val sent = parseHistory(server.content)["a"]!!
        assertEquals(5, sent.ep)
        assertEquals(listOf(3, 4), sent.watched)
        g.pull()
        g.pull()
        delay(400)
        assertEquals(1, server.count("PATCH"))
        assertTrue(server.count("304") >= 1)
    }

    @Test fun failedPushIsRetriedWithoutAnotherChangeAndOneBlipIsNotShown() = runBlocking {
        val s = store("{}")
        val g = sync(s)
        server.offline = true
        s.update("a", mapOf("ep" to num(1)), pushNow = true)
        until("first failure") { server.count("FAIL") >= 1 }
        assertFalse(g.state.value is SyncState.Error)
        server.offline = false
        until("retry") { server.count("PATCH") == 1 }
        assertEquals(1, parseHistory(server.content)["a"]!!.ep)
    }

    @Test fun readableButNotWritableGistIsAnErrorUntilAPushGoesThrough() = runBlocking {
        val s = store("{}")
        val g = sync(s)
        server.readOnly = true
        s.update("a", mapOf("ep" to num(1)), pushNow = true)
        until("second refusal") { server.count("DENIED") >= 2 && g.state.value is SyncState.Error }
        g.pull()
        assertTrue("a good read does not hide it", g.state.value is SyncState.Error)
        server.readOnly = false
        g.pull()
        until("sent") { server.count("PATCH") == 1 && g.state.value is SyncState.Idle }
    }

    @Test fun manualSyncShowsItsErrorAtOnce() = runBlocking {
        val g = sync(store("{}"))
        server.offline = true
        runCatching { g.syncNow() }
        assertEquals(SyncState.Error(GistSync.NO_NETWORK), g.state.value)
    }

    @Test fun problemStaysWhileRetryingAndOnlyARealSyncCountsAsRecovered() {
        val bad = nextHealth(SyncHealth.Good(), SyncState.Error(GistSync.NO_NETWORK), 1000) as SyncHealth.Bad
        assertEquals(bad, nextHealth(bad, SyncState.Syncing, 2000))
        assertEquals(1000L, (nextHealth(bad, SyncState.Error("GitHub 500"), 3000) as SyncHealth.Bad).sinceMs)
        assertEquals(SyncHealth.Good(recovered = true), nextHealth(bad, SyncState.Idle(4000), 4000))
        assertEquals(SyncHealth.Good(recovered = false), nextHealth(bad, SyncState.Idle(500), 4000))
        assertEquals(SyncHealth.Good(), nextHealth(bad, SyncState.Off, 4000))
    }

    @Test fun causeSaysWhetherANewTokenIsNeeded() {
        assertTrue(syncCauseOf("GitHub 401: Bad credentials").reconnect)
        assertTrue(syncCauseOf("GitHub 404: Not Found").reconnect)
        assertFalse(syncCauseOf("GitHub 403: rate limit").reconnect)
        assertEquals("GitHub ไม่ตอบ (502)", syncCauseOf("GitHub raw 502").short)
        assertFalse(syncCauseOf(GistSync.NO_NETWORK).reconnect)
    }

    @Test fun pushSkipsThePatchWhenTheGistAlreadyMatches() = runBlocking {
        server.content = """{"a":{"ep":4,"updated":1000,"watched":[3]}}"""
        sync(store(server.content)).push()
        assertEquals(listOf("GET"), server.calls.toList())
    }

    @Test fun tiesDoNotCountAsAhead() {
        val a = parseHistory("""{"a":{"pos":1,"updated":5,"watched":[1]}}""")
        assertFalse(isAhead(a, parseHistory("""{"a":{"pos":2,"updated":5,"watched":[1,2]}}""")))
        assertTrue(isAhead(a, parseHistory("""{"a":{"pos":2,"updated":9,"watched":[2]}}""")))
        assertFalse(isAhead(a, parseHistory("""{"a":{"deleted":true,"updated":9}}""")))
        assertTrue(isAhead(a, emptyMap()))
    }

    @Test fun rateLimitMessageNamesResetTimeInGivenZone() {
        val zone = java.time.ZoneId.of("Asia/Bangkok")
        val m = GistSync.rateLimitMessage(403, "0", "1796800800", zone) // 2026-12-09 07:20 UTC = 14:20 +07
        assertEquals("GitHub จำกัดการซิงก์ 100 ครั้ง/ชม. จะซิงก์ต่อเองเวลา 14:20", m)
        assertEquals("GitHub จำกัดการซิงก์ 100 ครั้ง/ชม.", GistSync.rateLimitMessage(429, "0", null, zone))
        assertEquals(null, GistSync.rateLimitMessage(403, "42", "1796800800", zone))
        assertEquals(null, GistSync.rateLimitMessage(500, "0", null, zone))
    }
}
