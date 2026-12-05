package local.animeseven.stats

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.ZoneOffset

/**
 * One raw log event (spec docs/stats/SPEC.md §1). Wraps the raw [JsonObject] so unknown fields and
 * unknown types written by older or newer clients survive a read/merge/write round trip.
 */
data class StatsEvent(val json: JsonObject) {
    val id: String get() = str("id").orEmpty()
    val t: Long get() = dbl("t")?.toLong() ?: 0L
    val dev: String get() = str("dev").orEmpty()
    val type: String get() = str("type").orEmpty()

    fun str(k: String): String? = (json[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    fun dbl(k: String): Double? = (json[k] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    fun int(k: String): Int? = dbl(k)?.toInt()
    fun bool(k: String): Boolean? = (json[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
    fun strList(k: String): List<String>? =
        (json[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }

    companion object {
        /** Chronological order, ties by id (also the order of every file we write). */
        val ORDER: Comparator<StatsEvent> = compareBy<StatsEvent>({ it.t }, { it.id })
    }
}

/** Pure JSONL / merge / clear / config rules shared by the store, the sync and computeStats. */
object EventLog {
    private val codec = Json

    /** A valid event has a string id, a numeric t and a string type; anything else is skipped. */
    fun parseLine(line: String): StatsEvent? {
        val s = line.trim()
        if (s.isEmpty()) return null
        val o = try {
            codec.parseToJsonElement(s) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return null
        val e = StatsEvent(o)
        return if (e.id.isNotEmpty() && e.dbl("t") != null && e.type.isNotEmpty()) e else null
    }

    fun parseJsonl(text: String): List<StatsEvent> = text.lineSequence().mapNotNull(::parseLine).toList()

    fun toLine(e: StatsEvent): String = e.json.toString()

    /** Sorted by t then id, one per line, with a trailing newline ("" for no events). */
    fun toJsonl(events: Collection<StatsEvent>): String {
        val sb = StringBuilder()
        for (e in events.sortedWith(StatsEvent.ORDER)) sb.append(toLine(e)).append('\n')
        return sb.toString()
    }

    /** UTC month of [t] as `YYYY-MM` (file names). */
    fun monthOf(t: Long): String {
        val d = Instant.ofEpochMilli(t).atZone(ZoneOffset.UTC)
        return String.format(java.util.Locale.ROOT, "%04d-%02d", d.year, d.monthValue)
    }

    /** Union by id (the first occurrence wins), sorted by t then id. */
    fun union(a: Collection<StatsEvent>, b: Collection<StatsEvent>): List<StatsEvent> {
        val m = LinkedHashMap<String, StatsEvent>()
        for (e in a) m.putIfAbsent(e.id, e)
        for (e in b) m.putIfAbsent(e.id, e)
        return m.values.sortedWith(StatsEvent.ORDER)
    }

    fun latestClear(events: Collection<StatsEvent>): Long? =
        events.filter { it.type == "clear" }.maxOfOrNull { it.t }

    /** Drops every event older than the latest `clear`; the clear itself stays. Sorted. */
    fun afterClear(events: Collection<StatsEvent>): List<StatsEvent> {
        val ct = latestClear(events)
        val kept = if (ct == null) events else events.filter { it.t >= ct }
        return kept.sortedWith(StatsEvent.ORDER)
    }

    /** The latest `config` (after the clear) decides; no config = collecting. */
    fun isCollecting(events: Collection<StatsEvent>): Boolean {
        val ct = latestClear(events)
        val latest = events.filter { it.type == "config" && (ct == null || it.t >= ct) }
            .maxWithOrNull(StatsEvent.ORDER)
        return latest?.bool("collect") ?: true
    }

    /** Latest manual `genre_set` per slug (events must already be after the clear). */
    fun genreOverrides(events: Collection<StatsEvent>): Map<String, List<String>> {
        val out = HashMap<String, List<String>>()
        for (e in events.filter { it.type == "genre_set" }.sortedWith(StatsEvent.ORDER)) {
            val slug = e.str("slug") ?: continue
            out[slug] = e.strList("genres") ?: emptyList()
        }
        return out
    }
}
