package local.animeseven.sync.firebase

import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import local.animeseven.sync.SecretStore
import java.io.IOException
import java.net.URLEncoder

data class DeviceCode(val userCode: String, val verificationUrl: String, val deviceCode: String, val intervalSec: Int, val expiresAtMs: Long)

/** Message of the revoked-refresh-token error; SyncAlert and the settings row match on it. */
const val RELOGIN_MESSAGE = "ต้องล็อกอินใหม่"

class AuthException(message: String, val revoked: Boolean = false) : Exception(message)

/** Google device flow -> Google ID token -> Firebase signInWithIdp -> refreshable Firebase ID token. Never logs tokens. */
class FirebaseAuth(
    private val api: RestApi,
    private val cfg: FirebaseConfig,
    private val secrets: SecretStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private var cached: String? = null
    private var cachedExpiry = 0L

    val uid: String? get() = secrets.fbUid
    val email: String? get() = secrets.fbEmail

    /** Stays true after a revoked refresh token (uid kept) so the UI can ask for a new sign-in. */
    val signedIn: Boolean get() = secrets.fbUid != null

    /** Signed in once but the refresh token was revoked: only a new sign-in helps. */
    val needsRelogin: Boolean get() = secrets.fbUid != null && secrets.fbRefreshToken == null

    suspend fun startDeviceFlow(): DeviceCode {
        val r = api.send("POST", "https://oauth2.googleapis.com/device/code", form("client_id" to cfg.tvClientId, "scope" to "openid email profile"), FORM)
        if (r.code != 200) throw AuthException("ขอรหัสไม่สำเร็จ (${r.code})")
        val j = obj(r.body)
        return DeviceCode(
            userCode = j.str("user_code") ?: throw AuthException("ขอรหัสไม่สำเร็จ"),
            verificationUrl = j.str("verification_url") ?: throw AuthException("ขอรหัสไม่สำเร็จ"),
            deviceCode = j.str("device_code") ?: throw AuthException("ขอรหัสไม่สำเร็จ"),
            intervalSec = j.str("interval")?.toIntOrNull() ?: 5,
            expiresAtMs = now() + (j.str("expires_in")?.toLongOrNull() ?: 1800L) * 1000,
        )
    }

    suspend fun awaitDeviceFlow(code: DeviceCode): String {
        var interval = code.intervalSec
        while (true) {
            if (now() > code.expiresAtMs) throw AuthException("รหัสหมดอายุ")
            sleep(interval * 1000L)
            val r = try {
                api.send("POST", "https://oauth2.googleapis.com/token", form(
                    "client_id" to cfg.tvClientId, "client_secret" to cfg.tvClientSecret,
                    "device_code" to code.deviceCode, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                ), FORM)
            } catch (_: IOException) {
                continue // flaky network: try again next round
            }
            if (r.code == 200) return obj(r.body).str("id_token") ?: throw AuthException("ไม่ได้รับ id_token")
            when (val err = obj(r.body).str("error")) {
                "authorization_pending" -> {}
                "slow_down" -> interval += 5
                "expired_token" -> throw AuthException("รหัสหมดอายุ")
                "access_denied" -> throw AuthException("ยกเลิกแล้ว")
                else -> throw AuthException("ล็อกอินไม่สำเร็จ (${err ?: r.code})")
            }
        }
    }

    /** Returns the Firebase uid; stores refresh token, uid and email. */
    suspend fun signInWithGoogleIdToken(idToken: String): String {
        val body = buildJsonObject {
            put("postBody", "id_token=${enc(idToken)}&providerId=google.com")
            put("requestUri", "http://localhost")
            put("returnSecureToken", true)
        }.toString()
        val r = api.send("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=${cfg.apiKey}", body)
        if (r.code != 200) throw AuthException("ล็อกอิน Firebase ไม่สำเร็จ (${errMessage(r.body) ?: r.code})")
        val j = obj(r.body)
        val uid = j.str("localId") ?: throw AuthException("ล็อกอิน Firebase ไม่สำเร็จ")
        secrets.fbRefreshToken = j.str("refreshToken")
        secrets.fbUid = uid
        secrets.fbEmail = j.str("email")
        cache(j.str("idToken"), j.str("expiresIn"))
        return uid
    }

    /** Valid Firebase ID token; refreshed when it has < 5 min left (or [forceRefresh]). IOException propagates. */
    suspend fun idToken(forceRefresh: Boolean = false): String {
        val c = cached
        if (!forceRefresh && c != null && now() < cachedExpiry - REFRESH_MARGIN_MS) return c
        val refresh = secrets.fbRefreshToken ?: throw AuthException(RELOGIN_MESSAGE, revoked = true)
        val r = api.send("POST", "https://securetoken.googleapis.com/v1/token?key=${cfg.apiKey}", form("grant_type" to "refresh_token", "refresh_token" to refresh), FORM)
        if (r.code != 200) {
            val msg = errMessage(r.body)
            if (msg != null && REVOKED.any { msg.startsWith(it) }) {
                secrets.fbRefreshToken = null // keep uid: signedIn stays true so the UI asks for a new sign-in
                cached = null
                throw AuthException(RELOGIN_MESSAGE, revoked = true)
            }
            throw AuthException("ต่ออายุ token ไม่สำเร็จ (${msg ?: r.code})")
        }
        val j = obj(r.body)
        j.str("refresh_token")?.let { secrets.fbRefreshToken = it }
        cache(j.str("id_token"), j.str("expires_in"))
        return cached ?: throw AuthException("ต่ออายุ token ไม่สำเร็จ")
    }

    fun signOut() {
        secrets.clearFirebase()
        cached = null
    }

    private fun cache(token: String?, expiresInSec: String?) {
        cached = token
        cachedExpiry = now() + (expiresInSec?.toLongOrNull() ?: 3600L) * 1000
    }

    private fun obj(body: String): JsonObject = try {
        Json.parseToJsonElement(body).jsonObject
    } catch (_: Exception) {
        JsonObject(emptyMap())
    }

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull

    private fun errMessage(body: String): String? = (obj(body)["error"] as? JsonObject)?.str("message")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun form(vararg kv: Pair<String, String>) = kv.joinToString("&") { "${it.first}=${enc(it.second)}" }

    private companion object {
        const val FORM = "application/x-www-form-urlencoded"
        const val REFRESH_MARGIN_MS = 5 * 60 * 1000L
        val REVOKED = listOf("TOKEN_EXPIRED", "USER_NOT_FOUND", "INVALID_REFRESH_TOKEN", "USER_DISABLED")
    }
}
