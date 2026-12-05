package local.animeseven.stats

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.TreeMap

/**
 * Local event log (spec §2): `<dir>/YYYY-MM.jsonl` (UTC month of t), appended on emit and flushed by [flush]
 * (the container calls it every 10 s, and on stop). Plain java.io, no Android: unit-testable on the JVM.
 *
 * The small state file keeps the install id (never synced), the months that still have to be pushed, the
 * remote file sizes seen at the last sync and a clear that has to be applied to the remote gist.
 */
class StatsStore(
    private val dir: File,
    private val stateFile: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val devPrefix: String = "a",
) {
    private val lock = Any()
    private val months = TreeMap<String, LinkedHashMap<String, StatsEvent>>()
    private var loaded = false
    private val pending = ArrayList<StatsEvent>()
    private val rewrite = HashSet<String>()
    private var seq = 0

    private var dev: String = ""
    private val dirty = HashMap<String, Long>()
    private var dirtyCounter = 0L
    private val remoteSizes = HashMap<String, Long>()
    private var pendingClear: Long? = null
    private val lastSearchAt = HashMap<String, Long>()

    private val _collecting = MutableStateFlow(true)
    /** The "เก็บสถิติการดู" switch: the latest `config` across devices (default on). */
    val collecting: StateFlow<Boolean>
        get() {
            synchronized(lock) { ensureLoaded() }
            return _collecting.asStateFlow()
        }

    /** Set by the container: called after an emit; arg = push soon (config / clear / genre_set) instead of in 5 min. */
    @Volatile
    var onChange: ((now: Boolean) -> Unit)? = null

    init {
        loadState() // the event files themselves are read lazily (first emit / read)
    }

    val deviceId: String get() = dev

    // ------------------------------------------------------------------ emit

    /** Appends one event of [type]; returns null when collecting is off (only config / clear / genre_set pass). */
    fun emit(type: String, fields: Map<String, JsonElement> = emptyMap()): StatsEvent? {
        val ev: StatsEvent
        synchronized(lock) {
            ensureLoaded()
            if (!_collecting.value && type !in ALWAYS) return null
            val t = clock()
            val id = "$dev-$t-${++seq}"
            val o = LinkedHashMap<String, JsonElement>()
            o["id"] = JsonPrimitive(id)
            o["t"] = JsonPrimitive(t)
            o["dev"] = JsonPrimitive(dev)
            o["type"] = JsonPrimitive(type)
            o.putAll(fields)
            ev = StatsEvent(JsonObject(o))
            add(ev)
            when (type) {
                "config" -> _collecting.value = ev.bool("collect") ?: true
                "clear" -> {
                    applyClear()
                    pendingClear = ev.t
                    markDirty(EventLog.monthOf(ev.t))
                    saveState()
                    flushLocked()
                }
            }
        }
        onChange?.invoke(type in NOW_TYPES)
        return ev
    }

    fun emitEp(type: String, slug: String, ep: Int, extra: Map<String, JsonElement> = emptyMap()): StatsEvent? =
        emit(type, linkedMapOf<String, JsonElement>("slug" to JsonPrimitive(slug), "ep" to JsonPrimitive(ep)).apply { putAll(extra) })

    /** A submitted search; the same normalised query within 60 s is skipped. */
    fun logSearch(q: String, results: Int): StatsEvent? {
        val norm = q.trim().lowercase()
        if (norm.isEmpty()) return null
        val now = clock()
        synchronized(lock) {
            val last = lastSearchAt[norm]
            if (last != null && now - last < 60_000) return null
            lastSearchAt[norm] = now
        }
        return emit("search", linkedMapOf("q" to JsonPrimitive(q.trim()), "results" to JsonPrimitive(results)))
    }

    fun setCollecting(on: Boolean) {
        emit("config", mapOf("collect" to JsonPrimitive(on)))
    }

    fun finishSeries(slug: String, on: Boolean) {
        emit("finish_series", linkedMapOf("slug" to JsonPrimitive(slug), "on" to JsonPrimitive(on)))
    }

    fun setGenres(slug: String, genres: List<String>) {
        emit("genre_set", linkedMapOf("slug" to JsonPrimitive(slug), "genres" to JsonArray(genres.map { JsonPrimitive(it) })))
    }

    /** "ลบสถิติทั้งหมด": a `clear` event; when collecting was off the `config` is written again so it survives. */
    fun clearAll() {
        val wasOff = !_collecting.value
        emit("clear")
        if (wasOff) setCollecting(false)
    }

    // ------------------------------------------------------------------ read

    /** Every event after the latest clear, sorted by t then id. */
    fun allEvents(): List<StatsEvent> = synchronized(lock) {
        ensureLoaded()
        EventLog.afterClear(months.values.flatMap { it.values })
    }

    // ------------------------------------------------------------------ sync support

    /** Union of remote events into the local log (no dirty marking: they came from the gist). True when anything new arrived. */
    fun merge(remote: Collection<StatsEvent>): Boolean = synchronized(lock) {
        ensureLoaded()
        var changed = false
        for (e in remote) {
            val m = EventLog.monthOf(e.t)
            val map = months.getOrPut(m) { LinkedHashMap() }
            if (!map.containsKey(e.id)) {
                map[e.id] = e
                rewrite.add(m)
                changed = true
            }
        }
        if (changed) {
            applyClear()
            recomputeCollecting()
            flushLocked()
        }
        changed
    }

    /** Sorted JSONL of one month (what the gist file holds). "" = nothing left in that month. */
    fun monthContent(month: String): String = synchronized(lock) {
        ensureLoaded()
        EventLog.toJsonl(months[month]?.values.orEmpty())
    }

    /** month -> change counter of every month that still has to be pushed. */
    fun dirtySnapshot(): Map<String, Long> = synchronized(lock) { HashMap(dirty) }

    /** After a successful push: forgets the months whose counter did not move meanwhile. */
    fun markPushed(snapshot: Map<String, Long>) = synchronized(lock) {
        for ((m, c) in snapshot) if (dirty[m] == c) dirty.remove(m)
        saveState()
    }

    /** t of a clear issued on this device that the remote gist does not know yet. */
    fun pendingClearT(): Long? = synchronized(lock) { pendingClear }

    fun clearPendingClear() = synchronized(lock) {
        pendingClear = null
        saveState()
    }

    fun remoteSize(file: String): Long? = synchronized(lock) { remoteSizes[file] }

    fun setRemoteSize(file: String, size: Long?) = synchronized(lock) {
        if (size == null) remoteSizes.remove(file) else remoteSizes[file] = size
        saveState()
    }

    /** Writes everything buffered (appends; whole files for months that were merged or cleared). */
    fun flush() = synchronized(lock) { flushLocked() }

    // ------------------------------------------------------------------ internals (lock held)

    private fun add(ev: StatsEvent) {
        val m = EventLog.monthOf(ev.t)
        months.getOrPut(m) { LinkedHashMap() }[ev.id] = ev
        pending.add(ev)
        markDirty(m)
    }

    private fun markDirty(month: String) {
        val isNew = !dirty.containsKey(month)
        dirty[month] = ++dirtyCounter
        if (isNew) saveState()
    }

    private fun recomputeCollecting() {
        _collecting.value = EventLog.isCollecting(months.values.flatMap { it.values })
    }

    /** Drops events older than the latest `clear` from memory and marks the touched months for a rewrite. */
    private fun applyClear() {
        val ct = EventLog.latestClear(months.values.flatMap { it.values }) ?: return
        for ((m, map) in months.entries.toList()) {
            val before = map.size
            map.values.removeAll { it.t < ct }
            if (map.size != before) rewrite.add(m)
            if (map.isEmpty()) months.remove(m)
        }
        pending.removeAll { it.t < ct }
        if (EventLog.monthOf(ct) !in months) months[EventLog.monthOf(ct)] = LinkedHashMap()
    }

    private fun fileOf(month: String) = File(dir, "$month.jsonl")

    private fun flushLocked() {
        if (pending.isEmpty() && rewrite.isEmpty()) return
        try {
            dir.mkdirs()
            val rewriteNow = HashSet(rewrite)
            for (m in rewriteNow) {
                val map = months[m]
                if (map == null || map.isEmpty()) fileOf(m).delete() else writeAtomic(fileOf(m), EventLog.toJsonl(map.values))
            }
            val byMonth = pending.filter { EventLog.monthOf(it.t) !in rewriteNow }.groupBy { EventLog.monthOf(it.t) }
            for ((m, list) in byMonth) {
                fileOf(m).appendText(list.joinToString("") { EventLog.toLine(it) + "\n" })
            }
            // stale month files (cleared away) must not come back on the next load
            dir.listFiles { f -> f.name.endsWith(".jsonl") }?.forEach { f ->
                if (f.nameWithoutExtension !in months) f.delete()
            }
            pending.clear()
            rewrite.clear()
        } catch (_: Exception) {
            // disk trouble must never reach playback: the buffer stays and is retried on the next flush
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val files = dir.listFiles { f -> f.name.endsWith(".jsonl") }.orEmpty()
        for (f in files) {
            val text = try { f.readText() } catch (_: Exception) { continue }
            for (e in EventLog.parseJsonl(text)) months.getOrPut(EventLog.monthOf(e.t)) { LinkedHashMap() }[e.id] = e
        }
        recomputeCollecting()
    }

    private fun loadState() {
        try {
            if (stateFile.exists()) {
                val o = Json.parseToJsonElement(stateFile.readText()) as? JsonObject
                dev = (o?.get("dev") as? JsonPrimitive)?.contentOrNull.orEmpty()
                (o?.get("dirty") as? JsonArray)?.forEach { p -> (p as? JsonPrimitive)?.contentOrNull?.let { dirty[it] = ++dirtyCounter } }
                (o?.get("sizes") as? JsonObject)?.forEach { (k, v) -> (v as? JsonPrimitive)?.longOrNull?.let { remoteSizes[k] = it } }
                pendingClear = (o?.get("clearT") as? JsonPrimitive)?.longOrNull
            }
        } catch (_: Exception) {
            // corrupt state: start fresh (a new install id is harmless, ids stay unique)
        }
        if (dev.isEmpty()) {
            val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
            val rnd = java.security.SecureRandom()
            dev = devPrefix + "-" + (1..4).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
            saveState()
        }
    }

    private fun saveState() {
        try {
            val o = JsonObject(
                buildMap {
                    put("dev", JsonPrimitive(dev))
                    put("dirty", JsonArray(dirty.keys.sorted().map { JsonPrimitive(it) }))
                    put("sizes", JsonObject(remoteSizes.mapValues { JsonPrimitive(it.value) }))
                    pendingClear?.let { put("clearT", JsonPrimitive(it)) }
                },
            )
            stateFile.parentFile?.mkdirs()
            writeAtomic(stateFile, o.toString())
        } catch (_: Exception) {
        }
    }

    private fun writeAtomic(f: File, text: String) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        try {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        /** Logged even while collecting is off. */
        val ALWAYS = setOf("config", "clear", "genre_set")

        /** Pushed right away instead of after 5 minutes. */
        val NOW_TYPES = setOf("config", "clear", "genre_set")
    }
}
