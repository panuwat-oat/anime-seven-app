package local.animeseven.sync.firebase

import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SseTest {
    @Test fun sse_parsesAllEventKinds() {
        val lines = listOf(
            "event: put", """data: {"path":"/","data":{"s1":{"ep":1}}}""", "",
            "event: keep-alive", "data: null", "",
            "event: patch", """data: {"path":"/","data":{"s1":{"ep":2},"s2":{"ep":5}}}""", "",
            "event: cancel", "data: null", "",
            "event: auth_revoked", """data: "credential is no longer valid"""", "",
        )
        val ev = parseSse(lines.asSequence()).toList()
        assertEquals(listOf("put", "keep-alive", "patch", "cancel", "auth_revoked"), ev.map { it.event })
        val put = parseRtdbData(ev[0].data)
        assertEquals("/", put.path)
        assertTrue((put.data as JsonObject).containsKey("s1"))
        assertEquals(2, (parseRtdbData(ev[2].data).data as JsonObject).size)
        assertEquals(JsonNull, parseRtdbData("""{"path":"/s1","data":null}""").data)
    }

    // OkHttp with a canned-response interceptor: no network, but the real OkHttpRestApi code runs.
    private fun fake(code: Int, body: String) = OkHttpRestApi(
        OkHttpClient.Builder().addInterceptor(Interceptor { c ->
            Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(code).message("x")
                .body(body.toResponseBody("text/event-stream".toMediaType())).build()
        }).build(),
    )

    @Test fun rest_sendReturnsNon2xxBody() = runBlocking {
        val r = fake(401, "{\"error\":\"Permission denied\"}").send("PATCH", "http://x/a.json", "{}")
        assertEquals(401, r.code)
        assertTrue(r.body.contains("Permission denied"))
    }

    @Test fun rest_streamEmitsEvents() = runBlocking {
        val ev = fake(200, "event: put\ndata: {\"path\":\"/\",\"data\":null}\n\nevent: keep-alive\ndata: null\n\n").stream("http://x/a.json").toList()
        assertEquals(listOf("put", "keep-alive"), ev.map { it.event })
    }

    @Test fun rest_streamSlowCollectorDropsNothing() = runBlocking {
        val body = (1..300).joinToString("") { "event: put\ndata: {\"path\":\"/\",\"data\":$it}\n\n" }
        val got = mutableListOf<String>()
        fake(200, body).stream("http://x/a.json").collect { Thread.sleep(1); got += it.data }
        assertEquals(300, got.size)
    }

    @Test fun rest_streamNon200Throws() = runBlocking {
        try {
            fake(401, "denied").stream("http://x/a.json").toList()
            fail("expected RestHttpException")
        } catch (e: RestHttpException) {
            assertEquals(401, e.code)
            assertEquals("denied", e.body)
        }
    }
}
