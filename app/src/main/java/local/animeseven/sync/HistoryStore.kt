package local.animeseven.sync

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Local watch history, persisted to filesDir/history.json (atomic write). */
class HistoryStore(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "history.json"))

    private val lock = Any()
    private val _history = MutableStateFlow(load())
    val history: StateFlow<Map<String, Record>> = _history.asStateFlow()

    /** Set by SyncRouter: called after a local change; arg = push immediately (else throttled). */
    @Volatile
    var onChange: ((pushNow: Boolean) -> Unit)? = null

    fun skipFor(slug: String): SkipTimes = skipFor(slug, _history.value[slug])

    /** updateHist: patch fields on the live record (creates it if missing/deleted), bumps `updated`. */
    fun update(slug: String, patch: Map<String, JsonElement>, pushNow: Boolean = false) {
        mutate(pushNow) { updateRecord(it, slug, patch, System.currentTimeMillis()) }
    }

    fun markWatched(slug: String, ep: Int) {
        mutate(null) { markWatchedIn(it, slug, ep) }
    }

    fun setSkip(slug: String, introEnd: Double? = null, outroSkip: Double? = null) {
        mutate(true) { setSkipIn(it, slug, introEnd, outroSkip, System.currentTimeMillis()) }
    }

    fun delete(slug: String) {
        mutate(true) { deleteIn(it, slug, System.currentTimeMillis()) }
    }

    /** Used by sync: merge what the gist holds, under the lock so a save made meanwhile is never lost. No push. */
    fun mergeRemote(remote: Map<String, Record>) {
        mutate(null) { mergeHist(it, remote) }
    }

    /** Settings "ล้างประวัติในเครื่องนี้": local only, the gist keeps everything. */
    fun clearLocal() {
        mutate(null) { emptyMap() }
    }

    /** Send whatever is still waiting right away (leaving the player with nothing new to save). */
    fun requestPush() {
        onChange?.invoke(true)
    }

    private fun mutate(push: Boolean?, f: (Map<String, Record>) -> Map<String, Record>) {
        synchronized(lock) {
            val next = f(_history.value)
            if (next == _history.value) return
            save(next)
            _history.value = next
        }
        if (push != null) onChange?.invoke(push)
    }

    private fun load(): Map<String, Record> = try {
        if (file.exists()) parseHistory(file.readText()) else emptyMap()
    } catch (e: Exception) {
        emptyMap() // corrupt file: start empty (sync pull restores it)
    }

    private fun save(h: Map<String, Record>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(historyToString(h))
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
