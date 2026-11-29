package local.animeseven.ui

import local.animeseven.data.AnimeSevenClient
import local.animeseven.data.SeriesDetail
import java.util.concurrent.ConcurrentHashMap

/** In-memory cache of series pages (posters for the home list, instant series page re-open). */
object SeriesCache {
    private val map = ConcurrentHashMap<Int, SeriesDetail>()

    fun peek(id: Int): SeriesDetail? = map[id]

    /** Cached copy if there is one, otherwise fetch. */
    suspend fun get(client: AnimeSevenClient, id: Int): SeriesDetail = map[id] ?: fetch(client, id)

    /** Always hits the network and refreshes the cache. */
    suspend fun fetch(client: AnimeSevenClient, id: Int): SeriesDetail {
        val d = client.series(id)
        map[id] = d
        return d
    }
}
