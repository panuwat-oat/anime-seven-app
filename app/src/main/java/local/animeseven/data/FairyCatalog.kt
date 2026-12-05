package local.animeseven.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Thai-dub series from fairyanime.net (catalog/fairy.json). Episodes are fixed in the catalog; the video is resolved at play time by [FairyClient]. */
object FairyCatalog {
    /** 1_000_000 = YouTube, 2_000_000 = 4hd.me, so FairyAnime starts at 3_000_000 (123-hdr.com takes over at 4_000_000). */
    const val BASE = 3_000_000
    const val REMOTE = "https://raw.githubusercontent.com/panuwat-oat/anime-seven-app/HEAD/catalog/fairy.json"
    const val DESCRIPTION = "พากย์ไทยจาก FairyAnime"

    @Volatile private var series: List<SeriesDetail> = emptyList()

    fun isFairy(id: Int) = id in BASE until HdrCatalog.BASE
    fun all(): List<SeriesDetail> = series
    fun detail(id: Int): SeriesDetail? = series.firstOrNull { it.id == id }
    fun idForSlug(slug: String): Int? = series.firstOrNull { it.slug == slug }?.id

    /** Bundled asset (or the cached copy of the last good download) now; refreshed from GitHub in the background. */
    fun init(context: Context, http: OkHttpClient, scope: CoroutineScope) {
        val cache = File(context.filesDir, "fairy.json")
        val loaded = runCatching { cache.takeIf { it.exists() }?.readText()?.let(::apply) }.getOrNull() == true
        if (!loaded) apply(context.assets.open("fairy.json").bufferedReader().use { it.readText() })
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
        series = parsed
        return true
    }

    /** Series (ids BASE+index) with episodes numbered 1..N in catalog order. */
    internal fun parse(text: String): List<SeriesDetail> {
        val root = Json.parseToJsonElement(text).jsonObject
        return root["series"]!!.jsonArray.mapIndexed { idx, el ->
            val s = el.jsonObject
            val title = s.str("title")
            val eps = s["eps"]!!.jsonArray.mapIndexed { i, e ->
                val o = e.jsonObject
                Episode(ep = i + 1, playId = 0, url = FairyParsers.watchUrl(o.str("w")), label = o.str("label"))
            }
            SeriesDetail(
                id = BASE + idx, title = title, fullTitle = title, posterUrl = s.str("poster"),
                description = DESCRIPTION, slug = "fa-" + s.str("key"),
                episodes = eps, dub = true, sub = false, finished = false,
                fairy = true,
            )
        }
    }

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull.orEmpty()
}
