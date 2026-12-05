package local.animeseven.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** The GitHub calls the events sync needs; an interface so tests inject a fake and never reach GitHub. */
interface GitHubApi {
    suspend fun call(method: String, path: String, body: JsonElement? = null): JsonElement

    /** `raw_url` of a truncated gist file (fetched without the token). */
    suspend fun raw(url: String): String
}

class GitHubHttpException(val code: Int, message: String) : Exception(message)

/** [GitHubApi] over the app's OkHttp. [token] is read per call and never logged. */
class OkHttpGitHubApi(private val okHttp: OkHttpClient, private val token: () -> String?) : GitHubApi {
    override suspend fun call(method: String, path: String, body: JsonElement?): JsonElement = withContext(Dispatchers.IO) {
        val t = token() ?: throw GitHubHttpException(0, "No GitHub token")
        val req = Request.Builder()
            .url(API + path)
            .header("Authorization", "Bearer $t")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .method(method, body?.let { it.toString().toRequestBody(JSON_TYPE) })
            .build()
        try {
            okHttp.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = try {
                        ((Json.parseToJsonElement(text) as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
                    } catch (_: Exception) {
                        null
                    }
                    throw GitHubHttpException(resp.code, "GitHub ${resp.code}" + (msg?.let { ": $it" } ?: ""))
                }
                if (text.isEmpty()) JsonObject(emptyMap()) else Json.parseToJsonElement(text)
            }
        } catch (e: IOException) {
            throw GitHubHttpException(0, "เน็ตต่อ GitHub ไม่ได้")
        }
    }

    override suspend fun raw(url: String): String = withContext(Dispatchers.IO) {
        try {
            okHttp.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw GitHubHttpException(resp.code, "GitHub raw ${resp.code}")
                resp.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw GitHubHttpException(0, "เน็ตต่อ GitHub ไม่ได้")
        }
    }

    private companion object {
        const val API = "https://api.github.com"
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
