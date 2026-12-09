package local.animeseven.sync.firebase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import local.animeseven.sync.HistorySync
import local.animeseven.sync.HistoryStore
import local.animeseven.sync.Record
import local.animeseven.sync.SyncState
import local.animeseven.sync.isAhead
import java.io.IOException

class FirebaseSyncException(message: String) : Exception(message)

/** History over Firebase RTDB REST: PATCH only the slugs that are ahead of the server, SSE for live changes from other devices. */
class FirebaseSync(
    private val store: HistoryStore,
    private val auth: FirebaseAuth,
    private val api: RestApi,
    private val dbUrl: String,
    private val scope: CoroutineScope,
    private val throttleMs: Long = THROTTLE_MS,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) : HistorySync {
    private val mutex = Mutex()
    private var timer: Job? = null

    /** What the server held as far as we know (last GET, our own PATCHes, live events). Null = never read. */
    @Volatile
    private var known: Map<String, Record>? = null

    @Volatile private var pullFails = 0
    @Volatile private var pushFails = 0
    /** Stream attempts that never delivered data; a successful pull() must not reset it (else a dead stream re-GETs the history every 5 s). */
    @Volatile private var streamFails = 0
    private val failures get() = pullFails + pushFails
    private var lastSync = 0L

    private val _state = MutableStateFlow<SyncState>(if (auth.signedIn) SyncState.Idle(0) else SyncState.Off)
    override val state: StateFlow<SyncState> = _state.asStateFlow()

    override suspend fun pull() {
        if (auth.uid == null) return
        val remote = mutex.withLock { tracked(quiet = true, push = false) { pullLocked() } }
        if (pushFails > 0) return schedulePush(true)
        if (isAhead(store.history.value, remote)) schedulePush(false)
    }

    override suspend fun push() = push(quiet = true)

    override suspend fun syncNow() = push(quiet = false)

    /** Migration: read the server first, then send every slug that is ahead of it. */
    suspend fun pushAll() {
        if (auth.uid == null) return
        mutex.withLock { tracked(quiet = false, push = true) { known = null; pushLocked() } }
    }

    private suspend fun push(quiet: Boolean) {
        if (auth.uid == null) return
        mutex.withLock { tracked(quiet, push = true) { pushLocked() } }
    }

    override fun schedulePush(now: Boolean) {
        if (auth.uid == null) return
        synchronized(this) {
            if (now) timer?.cancel() else if (timer?.isActive == true) return
            timer = scope.launch {
                if (!now) sleep(backoff(throttleMs))
                synchronized(this@FirebaseSync) { timer = null }
                try {
                    push()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: AuthException) {
                    if (!e.revoked) schedulePush(false) // revoked: wait for a new sign-in, do not loop
                } catch (_: Exception) {
                    schedulePush(false)
                }
            }
        }
    }

    /** Pulls, then keeps a stream open for other devices' changes until cancelled (run while the app is on screen). */
    override suspend fun liveLoop() {
        pullFails = 0
        pushFails = 0
        streamFails = 0
        if (_state.value is SyncState.Error) _state.value = if (auth.signedIn) SyncState.Idle(lastSync) else SyncState.Off
        var forceRefresh = false
        while (true) {
            var streamTried = false
            var opened = false
            try {
                if (auth.uid == null) return
                pull()
                streamTried = true
                val token = auth.idToken(forceRefresh)
                forceRefresh = false
                var end: String? = null
                api.stream(url("history", token))
                    .takeWhile { e -> (e.event != "auth_revoked" && e.event != "cancel").also { if (it) opened = true else end = e.event } }
                    .collect { e -> if (e.event == "put" || e.event == "patch") applyLive(e.event, e.data) }
                if (end == "auth_revoked") { forceRefresh = true; continue } // token expired under the stream: refresh, reopen at once
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthException) {
                if (e.revoked) return // tracked() already showed Error("ต้องล็อกอินใหม่")
                if (!streamTried) pullFails++ // a stream failure is counted in streamFails only
            } catch (e: RestHttpException) {
                if (e.code == 401) forceRefresh = true
                if (!streamTried) pullFails++ // a stream failure is counted in streamFails only
            } catch (_: Exception) {
                if (!streamTried) pullFails++ // a stream failure is counted in streamFails only
            }
            if (streamTried) { if (opened) streamFails = 0 else streamFails++ }
            sleep(backoff(RECONNECT_MS, failures + streamFails))
        }
    }

    // ---- internals ----

    private suspend fun applyLive(event: String, data: String) {
        val c = parseRtdbData(data)
        val segs = c.path.trim('/').split('/').filter { it.isNotEmpty() }
        // A patch below the root carries only the changed fields, so it is no record: read the record whole instead.
        if (segs.size > 1 || (segs.size == 1 && event == "patch")) { pull(); return }
        if (segs.isEmpty()) {
            val got = (c.data as? JsonObject)?.let(::records) ?: emptyMap()
            // put / replaces the server's history; patch / replaces the named children whole
            known = if (event == "put") got else (known ?: emptyMap()) + got
            store.mergeRemote(got)
        } else {
            val rec = (c.data as? JsonObject)?.let(::Record) ?: return
            known = (known ?: emptyMap()) + (decodeSlugKey(segs[0]) to rec)
            store.mergeRemote(mapOf(decodeSlugKey(segs[0]) to rec))
        }
        if (isAhead(store.history.value, known ?: emptyMap())) schedulePush(false)
    }

    private suspend fun pullLocked(): Map<String, Record> {
        val r = rtdb("GET", "history")
        if (r.code != 200) throw FirebaseSyncException("Firebase ${r.code}")
        val remote = parseRemote(r.body)
        store.mergeRemote(remote)
        known = remote
        return remote
    }

    private suspend fun pushLocked() {
        var server = known ?: pullLocked()
        for (round in 0..MAX_REPUSH) {
            val batch = store.history.value.filter { (slug, l) -> isAhead(mapOf(slug to l), server) }
            if (batch.isEmpty()) return
            val body = JsonObject(batch.mapKeys { encodeSlugKey(it.key) }.mapValues { it.value.json }).toString()
            val r = rtdb("PATCH", "history", body)
            if (r.code in 200..299) {
                known = server + batch
                return
            }
            if (r.code != 401) throw FirebaseSyncException("Firebase ${r.code}")
            if (round == MAX_REPUSH) return // rules still say another device is ahead: the next pull sorts it out
            // the rules reject the whole PATCH, so read every slug we tried, merge, and send what is still ahead
            val fresh = HashMap<String, Record>()
            val stillOnServer = server.toMutableMap()
            for (slug in batch.keys) {
                val g = rtdb("GET", "history/${encodeSlugKey(slug)}")
                if (g.code != 200) throw FirebaseSyncException("Firebase ${g.code}")
                val rec = (Json.parseToJsonElement(g.body) as? JsonObject)?.let(::Record)
                if (rec != null) { fresh[slug] = rec; stillOnServer[slug] = rec } else stillOnServer.remove(slug)
            }
            store.mergeRemote(fresh)
            server = stillOnServer
            known = server
        }
    }

    /** One RTDB call; an expired token (not a rules denial) is refreshed and the call repeated once. */
    private suspend fun rtdb(method: String, path: String, body: String? = null): RestResponse {
        var r = api.send(method, url(path, auth.idToken()), body)
        if (r.code == 401 && r.body.contains("expired", ignoreCase = true)) r = api.send(method, url(path, auth.idToken(forceRefresh = true)), body)
        return r
    }

    private fun url(path: String, token: String) = FirebaseUrls.rtdb(dbUrl, "users/${auth.uid}/$path", token)

    private fun records(o: JsonObject): Map<String, Record> =
        o.entries.mapNotNull { (k, v) -> (v as? JsonObject)?.let { decodeSlugKey(k) to Record(it) } }.toMap()

    private fun parseRemote(body: String): Map<String, Record> {
        val el: JsonElement = try { Json.parseToJsonElement(body) } catch (_: Exception) { JsonNull }
        return (el as? JsonObject)?.let(::records) ?: emptyMap()
    }

    private fun backoff(base: Long, n: Int = failures): Long = when (n) {
        0 -> base
        1 -> minOf(base, QUICK_RETRY_MS)
        else -> (base shl (n - 1).coerceAtMost(5)).coerceAtMost(maxOf(base, BACKOFF_MAX_MS))
    }

    private suspend fun <T> tracked(quiet: Boolean, push: Boolean, block: suspend () -> T): T {
        val before = _state.value
        if (!quiet) _state.value = SyncState.Syncing
        try {
            val r = block()
            pullFails = 0
            if (push) pushFails = 0
            if (pushFails >= SHOW_ERROR_AFTER && auth.signedIn) return r
            lastSync = System.currentTimeMillis()
            _state.value = if (auth.signedIn) SyncState.Idle(lastSync) else SyncState.Off
            return r
        } catch (e: CancellationException) {
            _state.value = if (!auth.signedIn) SyncState.Off else if (quiet || before is SyncState.Error) before else SyncState.Idle(lastSync)
            throw e
        } catch (e: Exception) {
            if (push) pushFails++ else pullFails++
            val msg = if (e is IOException) NO_NETWORK else e.message ?: e.javaClass.simpleName
            if (e is AuthException && e.revoked) _state.value = SyncState.Error(msg) // always shown: only a new sign-in helps
            else if (!quiet || failures >= SHOW_ERROR_AFTER) _state.value = SyncState.Error(msg)
            throw e
        }
    }

    companion object {
        const val NO_NETWORK = "เน็ตต่อ Firebase ไม่ได้"
        private const val THROTTLE_MS = 15_000L
        private const val RECONNECT_MS = 5_000L
        private const val QUICK_RETRY_MS = 5_000L
        private const val BACKOFF_MAX_MS = 60_000L
        private const val SHOW_ERROR_AFTER = 2
        private const val MAX_REPUSH = 2
    }
}
