package local.animeseven.sync.firebase

import android.content.SharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import local.animeseven.sync.SecretStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy

class FirebaseAuthTest {
    private val cfg = FirebaseConfig("p", "KEY", "https://db", "web", "tv", "SECRET")

    /** Writable in-memory SharedPreferences (string values only). */
    private fun prefs(): SharedPreferences {
        val m = mutableMapOf<String, String>()
        val editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { p, method, a ->
            when (method.name) {
                "putString" -> { m[a[0] as String] = a[1] as String; p }
                "remove" -> { m.remove(a[0] as String); p }
                "clear" -> { m.clear(); p }
                else -> null
            }
        }
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, a ->
            when (method.name) {
                "getString" -> m[a[0] as String] ?: a[1]
                "edit" -> editor
                else -> error("unexpected ${method.name}")
            }
        } as SharedPreferences
    }

    private class Req(val url: String, val body: String?)

    private class Fake(val handler: (Req) -> RestResponse) : RestApi {
        val reqs = mutableListOf<Req>()
        override suspend fun send(method: String, url: String, body: String?, contentType: String): RestResponse {
            val r = Req(url, body); reqs += r; return handler(r)
        }
        override fun stream(url: String): Flow<SseEvent> = error("unused")
    }

    private val deviceBody = """{"device_code":"dc","user_code":"UC","verification_url":"https://g.co/device","interval":5,"expires_in":1800}"""

    private fun auth(api: RestApi, secrets: SecretStore = SecretStore(prefs()), sleeps: MutableList<Long> = mutableListOf(), now: () -> Long = { 0L }) =
        FirebaseAuth(api, cfg, secrets, now) { sleeps += it }

    @Test fun deviceFlow_pollsUntilToken() = runBlocking {
        var polls = 0
        val api = Fake { r ->
            if (r.url.endsWith("/device/code")) RestResponse(200, deviceBody)
            else if (++polls <= 2) RestResponse(428, """{"error":"authorization_pending"}""")
            else RestResponse(200, """{"id_token":"g"}""")
        }
        val a = auth(api)
        val code = a.startDeviceFlow()
        assertEquals("UC", code.userCode)
        assertEquals("g", a.awaitDeviceFlow(code))
        val tokenReqs = api.reqs.filter { it.url.endsWith("/token") }
        assertEquals(3, tokenReqs.size)
        assertTrue(tokenReqs[0].body!!.contains("client_secret=SECRET"))
    }

    @Test fun deviceFlow_slowDownAddsFive() = runBlocking {
        var polls = 0
        val api = Fake { if (++polls == 1) RestResponse(403, """{"error":"slow_down"}""") else RestResponse(200, """{"id_token":"g"}""") }
        val sleeps = mutableListOf<Long>()
        val a = auth(api, sleeps = sleeps)
        a.awaitDeviceFlow(DeviceCode("u", "v", "dc", 5, Long.MAX_VALUE))
        assertEquals(listOf(5000L, 10000L), sleeps)
    }

    @Test fun deviceFlow_ioExceptionRetries() = runBlocking {
        var polls = 0
        val api = object : RestApi {
            override suspend fun send(method: String, url: String, body: String?, contentType: String): RestResponse {
                if (++polls == 1) throw IOException("timeout")
                return RestResponse(200, """{"id_token":"g"}""")
            }
            override fun stream(url: String): Flow<SseEvent> = error("unused")
        }
        assertEquals("g", auth(api).awaitDeviceFlow(DeviceCode("u", "v", "dc", 5, Long.MAX_VALUE)))
        assertEquals(2, polls)
    }

    @Test fun deviceFlow_expiredAndDenied() = runBlocking {
        fun err(e: String) = Fake { RestResponse(400, """{"error":"$e"}""") }
        val far = DeviceCode("u", "v", "dc", 5, Long.MAX_VALUE)
        for ((e, msg) in listOf("expired_token" to "รหัสหมดอายุ", "access_denied" to "ยกเลิกแล้ว")) {
            try { auth(err(e)).awaitDeviceFlow(far); fail() } catch (x: AuthException) { assertEquals(msg, x.message) }
        }
        try { auth(err("x")).awaitDeviceFlow(DeviceCode("u", "v", "dc", 5, -1)); fail() } catch (x: AuthException) { assertEquals("รหัสหมดอายุ", x.message) }
    }

    @Test fun signIn_storesRefreshAndUid() = runBlocking {
        val secrets = SecretStore(prefs())
        val api = Fake { RestResponse(200, """{"localId":"u1","refreshToken":"r1","email":"a@b.c","idToken":"fb","expiresIn":"3600"}""") }
        val a = auth(api, secrets)
        assertEquals("u1", a.signInWithGoogleIdToken("g"))
        val body = api.reqs.single().body!!
        assertTrue(body.contains(""""postBody":"id_token=g&providerId=google.com""""))
        assertTrue(body.contains(""""returnSecureToken":true"""))
        assertEquals("u1", secrets.fbUid); assertEquals("r1", secrets.fbRefreshToken); assertEquals("a@b.c", secrets.fbEmail)
        assertEquals("u1", a.uid); assertEquals("a@b.c", a.email); assertTrue(a.signedIn)
        assertEquals("fb", a.idToken()) // cached from sign-in, no refresh call
        assertEquals(1, api.reqs.size)
    }

    @Test fun idToken_refreshesWhenStale() = runBlocking {
        var t = 0L
        val secrets = SecretStore(prefs())
        val api = Fake { r ->
            if (r.url.contains("accounts:signInWithIdp")) RestResponse(200, """{"localId":"u1","refreshToken":"r1","idToken":"fb1","expiresIn":"3600"}""")
            else RestResponse(200, """{"id_token":"fb2","refresh_token":"r2","expires_in":"3600"}""")
        }
        val a = auth(api, secrets, now = { t })
        a.signInWithGoogleIdToken("g")
        t = 3600_000L - 5 * 60_000L - 1
        assertEquals("fb1", a.idToken())
        t += 2
        assertEquals("fb2", a.idToken())
        val r = api.reqs.last()
        assertTrue(r.url.startsWith("https://securetoken.googleapis.com/v1/token?key=KEY"))
        assertTrue(r.body!!.contains("grant_type=refresh_token") && r.body.contains("refresh_token=r1"))
        assertEquals("r2", secrets.fbRefreshToken)
    }

    @Test fun refresh_revokedTokenSignsOut() = runBlocking {
        for (m in listOf("TOKEN_EXPIRED", "USER_NOT_FOUND", "INVALID_REFRESH_TOKEN")) {
            val secrets = SecretStore(prefs()).apply { fbRefreshToken = "r"; fbUid = "u1" }
            val a = auth(Fake { RestResponse(400, """{"error":{"message":"$m"}}""") }, secrets)
            try { a.idToken(); fail() } catch (e: AuthException) { assertTrue(e.revoked) }
            assertNull(secrets.fbRefreshToken)
            assertEquals("u1", secrets.fbUid)
            assertTrue(a.signedIn)
        }
    }

    @Test fun refresh_transientErrorKeepsToken() = runBlocking {
        val secrets = SecretStore(prefs()).apply { fbRefreshToken = "r"; fbUid = "u1" }
        try { auth(Fake { RestResponse(503, "oops") }, secrets).idToken(); fail() } catch (e: AuthException) { assertTrue(!e.revoked) }
        assertEquals("r", secrets.fbRefreshToken)
    }

    @Test fun signOut_clearsFirebaseOnly() {
        val secrets = SecretStore(prefs()).apply { fbRefreshToken = "r"; fbUid = "u"; fbEmail = "e"; token = "t"; gistId = "g" }
        auth(Fake { error("unused") }, secrets).signOut()
        assertNull(secrets.fbUid); assertNull(secrets.fbRefreshToken); assertNull(secrets.fbEmail)
        assertEquals("t", secrets.token)
        secrets.clearGist()
        assertNull(secrets.token); assertNull(secrets.gistId)
    }
}
