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
import java.util.concurrent.TimeUnit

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
    private val throttleMs: Long = THROTTLE_MS,
) {
    /** What the gist held at the last GET, to answer a 304. */
    private class Seen(val id: String, val etag: String, val remote: Map<String, Record>)

    private val mutex = Mutex()
    private var timer: Job? = null
    private var seen: Seen? = null

    /** Failed pulls / pushes in a row. Apart, because a gist that can be read but not written must not look healthy. */
    @Volatile
    private var pullFails = 0

    @Volatile
    private var pushFails = 0
    private val failures get() = pullFails + pushFails

    /** A stuck request holds the mutex, so give up well before the shared client's 40 s. */
    private val http = okHttp.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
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
            val before = _state.value
            val oldToken = secrets.token
            val oldGist = secrets.gistId
            _state.value = SyncState.Syncing
            try {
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
                pullFails = 0
                pushFails = 0
                lastSync = System.currentTimeMillis()
                _state.value = SyncState.Idle(lastSync)
                val live = store.history.value.values.filter { !it.deleted }
                ConnectResult(existing != null, live.size, live.maxOfOrNull { it.updated } ?: 0L)
            } catch (e: Throwable) {
                // the connect sheet shows the error; whatever was connected before stays connected
                if (oldToken != null && oldGist != null) {
                    secrets.token = oldToken
                    secrets.gistId = oldGist
                    _state.value = before
                } else {
                    secrets.clearGist()
                    _state.value = SyncState.Off
                }
                throw e
            }
        }
    }

    fun disconnect() {
        timer?.cancel()
        timer = null
        secrets.clearGist()
        pullFails = 0
        pushFails = 0
        _state.value = SyncState.Off
    }

    /** Background pull: no "syncing" flicker, errors shown only when they persist. */
    suspend fun pull() {
        if (secrets.gistId == null) return
        val remote = mutex.withLock { tracked(quiet = true, push = false) { pullLocked() } }
        // GitHub answers again: send what failed to go out
        if (pushFails > 0) return schedulePush(true)
        // self-heal: the app was killed before a push, or another device overwrote ours
        if (remote != null && isAhead(store.history.value, remote)) schedulePush(false)
    }

    /** Poll for other devices' progress until cancelled (run while the app is on screen). Starts with a pull. */
    suspend fun pollLoop() {
        // a failure from while the app was in the background says nothing about now
        pullFails = 0
        pushFails = 0
        if (_state.value is SyncState.Error) _state.value = if (secrets.gistId != null) SyncState.Idle(lastSync) else SyncState.Off
        while (true) {
            try {
                pull()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // counted in failures -> longer wait
            }
            delay(backoff(POLL_MS))
        }
    }

    /** [base]; a quick second try after the first failure, then doubled per failure up to [BACKOFF_MAX_MS]. */
    private fun backoff(base: Long): Long = when (val n = failures) {
        0 -> base
        1 -> minOf(base, QUICK_RETRY_MS)
        else -> (base shl (n - 1).coerceAtMost(5)).coerceAtMost(maxOf(base, BACKOFF_MAX_MS))
    }

    /** Pull first (don't clobber another device), then PATCH the merged history. */
    suspend fun push() = push(quiet = true)

    /** The user asked for it: pull + push, with "syncing" and any error shown at once. */
    suspend fun syncNow() = push(quiet = false)

    private suspend fun push(quiet: Boolean) {
        if (secrets.gistId == null) return
        mutex.withLock { tracked(quiet, push = true) { pushLocked() } }
    }

    /** Throttled push (60 s, longer while GitHub fails) while watching; [now] = immediately (episode end / delete / skip change). */
    fun schedulePush(now: Boolean) {
        if (secrets.gistId == null) return
        synchronized(this) {
            if (now) timer?.cancel() else if (timer?.isActive == true) return
            timer = scope.launch {
                if (!now) delay(backoff(throttleMs))
                synchronized(this@GistSync) { timer = null }
                try {
                    push()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    schedulePush(false) // keep trying, even when nothing else changes
                }
            }
        }
    }

    // ---- internals (call with mutex held) ----

    /** Fetch + merge into the store (no push). Returns what the gist held, null when it held nothing. */
    private suspend fun pullLocked(): Map<String, Record>? {
        val id = secrets.gistId ?: return null
        val known = seen?.takeIf { it.id == id }
        var etag: String? = null
        val gist = gh("GET", "/gists/$id", ifNoneMatch = known?.etag) { etag = it }
        if (gist == null) { // 304: unchanged
            known?.let { store.mergeRemote(it.remote) }
            return known?.remote
        }
        val f = ((gist as? JsonObject)?.get("files") as? JsonObject)?.get(GIST_FILE) as? JsonObject ?: return null
        var content = (f["content"] as? JsonPrimitive)?.contentOrNull
        if ((f["truncated"] as? JsonPrimitive)?.booleanOrNull == true) {
            val raw = (f["raw_url"] as? JsonPrimitive)?.contentOrNull
            if (raw != null) content = fetchRaw(raw)
        }
        if (content.isNullOrEmpty()) return null
        val remote = try {
            parseHistory(content)
        } catch (e: Exception) {
            throw GistSyncException("Gist content is not valid JSON")
        }
        store.mergeRemote(remote)
        seen = etag?.let { Seen(id, it, remote) }
        return remote
    }

    private suspend fun pushLocked() {
        val remote = pullLocked()
        val id = secrets.gistId ?: return
        if (remote == store.history.value) return // the gist already holds exactly this: no revision
        gh("PATCH", "/gists/$id", JsonObject(mapOf("files" to fileBody())))
    }

    private fun fileBody(): JsonObject = JsonObject(
        mapOf(GIST_FILE to JsonObject(mapOf("content" to JsonPrimitive(historyToString(store.history.value))))),
    )

    private suspend fun <T> tracked(quiet: Boolean, push: Boolean, block: suspend () -> T): T {
        val before = _state.value
        if (!quiet) _state.value = SyncState.Syncing
        try {
            val r = block()
            pullFails = 0
            if (push) pushFails = 0
            if (pushFails >= SHOW_ERROR_AFTER && secrets.gistId != null) return r // readable, still not writable
            lastSync = System.currentTimeMillis()
            _state.value = if (secrets.gistId != null) SyncState.Idle(lastSync) else SyncState.Off // disconnected meanwhile
            return r
        } catch (e: CancellationException) {
            _state.value = if (secrets.gistId == null) SyncState.Off else if (quiet || before is SyncState.Error) before else SyncState.Idle(lastSync)
            throw e
        } catch (e: Exception) {
            if (push) pushFails++ else pullFails++
            if (quiet && secrets.gistId == null) _state.value = SyncState.Off
            else if (!quiet || failures >= SHOW_ERROR_AFTER) _state.value = SyncState.Error(e.message ?: e.javaClass.simpleName)
            throw e
        }
    }

    /** Null only for a 304 answer to [ifNoneMatch]. */
    private suspend fun gh(
        method: String,
        path: String,
        body: JsonElement? = null,
        ifNoneMatch: String? = null,
        onEtag: (String?) -> Unit = {},
    ): JsonElement? {
        val token = secrets.token ?: throw GistSyncException("No GitHub token")
        val req = Request.Builder()
            .url(API + path)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .apply {
                if (method == "GET") header("Cache-Control", "no-cache")
                if (ifNoneMatch != null) header("If-None-Match", ifNoneMatch)
            }
            .method(method, body?.let { it.toString().toRequestBody(JSON_TYPE) })
            .build()
        return execute(req, onEtag)
    }

    /** raw_url of a truncated file: public-by-URL, fetched without the Authorization header. */
    private suspend fun fetchRaw(url: String): String = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw GistSyncException("GitHub raw ${resp.code}")
                resp.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw GistSyncException(NO_NETWORK)
        }
    }

    private suspend fun execute(req: Request, onEtag: (String?) -> Unit): JsonElement? = withContext(Dispatchers.IO) {
        try {
            http.newCall(req).execute().use { resp ->
                if (resp.code == 304) return@use null
                onEtag(resp.header("ETag"))
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    rateLimitMessage(resp.code, resp.header("x-ratelimit-remaining"), resp.header("x-ratelimit-reset"), java.time.ZoneId.systemDefault())
                        ?.let { throw GistSyncException(it) }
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
            throw GistSyncException(NO_NETWORK)
        }
    }

    companion object {
        const val NO_NETWORK = "เน็ตต่อ GitHub ไม่ได้"
        private const val API = "https://api.github.com"
        private const val GIST_FILE = "anime-seven-history.json"
        private const val DESCRIPTION = "anime-seven-helper history"

        /**
         * 60 s = 60 PATCH/h while watching. GitHub caps gist writes at 100/h per account
         * (X-RateLimit-Resource: gist_update), shared by all devices and the events gist - do not lower it.
         */
        private const val THROTTLE_MS = 60_000L

        /** Thai message when GitHub says the hourly gist-write quota is used up, else null. */
        internal fun rateLimitMessage(code: Int, remaining: String?, reset: String?, zone: java.time.ZoneId): String? {
            if ((code != 403 && code != 429) || remaining != "0") return null
            val at = reset?.toLongOrNull()?.let {
                " จะซิงก์ต่อเองเวลา " + java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                    .format(java.time.Instant.ofEpochSecond(it).atZone(zone))
            }.orEmpty()
            return "GitHub จำกัดการซิงก์ 100 ครั้ง/ชม.$at"
        }

        /** Conditional GET: an unchanged gist costs no rate limit. */
        private const val POLL_MS = 20_000L
        private const val QUICK_RETRY_MS = 5_000L
        private const val BACKOFF_MAX_MS = 60_000L

        /** Background syncs report an error only from this many failures in a row. */
        private const val SHOW_ERROR_AFTER = 2
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
