package local.animeseven.download

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Cache keys of manually downloaded episodes, persisted to `filesDir/pins.json` as
 * `{ "<slug>#<ep>": ["cacheKey", ...] }`. The media cache's evictor ([PinnedLruEvictor]) never drops a
 * span whose key is pinned. Thread safe: [isPinned] is called from the cache's own threads.
 */
class PinStore(private val file: File?) {
    private val lock = Any()
    private var byEpisode: Map<String, Set<String>> = load()

    /** Snapshot of every pinned key; replaced (never mutated) so readers need no lock. */
    @Volatile
    private var all: Set<String> = byEpisode.values.flatten().toHashSet()

    fun isPinned(key: String): Boolean = key in all

    fun keysOf(slug: String, ep: Int): Set<String> = byEpisode[PrefetchPlanner.key(slug, ep)].orEmpty()

    fun pin(slug: String, ep: Int, keys: Collection<String>) {
        synchronized(lock) {
            byEpisode = byEpisode + (PrefetchPlanner.key(slug, ep) to keys.toSet())
            commit()
        }
    }

    fun unpin(slug: String, ep: Int) {
        synchronized(lock) {
            val k = PrefetchPlanner.key(slug, ep)
            if (k !in byEpisode) return
            byEpisode = byEpisode - k
            commit()
        }
    }

    private fun commit() {
        all = byEpisode.values.flatten().toHashSet()
        save()
    }

    private fun load(): Map<String, Set<String>> = try {
        if (file == null || !file.exists()) emptyMap() else decode(file.readText())
    } catch (e: Exception) {
        emptyMap()
    }

    private fun save() {
        val f = file ?: return
        try {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(encode(byEpisode))
            try {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            // best effort
        }
    }

    companion object {
        fun decode(text: String): Map<String, Set<String>> = try {
            val root = Json.parseToJsonElement(text) as? JsonObject
            val out = LinkedHashMap<String, Set<String>>()
            root?.forEach { (k, v) ->
                val arr = v as? JsonArray ?: return@forEach
                out[k] = arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
            }
            out
        } catch (e: Exception) {
            emptyMap()
        }

        fun encode(m: Map<String, Set<String>>): String =
            JsonObject(m.mapValues { (_, keys) -> JsonArray(keys.map { JsonPrimitive(it) }) }).toString()
    }
}
