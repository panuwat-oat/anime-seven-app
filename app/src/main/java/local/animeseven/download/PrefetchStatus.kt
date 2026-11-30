package local.animeseven.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class EpState(val wire: String) {
    Queued("queued"), Downloading("downloading"), Done("done"), Failed("failed");

    companion object {
        fun of(s: String?): EpState = entries.firstOrNull { it.wire == s } ?: Failed
    }
}

/** Prefetch state of one episode. [percent] is 0..100. */
data class EpStatus(
    val state: EpState,
    val bytes: Long = 0L,
    val percent: Float = 0f,
    val updatedMs: Long = 0L,
    val playId: Long = 0L,
    /** Episode page URL (4hd / FairyAnime), needed to resolve the source again for eviction. */
    val url: String = "",
)

/**
 * Per-episode prefetch status, persisted to filesDir/prefetch.json as
 * `{ "<slug>#<ep>": {state, bytes, percent, updatedMs, playId} }`.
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

    fun remove(slug: String, ep: Int) {
        synchronized(lock) {
            val k = PrefetchPlanner.key(slug, ep)
            if (k !in _statuses.value) return
            _statuses.value = _statuses.value - k
            save(_statuses.value)
        }
    }

    private fun load(): Map<String, EpStatus> = try {
        if (!file.exists()) emptyMap() else {
            val root = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return emptyMap()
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
                )
            }
            out
        }
    } catch (e: Exception) {
        emptyMap()
    }

    private fun save(m: Map<String, EpStatus>) {
        try {
            val json = JsonObject(m.mapValues { (_, s) ->
                JsonObject(
                    mapOf(
                        "state" to JsonPrimitive(s.state.wire),
                        "bytes" to JsonPrimitive(s.bytes),
                        "percent" to JsonPrimitive(s.percent.toDouble()),
                        "updatedMs" to JsonPrimitive(s.updatedMs),
                        "playId" to JsonPrimitive(s.playId),
                        "url" to JsonPrimitive(s.url),
                    )
                )
            })
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.toString())
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            // best effort: status is only a UI hint
        }
    }
}
