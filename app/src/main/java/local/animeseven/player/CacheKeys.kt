package local.animeseven.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheKeyFactory

/**
 * Cache keys for the media cache.
 *
 * 4hd (plasmacdn) puts a fresh ~3 h token in the query of every URL (`?t=…&s=…&e=10800…`) while the
 * path stays the same across resolves (verified 2026-11-30: two resolves of the same episode gave
 * identical paths). Keying segments by path lets a prefetched episode be found again when it is
 * played with a new token. Playlists keep their full URL: an old playlist lists segment URLs with an
 * expired token, so it must never be served from the cache.
 *
 * 123-hdr segments (`/file/hls<N>/<hash>_1080/<hash>-<i>.webp?s=…`) are served from rotating hosts, so they are
 * keyed by path alone: `hdr:<path>`.
 */
@UnstableApi
object CacheKeys {
    private val HDR_SEGMENT = Regex("""/file/hls\d+/.+\.webp""")

    /** Stable key for [uri], or null to fall back to the default (DataSpec key, else the full URL). */
    fun stableKey(uri: String): String? {
        val u = try { java.net.URI(uri) } catch (e: Exception) { return null }
        val host = u.host ?: return null
        if (HDR_SEGMENT.matches(u.rawPath.orEmpty())) return "hdr:${u.rawPath}"
        if (!host.endsWith("plasmacdn.com")) return null
        val path = u.rawPath ?: return null
        if (path.endsWith(".m3u8")) return null
        return "plasma:$path"
    }

    fun keyFor(uri: String, specKey: String?): String = stableKey(uri) ?: specKey ?: uri

    val factory = CacheKeyFactory { spec -> keyFor(spec.uri.toString(), spec.key) }
}
