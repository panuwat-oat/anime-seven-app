package local.animeseven.stats

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The 14 genres the manual picker offers (and the only ones AniList results are mapped to), in book order. */
val STT_GENRES = listOf(
    "แอ็กชัน", "ผจญภัย", "ตลก", "ดราม่า", "แฟนตาซี", "สยองขวัญ", "ลึกลับ",
    "โรแมนติก", "ไซไฟ", "ชีวิตประจำวัน", "กีฬา", "เหนือธรรมชาติ", "ระทึกขวัญ", "จิตวิทยา",
)

val ANILIST_TO_THAI = mapOf(
    "Action" to "แอ็กชัน", "Adventure" to "ผจญภัย", "Comedy" to "ตลก", "Drama" to "ดราม่า",
    "Fantasy" to "แฟนตาซี", "Horror" to "สยองขวัญ", "Mystery" to "ลึกลับ", "Romance" to "โรแมนติก",
    "Sci-Fi" to "ไซไฟ", "Slice of Life" to "ชีวิตประจำวัน", "Sports" to "กีฬา",
    "Supernatural" to "เหนือธรรมชาติ", "Thriller" to "ระทึกขวัญ", "Psychological" to "จิตวิทยา",
)

/** The HTTP layer of the AniList lookup (injected so tests never touch the network). Returns (status code, body). */
fun interface AniListHttp {
    suspend fun post(json: String): Pair<Int, String>
}

class AniListException(message: String) : Exception(message)

/** AniList genres, fetched lazily and cached per device in `genres-cache.json` (never synced). */
class GenreStore(
    private val file: File,
    private val http: AniListHttp,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Entry(val genres: List<String>, val id: Long?, val t: Long)

    private val lock = Any()
    private val cache = HashMap<String, Entry>().also { load(it) }

    /** Thai genres of [slug] from the cache, or null when unknown (no entry, a recent miss, or an empty result). */
    fun genresOf(slug: String): List<String>? = synchronized(lock) { cache[slug]?.genres?.takeIf { it.isNotEmpty() } }

    /** True when the slug has never been looked up, or its miss is older than 7 days. Titles that clean to "" never need a fetch. */
    fun needsFetch(slug: String, title: String): Boolean {
        if (cleanTitleForAniList(title).isEmpty()) return false
        return synchronized(lock) {
            val e = cache[slug] ?: return@synchronized true
            e.genres.isEmpty() && clock() - e.t > MISS_TTL_MS
        }
    }

    /**
     * Looks the series up on AniList and caches the answer. A miss is cached as `genres: []` for 7 days;
     * network / HTTP errors throw and are not cached.
     */
    suspend fun fetch(slug: String, title: String) {
        val q = cleanTitleForAniList(title)
        if (q.isEmpty()) return
        val body = JsonObject(
            mapOf(
                "query" to JsonPrimitive(QUERY),
                "variables" to JsonObject(mapOf("q" to JsonPrimitive(q))),
            ),
        ).toString()
        val (code, text) = http.post(body)
        val entry = when {
            code == 404 -> Entry(emptyList(), null, clock())
            code in 200..299 -> parse(text)
            else -> throw AniListException("AniList $code")
        }
        synchronized(lock) {
            cache[slug] = entry
            save()
        }
    }

    private fun parse(text: String): Entry {
        val media = (((Json.parseToJsonElement(text) as? JsonObject)?.get("data") as? JsonObject)?.get("Media")) as? JsonObject
            ?: return Entry(emptyList(), null, clock())
        val genres = (media["genres"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .mapNotNull { ANILIST_TO_THAI[it] }
            .distinct()
        return Entry(genres, (media["id"] as? JsonPrimitive)?.longOrNull, clock())
    }

    private fun load(into: HashMap<String, Entry>) {
        try {
            if (!file.exists()) return
            val o = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return
            for ((slug, v) in o) {
                val e = v as? JsonObject ?: continue
                val gs = (e["genres"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                into[slug] = Entry(gs, (e["id"] as? JsonPrimitive)?.longOrNull, (e["t"] as? JsonPrimitive)?.longOrNull ?: 0L)
            }
        } catch (_: Exception) {
            into.clear()
        }
    }

    private fun save() {
        try {
            val o = JsonObject(
                cache.mapValues { (_, e) ->
                    JsonObject(
                        buildMap {
                            put("genres", JsonArray(e.genres.map { JsonPrimitive(it) }))
                            e.id?.let { put("id", JsonPrimitive(it)) }
                            put("t", JsonPrimitive(e.t))
                        },
                    )
                },
            )
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(o.toString())
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
        }
    }

    companion object {
        const val MISS_TTL_MS = 7L * 24 * 3600 * 1000
        const val QUERY = "query(\$q:String){Media(search:\$q,type:ANIME){id genres title{romaji english}}}"
    }
}
