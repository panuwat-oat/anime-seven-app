package local.animeseven.download

import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.StreamKey
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.hls.offline.HlsDownloader
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import local.animeseven.AppContainer
import local.animeseven.data.ErrorKind
import local.animeseven.data.AnimeSevenException
import local.animeseven.data.FairyCatalog
import local.animeseven.data.VideoSource
import local.animeseven.player.CacheKeys
import local.animeseven.player.PlayerFactory
import java.io.IOException

/**
 * Downloading one episode into the media cache and removing it again. Shared by the automatic
 * prefetch ([PrefetchWorker]) and manual downloads ([ManualDownloadWorker]).
 */
@UnstableApi
object EpisodeDownloader {

    /** What to download and the media playlists it consists of. */
    class Target(val item: MediaItem, val mediaPlaylists: List<String>)

    /** [keys] = every cache key of the episode (master + media playlists + segments), used for pinning. */
    class Result(val bytes: Long, val keys: Set<String>, val uri: String)

    /**
     * Downloads [p] into the media cache. [onProgress] gets (bytes, percent 0..100) at least every 2 %.
     * Throws on failure (see [errorReason]); on cancellation the partial download is cancelled and the
     * [CancellationException] rethrown.
     */
    suspend fun download(c: AppContainer, p: PlannedEpisode, onProgress: (Long, Float) -> Unit): Result {
        val manifest = sourceOf(c, p.slug, p.ep, p.playId, p.url).manifestUrl
        val target = downloadTarget(c, manifest)
        val keys = cacheKeys(c, manifest, target) ?: throw IOException("playlist unavailable")
        val factory = CacheDataSource.Factory()
            .setCache(c.mediaCache)
            .setUpstreamDataSourceFactory(PlayerFactory.dataSourceFactory(c.okHttp, null))
            .setCacheKeyFactory(CacheKeys.factory)
        val d = HlsDownloader(target.item, factory)
        var lastPct = -10f
        var lastBytes = 0L
        try {
            runInterruptible(Dispatchers.IO) {
                d.download { _, bytesDownloaded, percent ->
                    lastBytes = bytesDownloaded
                    if (percent - lastPct >= 2f) {
                        lastPct = percent
                        onProgress(bytesDownloaded, percent)
                    }
                }
            }
        } catch (e: Throwable) {
            d.cancel()
            throw e
        }
        return Result(lastBytes, keys, target.item.localConfiguration?.uri?.toString() ?: manifest)
    }

    /** Cache keys of an episode: master, media playlists (full URL) and every segment ([CacheKeys.keyFor]). Null if a playlist can't be read. */
    suspend fun cacheKeys(c: AppContainer, manifest: String, target: Target): Set<String>? {
        val keys = LinkedHashSet<String>()
        keys += manifest
        for (mediaUrl in target.mediaPlaylists) {
            val text = fetchText(c, mediaUrl) ?: return null
            keys += mediaUrl
            for (u in HlsPlaylists.segmentUrls(text, mediaUrl)) keys += CacheKeys.keyFor(u, null)
        }
        return keys
    }

    /** Fresh video source for an episode: 4hd from its episode page (new ~3 h token), FairyAnime from its watch url, anime-seven from the play id. */
    suspend fun sourceOf(c: AppContainer, slug: String, ep: Int, playId: Long, url: String): VideoSource {
        if (slug.startsWith("4hd-")) {
            if (url.isBlank()) throw IllegalStateException("4hd episode $slug#$ep has no page url")
            return c.client.fourHd.resolve(url)
        }
        if (slug.startsWith("hdr-")) {
            if (url.isBlank()) throw IllegalStateException("123-hdr episode $slug#$ep has no page url")
            return c.client.hdr.resolve(url)
        }
        if (slug.startsWith("fa-")) {
            val watchUrl = FairyCatalog.idForSlug(slug)?.let { FairyCatalog.detail(it) }?.episodes?.firstOrNull { it.ep == ep }?.url
                ?: throw IllegalStateException("fairy episode $slug#$ep not in catalog")
            return c.client.fairy.resolve(watchUrl)
        }
        return c.client.videoSource(playId)
    }

