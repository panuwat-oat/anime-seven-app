package local.animeseven.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import local.animeseven.stats.EVENTS_README
import local.animeseven.stats.EventLog
import local.animeseven.stats.StatsStore

/** What the app needs from an event-log sync, whichever backend it is. */
interface EventsSync {
    suspend fun pull(): Boolean

    /** Pull for app start; backends may skip it when the data is fresh. */
    suspend fun pullIfStale(): Boolean = pull()
    suspend fun push(): Boolean
    fun schedulePush(now: Boolean)
}

/**
 * Sync of the raw event log through its own secret gist (spec §3), separate from the history gist: its own
 * mutex, its own gist id, the same GitHub token. No token = events stay local. Errors never propagate to
 * playback; [lastError] holds the latest one and the next trigger retries.
 */
class EventSync(
    private val store: StatsStore,
    private val api: GitHubApi,
    private val token: () -> String?,
    private val gistId: () -> String?,
    private val setGistId: (String?) -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val pushDelayMs: Long = PUSH_DELAY_MS,
) : EventsSync {
    private val mutex = Mutex()
    private var timer: Job? = null

    @Volatile
    var lastError: String? = null
        private set

    /** The events gist id, null until it is found or created (shown in the "copy command for Claude" text). */
    val eventsGistId: String? get() = gistId()

    /** App start / resume: bring other devices' events in. */
    override suspend fun pull(): Boolean = mutex.withLock { guarded { pullLocked(); true } } ?: false

    /** Pull first, then PATCH every dirty month (and apply a clear issued here to the remote files). */
    override suspend fun push(): Boolean = mutex.withLock { guarded { pushLocked(); true } } ?: false

    /** [now] = right away (stop / background / config / clear / genre_set); else after 5 minutes when something is dirty. */
    override fun schedulePush(now: Boolean) {
        if (token() == null) return
        synchronized(this) {
            if (now) timer?.cancel() else if (timer?.isActive == true) return
            timer = scope.launch {
                if (!now) delay(pushDelayMs)
                synchronized(this@EventSync) { timer = null }
                try {
                    push()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }

    // ---- internals (mutex held)

    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        val r = block()
        lastError = null
        r
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        lastError = e.message ?: e.javaClass.simpleName
        null
    }

    /** Pulls the changed month files; returns the remote file names (null when there is no gist / token). */
    private suspend fun pullLocked(): Set<String>? {
        val id = ensureGist() ?: return null
        val gist = try {
            api.call("GET", "/gists/$id") as? JsonObject ?: return null
        } catch (e: GitHubHttpException) {
            if (e.code == 404) setGistId(null) // gist deleted: a new one is found / created on the next trigger
            throw e
        }
        val files = gist["files"] as? JsonObject ?: return emptySet()
        val names = HashSet<String>()
        for ((name, f) in files) {
            if (!FILE_RE.matches(name)) continue
            names.add(name)
            val o = f as? JsonObject ?: continue
            val size = (o["size"] as? JsonPrimitive)?.longOrNull
            if (size != null && size == store.remoteSize(name)) continue
            var content = (o["content"] as? JsonPrimitive)?.contentOrNull
            if ((o["truncated"] as? JsonPrimitive)?.booleanOrNull == true) {
                (o["raw_url"] as? JsonPrimitive)?.contentOrNull?.let { content = api.raw(it) }
            }
            store.merge(EventLog.parseJsonl(content.orEmpty()))
            store.setRemoteSize(name, size)
        }
        return names
    }

    private suspend fun pushLocked() {
        val snap = store.dirtySnapshot()
        val clearT = store.pendingClearT()
        if (snap.isEmpty() && clearT == null) return
        val remoteNames = pullLocked() ?: return
        val id = gistId() ?: return
        val clearMonth = clearT?.let { EventLog.monthOf(it) }
        val files = LinkedHashMap<String, JsonElement>()
        val sizes = HashMap<String, Long?>()
        if (clearMonth != null) {
            for (name in remoteNames) {
                val m = FILE_RE.find(name)?.groupValues?.get(1) ?: continue
                if (m < clearMonth) { files[name] = JsonNull; sizes[name] = null }
            }
        }
        for (m in snap.keys + listOfNotNull(clearMonth)) {
            val name = fileName(m)
            val content = store.monthContent(m)
            if (content.isEmpty()) {
                if (name in remoteNames) { files[name] = JsonNull; sizes[name] = null }
            } else {
                files[name] = JsonObject(mapOf("content" to JsonPrimitive(content)))
                sizes[name] = content.toByteArray(Charsets.UTF_8).size.toLong()
            }
        }
        if (files.isNotEmpty()) api.call("PATCH", "/gists/$id", JsonObject(mapOf("files" to JsonObject(files))))
        for ((n, s) in sizes) store.setRemoteSize(n, s)
        store.markPushed(snap)
        if (clearT != null) store.clearPendingClear()
    }

    /** The gist id on file, else the gist that holds the README, else a new secret gist. Null without a token. */
    private suspend fun ensureGist(): String? {
        gistId()?.let { return it }
        if (token() == null) return null
        val list = api.call("GET", "/gists?per_page=100") as? JsonArray ?: JsonArray(emptyList())
        val found = list.firstOrNull { ((it as? JsonObject)?.get("files") as? JsonObject)?.containsKey(README) == true } as? JsonObject
        val gist = found ?: run {
            val month = EventLog.monthOf(System.currentTimeMillis())
            val first = store.monthContent(month)
            val files = LinkedHashMap<String, JsonElement>()
            files[README] = JsonObject(mapOf("content" to JsonPrimitive(EVENTS_README)))
            if (first.isNotEmpty()) files[fileName(month)] = JsonObject(mapOf("content" to JsonPrimitive(first)))
            api.call(
                "POST", "/gists",
                JsonObject(
                    mapOf(
                        "description" to JsonPrimitive(DESCRIPTION),
                        "public" to JsonPrimitive(false),
                        "files" to JsonObject(files),
                    ),
                ),
            ) as? JsonObject
        }
        val id = (gist?.get("id") as? JsonPrimitive)?.contentOrNull ?: throw GitHubHttpException(0, "GitHub response has no gist id")
        setGistId(id)
        return id
    }

    companion object {
        const val README = "anime-seven-events-README.md"
        const val DESCRIPTION = "anime-seven-helper events"
        const val PUSH_DELAY_MS = 5 * 60_000L
        private val FILE_RE = Regex("""anime-seven-events-(\d{4}-\d{2})\.jsonl""")
        fun fileName(month: String) = "anime-seven-events-$month.jsonl"
    }
}
