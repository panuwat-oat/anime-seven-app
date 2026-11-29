package local.animeseven.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

sealed interface SyncState {
    data object Off : SyncState
    /** lastSyncMs = 0 when never synced in this process. */
    data class Idle(val lastSyncMs: Long) : SyncState
    data object Syncing : SyncState
    data class Error(val message: String) : SyncState
}

data class ConnectResult(val found: Boolean, val seriesCount: Int, val lastUpdatedMs: Long)

class GistSyncException(message: String) : Exception(message)

/** GitHub secret-gist sync, port of syncPull/syncPush/saveSyncToken/schedulePush from the userscript. */
class GistSync(
    private val store: HistoryStore,
    private val secrets: SecretStore,
    private val okHttp: OkHttpClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val mutex = Mutex()
    private var timer: Job? = null
    private var lastSync = 0L

    private val _state = MutableStateFlow<SyncState>(
        if (secrets.token != null && secrets.gistId != null) SyncState.Idle(0) else SyncState.Off,
    )
    val state: StateFlow<SyncState> = _state.asStateFlow()

    init {
        store.onChange = { now -> schedulePush(now) }
    }

    /** Save token, find (or create) the gist, then pull+push. */
    suspend fun connect(token: String): ConnectResult {
        val t = token.trim()
        if (t.isEmpty()) {
            disconnect()
            return ConnectResult(false, 0, 0)
        }
        return mutex.withLock {
            tracked {
                secrets.token = t
                secrets.gistId = null
                val list = gh("GET", "/gists?per_page=100") as? JsonArray ?: JsonArray(emptyList())
                val existing = list.firstOrNull { ((it as? JsonObject)?.get("files") as? JsonObject)?.containsKey(GIST_FILE) == true }
                val gist = (existing ?: gh(
                    "POST", "/gists",
                    JsonObject(
                        mapOf(
                            "description" to JsonPrimitive(DESCRIPTION),
                            "public" to JsonPrimitive(false),
                            "files" to fileBody(),
                        ),
                    ),
                )) as JsonObject
                secrets.gistId = (gist["id"] as? JsonPrimitive)?.contentOrNull
                    ?: throw GistSyncException("GitHub response has no gist id")
                pushLocked()
                val live = store.history.value.values.filter { !it.deleted }
                ConnectResult(existing != null, live.size, live.maxOfOrNull { it.updated } ?: 0L)
            }
        }
    }

    fun disconnect() {
        timer?.cancel()
        timer = null
        secrets.clear()
        _state.value = SyncState.Off
    }

    suspend fun pull() {
        if (secrets.gistId == null) return
        mutex.withLock { tracked { pullLocked() } }
    }

    /** Pull first (don't clobber another device), then PATCH the merged history. */
    suspend fun push() {
        if (secrets.gistId == null) return
        mutex.withLock { tracked { pushLocked() } }
    }

    /** Throttled push (30 s) while watching; [now] = immediately (episode end / delete / skip change). */
    fun schedulePush(now: Boolean) {
        if (secrets.gistId == null) return
        synchronized(this) {
            if (now) timer?.cancel() else if (timer?.isActive == true) return
            timer = scope.launch {
                if (!now) delay(THROTTLE_MS)
                synchronized(this@GistSync) { timer = null }
                try {
                    push()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // already reflected in state as Error; next change retries
                }
            }
        }
    }

    // ---- internals (call with mutex held) ----

    private suspend fun pullLocked() {
        val id = secrets.gistId ?: return
        val gist = gh("GET", "/gists/$id") as? JsonObject ?: return
        val f = (gist["files"] as? JsonObject)?.get(GIST_FILE) as? JsonObject ?: return
        var content = (f["content"] as? JsonPrimitive)?.contentOrNull
        if ((f["truncated"] as? JsonPrimitive)?.booleanOrNull == true) {
            val raw = (f["raw_url"] as? JsonPrimitive)?.contentOrNull
            if (raw != null) content = fetchRaw(raw)
        }
        if (content.isNullOrEmpty()) return
        val remote = try {
            parseHistory(content)
        } catch (e: Exception) {
            throw GistSyncException("Gist content is not valid JSON")
        }
        store.replaceAll(mergeHist(store.history.value, remote))
    }

    private suspend fun pushLocked() {
        pullLocked()
        val id = secrets.gistId ?: return
        gh("PATCH", "/gists/$id", JsonObject(mapOf("files" to fileBody())))
    }

    private fun fileBody(): JsonObject = JsonObject(
        mapOf(GIST_FILE to JsonObject(mapOf("content" to JsonPrimitive(historyToString(store.history.value))))),
    )

    private suspend fun <T> tracked(block: suspend () -> T): T {
        _state.value = SyncState.Syncing
        try {
            val r = block()
            lastSync = System.currentTimeMillis()
            _state.value = SyncState.Idle(lastSync)
            return r
        } catch (e: CancellationException) {
            _state.value = if (secrets.gistId != null) SyncState.Idle(lastSync) else SyncState.Off
            throw e
        } catch (e: Exception) {
            _state.value = SyncState.Error(e.message ?: e.javaClass.simpleName)
            throw e
        }
    }

    private suspend fun gh(method: String, path: String, body: JsonElement? = null): JsonElement {
        val token = secrets.token ?: throw GistSyncException("No GitHub token")
        val req = Request.Builder()
            .url(API + path)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .method(method, body?.let { it.toString().toRequestBody(JSON_TYPE) })
            .build()
        return execute(req)
    }

    /** raw_url of a truncated file: public-by-URL, fetched without the Authorization header. */
    private suspend fun fetchRaw(url: String): String = withContext(Dispatchers.IO) {
        try {
            okHttp.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw GistSyncException("GitHub raw ${resp.code}")
                resp.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw GistSyncException("เน็ตต่อ GitHub ไม่ได้")
        }
    }

    private suspend fun execute(req: Request): JsonElement = withContext(Dispatchers.IO) {
        try {
            okHttp.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = try {
                        ((Json.parseToJsonElement(text) as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
                    } catch (_: Exception) {
                        null
                    }
                    throw GistSyncException("GitHub ${resp.code}" + (msg?.let { ": $it" } ?: ""))
                }
                if (text.isEmpty()) JsonObject(emptyMap()) else Json.parseToJsonElement(text)
            }
        } catch (e: IOException) {
            throw GistSyncException("เน็ตต่อ GitHub ไม่ได้")
        }
    }

    private companion object {
        const val API = "https://api.github.com"
        const val GIST_FILE = "anime-seven-history.json"
        const val DESCRIPTION = "anime-seven-helper history"
        const val THROTTLE_MS = 30_000L
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
