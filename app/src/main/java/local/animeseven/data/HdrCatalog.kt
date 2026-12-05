package local.animeseven.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import local.animeseven.sync.extraSkip
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Series and movies from 123-hdr.com (catalog/hdr.json). Episodes are not in the catalog: see [HdrClient]. */
object HdrCatalog {
    const val BASE = 4_000_000
    const val REMOTE = "https://raw.githubusercontent.com/panuwat-oat/anime-seven-app/HEAD/catalog/hdr.json"

    @Volatile private var series: List<SeriesDetail> = emptyList()
    @Volatile private var skips: Map<String, Pair<Int, Int>> = emptyMap()

    fun isHdr(id: Int) = id >= BASE
    fun all(): List<SeriesDetail> = series
    fun detail(id: Int): SeriesDetail? = series.firstOrNull { it.id == id }
    fun idForSlug(slug: String): Int? = series.firstOrNull { it.slug == slug }?.id

    /** Bundled asset (or the cached copy of the last good download) now; refreshed from GitHub in the background. */
    fun init(context: Context, http: OkHttpClient, scope: CoroutineScope) {
        val before = extraSkip
        extraSkip = { skips[it] ?: before(it) }
        val cache = File(context.filesDir, "hdr.json")
        val loaded = runCatching { cache.takeIf { it.exists() }?.readText()?.let(::apply) }.getOrNull() == true
        if (!loaded) apply(context.assets.open("hdr.json").bufferedReader().use { it.readText() })
        scope.launch {
            runCatching {
                val text = http.newCall(Request.Builder().url(REMOTE).build()).execute().use { r ->
                    check(r.isSuccessful)
                    r.body!!.string()
                }
                if (apply(text)) cache.writeText(text)
            }
        }
    }

    private fun apply(text: String): Boolean {
        val parsed = parse(text)
        if (parsed.isEmpty()) return false
        series = parsed.map { it.series }
        skips = parsed.associate { it.series.slug to it.skip }
        return true
    }

    internal class Entry(val series: SeriesDetail, val skip: Pair<Int, Int>)

    /** Series (ids BASE+index, no episodes yet) with their default (introEnd, outroSkip). */
    internal fun parse(text: String): List<Entry> {
        val root = Json.parseToJsonElement(text).jsonObject
        return root["series"]!!.jsonArray.mapIndexed { idx, el ->
            val s = el.jsonObject
            val title = s.str("title")
            Entry(
                SeriesDetail(
                    id = BASE + idx, title = title, fullTitle = title, posterUrl = s.str("poster"),
                    description = s.str("description"), slug = "hdr-" + s.str("key"),
                    episodes = emptyList(), dub = true, sub = true, finished = true,
                    hdr = true, pageUrl = s.str("url"),
                ),
                (s["introEnd"]?.jsonPrimitive?.intOrNull ?: 0) to (s["outroSkip"]?.jsonPrimitive?.intOrNull ?: 0),
            )
        }
    }

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull.orEmpty()
}
