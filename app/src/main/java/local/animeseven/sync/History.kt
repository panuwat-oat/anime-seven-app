package local.animeseven.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Pure (no Android) model + merge logic, ported from anime-seven.user.js.
 *
 * A [Record] wraps the raw [JsonObject] so fields we do not know about survive a round trip
 * (the userscript may add fields later). Typed getters are read-only views.
 */
data class Record(val json: JsonObject) {
    val deleted: Boolean get() = json["deleted"].asBool()
    val updated: Long get() = json["updated"].asDouble()?.toLong() ?: 0L
    val title: String? get() = json["title"].asString()
    val seriesUrl: String? get() = json["seriesUrl"].asString()
    val ep: Int get() = json["ep"].asDouble()?.toInt() ?: 0
    val url: String? get() = json["url"].asString()
    val pos: Double get() = json["pos"].asDouble() ?: 0.0
    val dur: Double get() = json["dur"].asDouble() ?: 0.0
    val done: Boolean get() = json["done"].asBool()
    /** "ดูจบทั้งเรื่อง": the whole series is marked as finished (synced; unknown to older clients, which keep it). */
    val finished: Boolean get() = json["finished"].asBool()
    val nextUrl: String? get() = json["nextUrl"].asString()
    val watched: List<Int>
        get() = (json["watched"] as? JsonArray)?.mapNotNull { it.asDouble()?.toInt() } ?: emptyList()
    val skip: JsonObject? get() = json["skip"] as? JsonObject
    val skipT: Double get() = skip?.get("t").asDouble() ?: 0.0
}

/** Where to resume: episode number, its page url, start position in seconds. */
data class ResumeTarget(val ep: Int, val url: String?, val pos: Double)

/** Effective OP/ED skip times for a series (seconds). 0 = disabled. */
data class SkipTimes(val introEnd: Double, val outroSkip: Double)

/** Built-in per-series defaults: slug -> (introEnd, outroSkip). */
val SERIES_SKIP: Map<String, Pair<Int, Int>> = mapOf("swallowed-star" to (140 to 180))

