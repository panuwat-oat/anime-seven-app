package local.animeseven.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import local.animeseven.player.YouTubePlayer
import local.animeseven.sync.extraSkip
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Thai-dub series from official YouTube channels (catalog/youtube.json), shown next to anime-seven series. */
object YtCatalog {
    const val BASE = 1_000_000
    const val REMOTE = "https://raw.githubusercontent.com/panuwat-oat/anime-seven-app/HEAD/catalog/youtube.json"

    @Volatile private var series: List<SeriesDetail> = emptyList()
    @Volatile private var skips: Map<String, Pair<Int, Int>> = emptyMap()

    fun isYt(id: Int) = id in BASE until FourHdCatalog.BASE
    fun all(): List<SeriesDetail> = series
    fun detail(id: Int): SeriesDetail? = series.firstOrNull { it.id == id }
    fun idForSlug(slug: String): Int? = series.firstOrNull { it.slug == slug }?.id

    /** Bundled asset (or the cached copy of the last good download) now; refreshed from GitHub in the background. */
    fun init(context: Context, http: OkHttpClient, scope: CoroutineScope) {
        extraSkip = { skips[it] }
        val cache = File(context.filesDir, "youtube.json")
        val loaded = runCatching { cache.takeIf { it.exists() }?.readText()?.let(::apply) }.getOrNull() == true
        if (!loaded) apply(context.assets.open("youtube.json").bufferedReader().use { it.readText() })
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
        series = parsed.map { it.first }
        skips = parsed.associate { it.first.slug to it.second }
        return true
    }

    /** Series (ids BASE+index) with their default (introEnd, outroSkip). Episodes are numbered 1..N across seasons. */
    internal fun parse(text: String): List<Pair<SeriesDetail, Pair<Int, Int>>> {
        val root = Json.parseToJsonElement(text).jsonObject
        return root["series"]!!.jsonArray.mapIndexed { idx, el ->
            val s = el.jsonObject
            val channel = s.str("channel")
            val seasons = s["seasons"]!!.jsonArray.map { it.jsonObject }
            val eps = ArrayList<Episode>()
            seasons.forEachIndexed { si, se ->
                val comp = se["compilation"]?.jsonPrimitive?.booleanOrNull == true
                se["videos"]!!.jsonArray.forEachIndexed { vi, v ->
                    val vo = v.jsonObject
                    val op = vo["op"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }?.takeIf { it.size == 2 && it[1] > it[0] }
                    val label = if (comp) vo["title"]?.jsonPrimitive?.contentOrNull ?: se.str("name")
                    else "${se.str("name")} ตอน ${vi + 1}"
                    eps += Episode(
                        ep = eps.size + 1, playId = 0, url = YouTubePlayer.watchUrl(vo.str("id")),
                        season = si + 1, label = label, compilation = comp,
                        opStart = op?.get(0), opEnd = op?.get(1), edBeforeEnd = vo["ed"]?.jsonPrimitive?.intOrNull,
                    )
                }
            }
            val title = s.str("title")
            SeriesDetail(
                id = BASE + idx, title = title, fullTitle = title, posterUrl = s.str("poster"),
                description = "พากย์ไทยจากช่อง $channel บน YouTube", slug = "yt-" + s.str("key"),
                episodes = eps, dub = true, sub = false, finished = true,
                seasons = seasons.map { Season(it.str("name"), it["compilation"]?.jsonPrimitive?.booleanOrNull == true) },
                youtube = true, channel = channel,
            ) to ((s["introEnd"]?.jsonPrimitive?.intOrNull ?: 0) to (s["outroSkip"]?.jsonPrimitive?.intOrNull ?: 0))
        }
    }

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull.orEmpty()
}
