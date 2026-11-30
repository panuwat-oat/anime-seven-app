package local.animeseven.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class EpState(val wire: String) {
    Queued("queued"), Downloading("downloading"), Done("done"), Failed("failed"), Paused("paused");

    companion object {
        fun of(s: String?): EpState = entries.firstOrNull { it.wire == s } ?: Failed
    }
}

/** Download state of one episode. [percent] is 0..100. */
data class EpStatus(
    val state: EpState,
    val bytes: Long = 0L,
    val percent: Float = 0f,
    val updatedMs: Long = 0L,
    val playId: Long = 0L,
    /** Episode page URL (4hd / FairyAnime), needed to resolve the source again for eviction. */
    val url: String = "",
    /** Chosen by the user: kept until deleted, never evicted by prefetch or the cache's LRU. */
    val manual: Boolean = false,
    /** This queued manual item may use mobile data. */
    val allowMetered: Boolean = false,
    /** Series page id (route `series/<id>`), title and poster for the downloads screen rows. */
    val seriesId: Int = 0,
    val seriesTitle: String = "",
    val poster: String = "",
    /** User-facing Thai reason when [state] is Failed. */
    val error: String = "",
    /**
     * Playlist URL the episode was downloaded from (best variant media playlist, or the 4hd master).
     * Its playlists are in the cache under this exact URL, so the player can start it with no network.
     */
    val offlineUri: String = "",
)

/**
 * Per-episode download status, persisted to filesDir/prefetch.json as
 * `{ "<slug>#<ep>": {state, bytes, percent, updatedMs, playId, url, manual, allowMetered, seriesId, seriesTitle, poster, error} }`.
 * UI: collect [statuses] (or call [statusFor]) to mark episodes; [totalBytes] = bytes held in the media cache.
 */
class PrefetchStatus(private val file: File, private val cacheSpace: () -> Long) {
    private val lock = Any()

    private val _statuses = MutableStateFlow(load())
    val statuses: StateFlow<Map<String, EpStatus>> = _statuses.asStateFlow()

    private val _totalBytes = MutableStateFlow(0L)
    /** Current size of the media cache in bytes (call [refreshTotal] to update). */
    val totalBytes: StateFlow<Long> = _totalBytes.asStateFlow()

    fun statusFor(slug: String, ep: Int): EpStatus? = _statuses.value[PrefetchPlanner.key(slug, ep)]

    fun refreshTotal() {
        _totalBytes.value = try { cacheSpace() } catch (e: Exception) { _totalBytes.value }
    }

    /** [persist] false for frequent progress ticks (kept in memory only). */
    fun set(slug: String, ep: Int, status: EpStatus, persist: Boolean = true) {
        synchronized(lock) {
            _statuses.value = _statuses.value + (PrefetchPlanner.key(slug, ep) to status)
            if (persist) save(_statuses.value)
        }
    }

    /**
     * Writes [status] only while the current state is one of [expect] (no status = no write).
     * Progress ticks of a running download use this so they cannot overwrite a pause or cancel that
     * happened in the meantime. Returns whether it was written.
     */
    fun setIf(slug: String, ep: Int, expect: Set<EpState>, status: EpStatus, persist: Boolean = true): Boolean {
        synchronized(lock) {
            val k = PrefetchPlanner.key(slug, ep)
            val cur = _statuses.value[k] ?: return false
            if (cur.state !in expect) return false
            _statuses.value = _statuses.value + (k to status)
            if (persist) save(_statuses.value)
            return true
        }
    }

    /** Applies [f] to the current status under the lock (no-op when there is none). */
    fun update(slug: String, ep: Int, f: (EpStatus) -> EpStatus) {
        synchronized(lock) {
            val k = PrefetchPlanner.key(slug, ep)
            val cur = _statuses.value[k] ?: return
            _statuses.value = _statuses.value + (k to f(cur))
            save(_statuses.value)
        }
    }

    fun remove(slug: String, ep: Int) {
        synchronized(lock) {
            val k = PrefetchPlanner.key(slug, ep)
            if (k !in _statuses.value) return
            _statuses.value = _statuses.value - k
            save(_statuses.value)
        }
    }

    private fun load(): Map<String, EpStatus> = try {
        if (!file.exists()) emptyMap() else decode(file.readText())
    } catch (e: Exception) {
        emptyMap()
    }

    private fun save(m: Map<String, EpStatus>) {
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(encode(m))
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            // best effort: status is only a UI hint
        }
    }

    companion object {
        /** Parses prefetch.json text; files written before manual downloads (no new fields) keep loading. */
        fun decode(text: String): Map<String, EpStatus> {
            return try {
                val root = Json.parseToJsonElement(text) as? JsonObject ?: return emptyMap()
                val out = LinkedHashMap<String, EpStatus>()
                for ((k, v) in root) {
                    val o = v as? JsonObject ?: continue
                    var st = EpState.of((o["state"] as? JsonPrimitive)?.contentOrNull)
                    // a process death mid-download leaves "downloading" behind: it is only queued again
                    if (st == EpState.Downloading) st = EpState.Queued
                    out[k] = EpStatus(
                        state = st,
                        bytes = (o["bytes"] as? JsonPrimitive)?.longOrNull ?: 0L,
                        percent = (o["percent"] as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f,
                        updatedMs = (o["updatedMs"] as? JsonPrimitive)?.longOrNull ?: 0L,
                        playId = (o["playId"] as? JsonPrimitive)?.longOrNull ?: 0L,
                        url = (o["url"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                        manual = (o["manual"] as? JsonPrimitive)?.booleanOrNull ?: false,
                        allowMetered = (o["allowMetered"] as? JsonPrimitive)?.booleanOrNull ?: false,
                        seriesId = (o["seriesId"] as? JsonPrimitive)?.intOrNull ?: 0,
                        seriesTitle = (o["seriesTitle"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                        poster = (o["poster"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                        error = (o["error"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                        offlineUri = (o["offlineUri"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    )
                }
                out
            } catch (e: Exception) {
                emptyMap()
            }
        }

        fun encode(m: Map<String, EpStatus>): String = JsonObject(m.mapValues { (_, s) ->
            JsonObject(
                mapOf(
                    "state" to JsonPrimitive(s.state.wire),
                    "bytes" to JsonPrimitive(s.bytes),
                    "percent" to JsonPrimitive(s.percent.toDouble()),
                    "updatedMs" to JsonPrimitive(s.updatedMs),
                    "playId" to JsonPrimitive(s.playId),
                    "url" to JsonPrimitive(s.url),
                    "manual" to JsonPrimitive(s.manual),
                    "allowMetered" to JsonPrimitive(s.allowMetered),
                    "seriesId" to JsonPrimitive(s.seriesId),
                    "seriesTitle" to JsonPrimitive(s.seriesTitle),
                    "poster" to JsonPrimitive(s.poster),
                    "error" to JsonPrimitive(s.error),
                    "offlineUri" to JsonPrimitive(s.offlineUri),
                )
            )
        }).toString()
    }
}