private fun JsonElement?.asDouble(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
private fun JsonElement?.asString(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
private fun JsonElement?.asBool(): Boolean = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: false

/** JSON number that prints as an integer when whole (JS JSON.stringify(660) -> 660, not 660.0). */
fun num(d: Double): JsonPrimitive =
    if (d == Math.floor(d) && !d.isInfinite() && Math.abs(d) < 9.0e15) JsonPrimitive(d.toLong()) else JsonPrimitive(d)

fun num(i: Int): JsonPrimitive = JsonPrimitive(i)

private val jsonCodec = Json

fun parseHistory(text: String): Map<String, Record> {
    val root = jsonCodec.parseToJsonElement(text) as? JsonObject ?: return emptyMap()
    val out = LinkedHashMap<String, Record>()
    for ((k, v) in root) if (v is JsonObject) out[k] = Record(v)
    return out
}

fun historyToJson(h: Map<String, Record>): JsonObject =
    JsonObject(h.mapValues { it.value.json })

fun historyToString(h: Map<String, Record>): String = historyToJson(h).toString()

/**
 * Port of mergeHist: per slug the newer `updated` wins; if either side is deleted the winner is
 * taken as-is, otherwise winner + `watched` = sorted union. `skip` is the one with the larger
 * skip.t (ties -> a's), attached even to a tombstone. Inputs are never mutated.
 */
fun mergeHist(a: Map<String, Record>, b: Map<String, Record>): Map<String, Record> {
    val out = LinkedHashMap<String, Record>()
    for (slug in a.keys + b.keys) {
        val x = a[slug]
        val y = b[slug]
        if (x == null || y == null) {
            out[slug] = (x ?: y)!!
            continue
        }
        val (win, lose) = if (y.updated > x.updated) y to x else x to y
        var res: JsonObject =
            if (win.deleted || lose.deleted) {
                win.json
            } else {
                val union = (win.watched + lose.watched).toSortedSet().map { num(it) }
                JsonObject(win.json + ("watched" to JsonArray(union)))
            }
        val sk: JsonObject? = if (x.skipT >= y.skipT) (x.skip ?: y.skip) else y.skip
        if (sk != null) res = JsonObject(res + ("skip" to sk))
        out[slug] = Record(res)
    }
    return out
}

/**
 * True when [local] holds something [remote] lacks (missing series, newer record, newer skip, extra watched
 * episode), i.e. a push is still owed. Ties never count, so two devices cannot push back and forth forever.
 */
fun isAhead(local: Map<String, Record>, remote: Map<String, Record>): Boolean = local.any { (slug, l) ->
    val r = remote[slug] ?: return@any true
    l.updated > r.updated || l.skipT > r.skipT || (!l.deleted && !r.deleted && !r.watched.containsAll(l.watched))
}

/** Port of resumeTarget. */
fun resumeTarget(r: Record): ResumeTarget =
    if (r.done && r.nextUrl != null) ResumeTarget(r.ep + 1, r.nextUrl, 0.0)
    else ResumeTarget(r.ep, r.url, if (r.done) 0.0 else r.pos)

/** Extra built-in defaults (YouTube catalog) consulted after [SERIES_SKIP]; set at startup. */
var extraSkip: (String) -> Pair<Int, Int>? = { null }

/** Defaults overlaid by built-in SERIES_SKIP overlaid by the record's own skip (all keys kept). */
private fun skipObject(slug: String, r: Record?): JsonObject {
    val m = LinkedHashMap<String, JsonElement>()
    m["introEnd"] = num(0)
    m["outroSkip"] = num(0)
    (SERIES_SKIP[slug] ?: extraSkip(slug))?.let { (i, o) ->
        m["introEnd"] = num(i)
        m["outroSkip"] = num(o)
    }
    r?.skip?.let { m.putAll(it) }
    return JsonObject(m)
}

/** Port of skipFor. [r] may be a tombstone (its skip still counts). */
fun skipFor(slug: String, r: Record?): SkipTimes {
    val o = skipObject(slug, r)
    return SkipTimes(o["introEnd"].asDouble() ?: 0.0, o["outroSkip"].asDouble() ?: 0.0)
}

// ---- pure mutations (HistoryStore applies these under its lock) ----

/** updateHist: start from a live record, or a fresh {watched: []} (+ surviving skip of a tombstone). */
fun updateRecord(h: Map<String, Record>, slug: String, patch: Map<String, JsonElement>, now: Long): Map<String, Record> {
    val old = h[slug]
    val base: MutableMap<String, JsonElement> =
        if (old != null && !old.deleted) LinkedHashMap(old.json)
        else LinkedHashMap<String, JsonElement>().apply {
            put("watched", JsonArray(emptyList()))
            old?.skip?.let { put("skip", it) }
        }
    base.putAll(patch)
    // A save that changes nothing must not get a fresh `updated`, or it wins the merge over newer remote progress.
    if (old != null && !old.deleted && JsonObject(base - "updated") == JsonObject(old.json - "updated")) return h
    base["updated"] = JsonPrimitive(now)
    return h + (slug to Record(JsonObject(base)))
}

/** markWatched: no-op for unknown/deleted slugs; does NOT bump `updated` (same as userscript). */
fun markWatchedIn(h: Map<String, Record>, slug: String, ep: Int): Map<String, Record> {
    val cur = h[slug] ?: return h
    if (cur.deleted) return h
    if (ep in cur.watched) return h
    val w = JsonArray((cur.watched + ep).map { num(it) })
    return h + (slug to Record(JsonObject(cur.json + ("watched" to w))))
}

/** setSkip: skip = skipFor + patch + t=now; creates {watched:[],updated:now} when absent; keeps tombstones. */
fun setSkipIn(h: Map<String, Record>, slug: String, introEnd: Double?, outroSkip: Double?, now: Long): Map<String, Record> {
    val cur = h[slug]
    val m = LinkedHashMap<String, JsonElement>(skipObject(slug, cur))
    if (introEnd != null) m["introEnd"] = num(introEnd)
    if (outroSkip != null) m["outroSkip"] = num(outroSkip)
    m["t"] = JsonPrimitive(now)
    val base: JsonObject = cur?.json ?: JsonObject(mapOf("watched" to JsonArray(emptyList()), "updated" to JsonPrimitive(now)))
    return h + (slug to Record(JsonObject(base + ("skip" to JsonObject(m)))))
}

/** delete: tombstone {deleted:true, updated}, keeping skip. */
fun deleteIn(h: Map<String, Record>, slug: String, now: Long): Map<String, Record> {
    val m = LinkedHashMap<String, JsonElement>()
    m["deleted"] = JsonPrimitive(true)
    m["updated"] = JsonPrimitive(now)
    h[slug]?.skip?.let { m["skip"] = it }
    return h + (slug to Record(JsonObject(m)))
}
