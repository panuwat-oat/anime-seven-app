package local.animeseven.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Where a card/row picture comes from: [primary] = the episode's own still, [fallback] = the series poster (cropped 16:9). */
data class ThumbSpec(val primary: String?, val fallback: String?)

/** Pure rules for the 16:9 pictures of episode cards (home feed, watch page list). */
object Thumbs {
    /** Store key of an episode picture: `<slug>#<ep>` (device-local, never synced with the history). */
    fun key(slug: String, ep: Int): String = "$slug#$ep"

    fun youtubeUrl(videoId: String): String = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"

    /**
     * 1. YouTube source: the video's own thumbnail. 2. An episode that was opened before: the poster the
     * player got with the video link ([saved]). 3. Nothing / load error: the series poster, cropped by the UI.
     */
    fun spec(youtubeVideoId: String?, saved: String?, seriesPoster: String?): ThumbSpec = ThumbSpec(
        primary = youtubeVideoId?.takeIf { it.isNotBlank() }?.let(::youtubeUrl) ?: saved?.takeIf { it.isNotBlank() },
        fallback = seriesPoster?.takeIf { it.isNotBlank() },
    )

    /** Referer an image request needs: the anime-seven player CDN checks for its embed page, everything else gets the site. */
    fun refererFor(host: String): String =
        if (host == "animenani.com" || host.endsWith(".animenani.com")) "https://nya.animenani.com/" else AnimeSevenClient.BASE + "/"
}

/**
 * Episode picture URLs saved when the player resolves an episode (`VideoSource.posterUrl`),
 * persisted to filesDir/ep-thumbs.json as `{ "<slug>#<ep>": "<url>" }`. Local only: not part of the synced history.
 */
class EpisodeThumbs(private val file: File) {
    private val lock = Any()
    private val _urls = MutableStateFlow(load())
    val urls: StateFlow<Map<String, String>> = _urls.asStateFlow()

    fun get(slug: String, ep: Int): String? = _urls.value[Thumbs.key(slug, ep)]

    fun put(slug: String, ep: Int, url: String) {
        if (url.isBlank() || slug.isEmpty()) return
        synchronized(lock) {
            val k = Thumbs.key(slug, ep)
            if (_urls.value[k] == url) return
            val next = LinkedHashMap(_urls.value)
            next.remove(k) // re-insert at the end: the oldest entries are dropped first
            next[k] = url
            _urls.value = trim(next)
            save(_urls.value)
        }
    }

    private fun load(): Map<String, String> = try {
        if (file.exists()) decode(file.readText()) else emptyMap()
    } catch (e: Exception) {
        emptyMap()
    }

    private fun save(m: Map<String, String>) {
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(encode(m))
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            // pictures are only a nicety: best effort
        }
    }

    companion object {
        const val MAX_ENTRIES = 1500

        /** Keeps the newest [max] entries (insertion order = age). */
        fun trim(m: Map<String, String>, max: Int = MAX_ENTRIES): Map<String, String> =
            if (m.size <= max) m else LinkedHashMap<String, String>().also { out ->
                m.entries.drop(m.size - max).forEach { out[it.key] = it.value }
            }

        fun decode(text: String): Map<String, String> = try {
            val root = Json.parseToJsonElement(text) as? JsonObject ?: return emptyMap()
            val out = LinkedHashMap<String, String>()
            for ((k, v) in root) (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { out[k] = it }
            out
        } catch (e: Exception) {
            emptyMap()
        }

        fun encode(m: Map<String, String>): String = JsonObject(m.mapValues { JsonPrimitive(it.value) }).toString()
    }
}
