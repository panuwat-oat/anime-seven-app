package local.animeseven.download

import local.animeseven.data.Episode
import local.animeseven.sync.Record

/** One episode the prefetcher wants in the cache. */
/** [url] = episode page (4hd / FairyAnime resolve from it; anime-seven uses [playId]). */
data class PlannedEpisode(val slug: String, val ep: Int, val playId: Long, val url: String = "")

/** Pure planning logic (no Android) so it can be unit tested on the JVM. */
object PrefetchPlanner {
    const val RECENT_DAYS = 14L
    const val NEXT_COUNT = 3
    const val MAX_TOTAL = 8
    const val KEEP_WATCHED = 2

    /** Series whose records are recent enough to be worth prefetching, most recent first. */
    fun candidates(history: Map<String, Record>, now: Long): List<Pair<String, Record>> {
        val cutoff = now - RECENT_DAYS * 24L * 60 * 60 * 1000
        return history.entries
            .filter { (_, r) -> !r.deleted && r.updated >= cutoff && r.seriesUrl?.let { u -> "youtube.com" in u } != true }
            .sortedByDescending { it.value.updated }
            .map { it.key to it.value }
    }

    /**
     * Queue of episodes to download. For each recent series (newest first): the current episode
     * if it is not finished, then the next [NEXT_COUNT] episodes after it. Already watched
     * episodes are skipped. At most [MAX_TOTAL] in total.
     */
    fun plan(
        history: Map<String, Record>,
        episodesBySlug: Map<String, List<Episode>>,
        now: Long,
        maxTotal: Int = MAX_TOTAL,
        /** Episodes to leave out entirely (e.g. downloaded by hand); they do not count towards [maxTotal]. */
        exclude: (slug: String, ep: Int) -> Boolean = { _, _ -> false },
    ): List<PlannedEpisode> {
        val out = ArrayList<PlannedEpisode>()
        for ((slug, rec) in candidates(history, now)) {
            val eps = episodesBySlug[slug]?.sortedBy { it.ep } ?: continue
            val watched = rec.watched.toSet()
            val current = rec.ep
            val wanted = ArrayList<Episode>()
            if (!rec.done) eps.firstOrNull { it.ep == current }?.let { wanted += it }
            wanted += eps.filter { it.ep > current }.take(NEXT_COUNT)
            for (e in wanted) {
                if (e.ep in watched) continue
                if (exclude(slug, e.ep)) continue
                if (out.size >= maxTotal) return out
                out += PlannedEpisode(slug, e.ep, e.playId, e.url)
            }
        }
        return out
    }

    /**
     * Of the episodes we hold downloaded, those that may be dropped from the cache: watched and
     * older than the [KEEP_WATCHED] most recent (highest numbered) watched episodes of the series.
     * A series that is gone from the history (or deleted) is left to the LRU evictor.
     */
    fun evictable(history: Map<String, Record>, held: Collection<Pair<String, Int>>): List<Pair<String, Int>> {
        return held.filter { (slug, ep) ->
            val rec = history[slug] ?: return@filter false
            if (rec.deleted) return@filter false
            val watched = rec.watched
            if (ep !in watched) return@filter false
            val keep = watched.sortedDescending().take(KEEP_WATCHED)
            ep !in keep
        }
    }

    /** Finished downloads the prefetcher may manage: everything except what the user downloaded by hand. */
    fun autoHeld(statuses: Map<String, EpStatus>): List<Pair<String, Int>> =
        statuses.filter { (_, v) -> v.state == EpState.Done && !v.manual }.mapNotNull { (k, _) -> parseKey(k) }

    fun key(slug: String, ep: Int): String = "$slug#$ep"

    fun parseKey(key: String): Pair<String, Int>? {
        val i = key.lastIndexOf('#')
        if (i <= 0) return null
        val ep = key.substring(i + 1).toIntOrNull() ?: return null
        return key.substring(0, i) to ep
    }
}

/** Minimal HLS playlist helpers (pure). */
object HlsPlaylists {
    fun isMaster(text: String): Boolean = text.contains("#EXT-X-STREAM-INF")

    /** Highest-BANDWIDTH variant of a master playlist, resolved against [baseUrl]; null if none. */
    fun bestVariant(text: String, baseUrl: String): String? {
        var best: String? = null
        var bestBw = -1L
        val lines = text.lines().map { it.trim() }
        for ((i, line) in lines.withIndex()) {
            if (!line.startsWith("#EXT-X-STREAM-INF")) continue
            val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val uri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            if (bw > bestBw) {
                bestBw = bw
                best = resolve(baseUrl, uri)
            }
        }
        return best
    }

    /** Segment URLs (and fMP4 init segments) of a media playlist, resolved against [baseUrl]. */
    fun segmentUrls(text: String, baseUrl: String): List<String> {
        val out = LinkedHashSet<String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-MAP")) {
                Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)?.let { out += resolve(baseUrl, it) }
            } else if (!line.startsWith("#")) {
                out += resolve(baseUrl, line)
            }
        }
        return out.toList()
    }

    fun resolve(baseUrl: String, ref: String): String = try {
        java.net.URI(baseUrl).resolve(ref).toString()
    } catch (e: Exception) {
        if (ref.startsWith("http")) ref else baseUrl.substringBeforeLast('/') + "/" + ref
    }
}
