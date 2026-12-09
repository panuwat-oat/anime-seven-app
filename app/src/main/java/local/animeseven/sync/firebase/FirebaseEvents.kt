package local.animeseven.sync.firebase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import local.animeseven.stats.EventLog
import local.animeseven.stats.StatsEvent
import local.animeseven.stats.StatsStore
import local.animeseven.sync.EventsSync

/** The raw event log over Firebase RTDB REST: one child per event id under /users/{uid}/events. Errors never reach playback. */
class FirebaseEvents(
    private val store: StatsStore,
    private val auth: FirebaseAuth,
    private val api: RestApi,
    private val dbUrl: String,
    private val scope: CoroutineScope,
    private val throttleMs: Long = THROTTLE_MS,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val clock: () -> Long = System::currentTimeMillis,
) : EventsSync {
    private val mutex = Mutex()
    private var timer: Job? = null

    /** Event ids the server holds as far as we know (last GET + our own PATCHes), for [knownUid]. Null = never read. Keeps pushes from re-downloading the whole log (Spark quota). */
    private var knownIds: MutableSet<String>? = null
    private var knownUid: String? = null
    private var lastPullAt = 0L

    @Volatile
    var lastError: String? = null
        private set

    override suspend fun pull(): Boolean = mutex.withLock { guarded { pullLocked(); true } } ?: false

    /** App-start pull: skipped when the last successful pull is under [FRESH_MS] old. */
    override suspend fun pullIfStale(): Boolean {
        if (lastPullAt != 0L && clock() - lastPullAt < FRESH_MS) return true
        return pull()
    }

    override suspend fun push(): Boolean = mutex.withLock { guarded { pushLocked(); true } } ?: false

    /** Migration: send every local event the server lacks. */
    suspend fun pushAll() {
        if (auth.uid == null) return
        mutex.withLock {
            val remote = pullLocked()
            send(store.allEvents().filter { it.id !in remote }, emptyList())
        }
    }

    override fun schedulePush(now: Boolean) {
        if (auth.uid == null) return
        synchronized(this) {
            if (now) timer?.cancel() else if (timer?.isActive == true) return
            timer = scope.launch {
                if (!now) sleep(throttleMs)
                synchronized(this@FirebaseEvents) { timer = null }
                try {
                    push()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        if (auth.uid == null) null else block().also { lastError = null }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        lastError = e.message ?: e.javaClass.simpleName
        null
    }

    /** GETs the server's events, merges them in, and returns what the server holds (id -> t). */
    private suspend fun pullLocked(): Map<String, Long> {
        val r = rtdb("GET", null)
        if (r.code != 200) throw FirebaseSyncException("Firebase ${r.code}")
        val el: JsonElement = try { Json.parseToJsonElement(r.body) } catch (_: Exception) { JsonNull }
        val remote = (el as? JsonObject)?.entries.orEmpty()
            .mapNotNull { (_, v) -> (v as? JsonObject)?.let { EventLog.parseLine(it.toString()) } }
        store.merge(remote)
        knownIds = remote.mapTo(HashSet()) { it.id }
        knownUid = auth.uid
        lastPullAt = clock()
        return remote.associate { it.id to it.t }
    }

    private suspend fun pushLocked() {
        val snap = store.dirtySnapshot()
        val clearT = store.pendingClearT()
        if (snap.isEmpty() && clearT == null) return
        val known = knownIds?.takeIf { knownUid == auth.uid && clearT == null }
        val remote = if (known == null) pullLocked() else null
        val have = known ?: knownIds!!
        val clearMonth = clearT?.let { EventLog.monthOf(it) }
        val mine = (snap.keys + listOfNotNull(clearMonth)).flatMap { EventLog.parseJsonl(store.monthContent(it)) }
        val stale = if (clearT == null || remote == null) emptyList() else remote.filter { it.value < clearT }.keys.toList()
        val add = mine.filter { it.id !in have }
        send(add, stale)
        knownIds?.let { k -> k.addAll(add.map { it.id }); k.removeAll(stale.toSet()) }
        store.markPushed(snap)
        if (clearT != null) store.clearPendingClear()
    }

    private suspend fun send(add: List<StatsEvent>, delete: List<String>) {
        if (add.isEmpty() && delete.isEmpty()) return
        val body = LinkedHashMap<String, JsonElement>()
        for (id in delete) body[encodeSlugKey(id)] = JsonNull
        for (e in add) body[encodeSlugKey(e.id)] = e.json
        val r = rtdb("PATCH", JsonObject(body).toString())
        if (r.code !in 200..299) throw FirebaseSyncException("Firebase ${r.code}")
    }

    /** One RTDB call; an expired token (not a rules denial) is refreshed and the call repeated once. */
    private suspend fun rtdb(method: String, body: String?): RestResponse {
        var r = api.send(method, url(auth.idToken()), body)
        if (r.code == 401 && r.body.contains("expired", ignoreCase = true)) r = api.send(method, url(auth.idToken(forceRefresh = true)), body)
        return r
    }

    private fun url(token: String) = FirebaseUrls.rtdb(dbUrl, "users/${auth.uid}/events", token)

    companion object {
        private const val THROTTLE_MS = 60_000L
        private const val FRESH_MS = 10 * 60_000L
    }
}
