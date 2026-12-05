package local.animeseven.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Last good [SeriesDetail] of the most recently opened series, kept on disk so a downloaded episode can still be opened
 * and played with no network (the live series fetch fails offline). Same idea as the desktop `seriesCache.ts`.
 */
class SeriesStore(private val dir: File, private val max: Int = 24) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val lock = Any()

    private fun file(id: Int) = File(dir, "$id.json")

    fun load(id: Int): SeriesDetail? = synchronized(lock) {
        try {
            file(id).takeIf { it.isFile }?.readText()?.let { json.decodeFromString<SeriesDetail>(it) }
        } catch (_: Exception) {
            null
        }
    }

    fun save(d: SeriesDetail) = synchronized(lock) {
        try {
            dir.mkdirs()
            val tmp = File(dir, "${d.id}.json.tmp")
            tmp.writeText(json.encodeToString(d))
            if (!tmp.renameTo(file(d.id))) {
                file(d.id).delete()
                tmp.renameTo(file(d.id))
            }
            file(d.id).setLastModified(System.currentTimeMillis())
            // keep the newest [max]
            dir.listFiles { f -> f.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(max)
                ?.forEach { it.delete() }
        } catch (_: Exception) {
            // disk full / unavailable: offline open just won't work for this series
        }
    }
}