    /**
     * Master with separate audio renditions (4hd: Thai + English tracks): the master itself, limited by
     * stream keys to the best variant plus every audio track, so offline play can still switch language.
     * Otherwise (anime-seven, FairyAnime): just the best variant's media playlist, as before.
     */
    suspend fun downloadTarget(c: AppContainer, manifest: String): Target {
        val text = fetchText(c, manifest) ?: return Target(MediaItem.fromUri(manifest), listOf(manifest))
        if (!HlsPlaylists.isMaster(text)) return Target(MediaItem.fromUri(manifest), listOf(manifest))
        val mv = try {
            HlsPlaylistParser().parse(android.net.Uri.parse(manifest), text.byteInputStream()) as? HlsMultivariantPlaylist
        } catch (e: Exception) {
            null
        }
        if (mv == null || mv.audios.isEmpty() || mv.variants.isEmpty()) {
            val best = HlsPlaylists.bestVariant(text, manifest) ?: manifest
            return Target(MediaItem.fromUri(best), listOf(best))
        }
        val bi = mv.variants.indices.maxBy { mv.variants[it].format.bitrate }
        val keys = listOf(StreamKey(HlsMultivariantPlaylist.GROUP_INDEX_VARIANT, bi)) +
            mv.audios.indices.map { StreamKey(HlsMultivariantPlaylist.GROUP_INDEX_AUDIO, it) }
        val item = MediaItem.Builder().setUri(manifest).setMimeType(MimeTypes.APPLICATION_M3U8).setStreamKeys(keys).build()
        val playlists = listOf(mv.variants[bi].url.toString()) + mv.audios.mapNotNull { it.url?.toString() }
        return Target(item, playlists)
    }

    /**
     * Drops an episode's cached data and its status. Manually downloaded episodes are removed by their
     * pinned keys (works offline); others by re-resolving the source and walking its playlists.
     * Returns false (and keeps everything) when that failed.
     */
    suspend fun removeEpisode(c: AppContainer, slug: String, ep: Int): Boolean {
        val status = c.prefetchStatus
        val pinned = c.pins.keysOf(slug, ep)
        if (pinned.isNotEmpty()) {
            for (k in pinned) c.mediaCache.removeResource(k)
            c.pins.unpin(slug, ep)
            status.remove(slug, ep)
            return true
        }
        return try {
            val st = status.statusFor(slug, ep) ?: return true
            val manifest = sourceOf(c, slug, ep, st.playId, st.url).manifestUrl
            val target = downloadTarget(c, manifest)
            var complete = true
            for (mediaUrl in target.mediaPlaylists) {
                val text = fetchText(c, mediaUrl)
                if (text == null) { complete = false; continue }
                for (u in HlsPlaylists.segmentUrls(text, mediaUrl)) c.mediaCache.removeResource(CacheKeys.keyFor(u, null))
                c.mediaCache.removeResource(mediaUrl)
            }
            if (!complete) return false
            if (manifest !in target.mediaPlaylists) c.mediaCache.removeResource(manifest)
            status.remove(slug, ep)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /** Playlist text through PngStrip -> OkHttp with no cache. */
    suspend fun fetchText(c: AppContainer, url: String): String? = withContext(Dispatchers.IO) {
        try {
            val ds = PlayerFactory.dataSourceFactory(c.okHttp, null).createDataSource()
            DataSourceInputStream(ds, DataSpec(android.net.Uri.parse(url))).use { String(it.readBytes(), Charsets.UTF_8) }
        } catch (e: Exception) {
            null
        }
    }

    /** User-facing Thai reason for a failed download. */
    fun errorReason(e: Throwable): String {
        var t: Throwable? = e
        var depth = 0
        var network = false
        while (t != null && depth++ < 8) {
            if (t is HttpDataSource.InvalidResponseCodeException && (t.responseCode == 404 || t.responseCode == 410)) return GONE
            if (t is AnimeSevenException) {
                if (t.kind == ErrorKind.NotFound) return GONE
                if (t.kind == ErrorKind.Network) network = true
            }
            if (t is IOException) network = true
            t = t.cause
        }
        if (e is IllegalStateException && e.message?.contains("not in catalog") == true) return GONE
        return if (network) "เน็ตหลุด" else "โหลดไม่สำเร็จ"
    }

    const val GONE = "ไฟล์ต้นทางหายแล้ว"
}
