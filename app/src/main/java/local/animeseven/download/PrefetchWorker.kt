package local.animeseven.download

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.StreamKey
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.hls.offline.HlsDownloader
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import local.animeseven.AppContainer
import local.animeseven.container
import local.animeseven.data.Episode
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.VideoSource
import local.animeseven.player.CacheKeys
import local.animeseven.player.PlayerFactory

@UnstableApi
class PrefetchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val status = c.prefetchStatus
        var failures = 0
        try {
            val now = System.currentTimeMillis()
            val history = c.history.history.value

            // series episode lists for the recent series
            val episodes = HashMap<String, List<Episode>>()
            for ((slug, rec) in PrefetchPlanner.candidates(history, now).take(PrefetchPlanner.MAX_TOTAL)) {
                val url = rec.seriesUrl ?: continue
                try {
                    episodes[slug] = episodesOf(c, slug, url)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures++
                }
            }

            val plan = PrefetchPlanner.plan(history, episodes, now)
            for (p in plan) {
                val cur = status.statusFor(p.slug, p.ep)
                if (cur == null || cur.state != EpState.Done) {
                    status.set(p.slug, p.ep, EpStatus(EpState.Queued, updatedMs = now, playId = p.playId, url = p.url))
                }
            }

            for (p in plan) {
                if (isStopped) break
                if (status.statusFor(p.slug, p.ep)?.state == EpState.Done) continue
                if (!download(c, p)) failures++
            }

            evict(c)
        } finally {
            status.refreshTotal()
        }
        return if (failures > 0 && runAttemptCount < 3) Result.retry() else Result.success()
    }

    /** Returns true on success. Cancellation leaves the episode queued and rethrows. */
    private suspend fun download(c: AppContainer, p: PlannedEpisode): Boolean {
        val status = c.prefetchStatus
        fun mark(state: EpState, bytes: Long = 0L, percent: Float = 0f, persist: Boolean = true) =
            status.set(p.slug, p.ep, EpStatus(state, bytes, percent, System.currentTimeMillis(), p.playId, p.url), persist)

        mark(EpState.Downloading)
        var downloader: HlsDownloader? = null
        try {
            val manifest = sourceOf(c, p.slug, p.ep, p.playId, p.url).manifestUrl
            val target = downloadTarget(c, manifest)
            val factory = CacheDataSource.Factory()
                .setCache(c.mediaCache)
                .setUpstreamDataSourceFactory(PlayerFactory.dataSourceFactory(c.okHttp, null))
                .setCacheKeyFactory(CacheKeys.factory)
            val d = HlsDownloader(target.item, factory)
            downloader = d
            var lastPct = -10f
            var lastBytes = 0L
            runInterruptible(Dispatchers.IO) {
                d.download { contentLength, bytesDownloaded, percent ->
                    lastBytes = bytesDownloaded
                    if (percent - lastPct >= 2f) {
                        lastPct = percent
                        mark(EpState.Downloading, bytesDownloaded, percent, persist = false)
                    }
                }
            }
            mark(EpState.Done, lastBytes, 100f)
            status.refreshTotal()
            return true
        } catch (e: CancellationException) {
            downloader?.cancel()
            mark(EpState.Queued)
            throw e
        } catch (e: Exception) {
            downloader?.cancel()
            mark(EpState.Failed)
            return false
        }
    }

    /** FairyAnime series come from the bundled catalog (no page to fetch); 4hd from its show page; everything else from anime-seven. */
    private suspend fun episodesOf(c: AppContainer, slug: String, seriesUrl: String): List<Episode> {
        if (slug.startsWith("4hd-")) {
            return FourHdCatalog.idForSlug(slug)?.let { c.client.fourHd.series(it) }?.episodes ?: emptyList()
        }
        if (slug.startsWith("fa-")) {
            return FairyCatalog.idForSlug(slug)?.let { FairyCatalog.detail(it) }?.episodes ?: emptyList()
        }
        return c.client.seriesBySlugUrl(seriesUrl).episodes
    }

    /** Fresh video source for an episode: 4hd from its episode page (new ~3 h token), FairyAnime from its watch url, anime-seven from the play id. */
    private suspend fun sourceOf(c: AppContainer, slug: String, ep: Int, playId: Long, url: String): VideoSource {
        if (slug.startsWith("4hd-")) {
            if (url.isBlank()) throw IllegalStateException("4hd episode $slug#$ep has no page url")
            return c.client.fourHd.resolve(url)
        }
        if (slug.startsWith("fa-")) {
            val url = FairyCatalog.idForSlug(slug)?.let { FairyCatalog.detail(it) }?.episodes?.firstOrNull { it.ep == ep }?.url
                ?: throw IllegalStateException("fairy episode $slug#$ep not in catalog")
            return c.client.fairy.resolve(url)
        }
        return c.client.videoSource(playId)
    }

    /** What to download and the media playlists it consists of. */
    private class Target(val item: MediaItem, val mediaPlaylists: List<String>)

    /**
     * Master with separate audio renditions (4hd: Thai + English tracks): the master itself, limited by
     * stream keys to the best variant plus every audio track, so offline play can still switch language.
     * Otherwise (anime-seven, FairyAnime): just the best variant's media playlist, as before.
     */
    private suspend fun downloadTarget(c: AppContainer, manifest: String): Target {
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

    /** Best effort: drop cached segments of watched episodes older than the 2 most recent watched ones. */
    private suspend fun evict(c: AppContainer) {
        val status = c.prefetchStatus
        val held = status.statuses.value
            .filter { it.value.state == EpState.Done }
            .mapNotNull { (k, v) -> PrefetchPlanner.parseKey(k)?.let { it to v } }
        val victims = PrefetchPlanner.evictable(c.history.history.value, held.map { it.first })
        for ((slug, ep) in victims) {
            try {
                val st = status.statusFor(slug, ep) ?: continue
                val manifest = sourceOf(c, slug, ep, st.playId, st.url).manifestUrl
                val target = downloadTarget(c, manifest)
                var complete = true
                for (mediaUrl in target.mediaPlaylists) {
                    val text = fetchText(c, mediaUrl)
                    if (text == null) { complete = false; continue }
                    for (u in HlsPlaylists.segmentUrls(text, mediaUrl)) c.mediaCache.removeResource(CacheKeys.keyFor(u, null))
                    c.mediaCache.removeResource(mediaUrl)
                }
                if (!complete) continue
                if (manifest !in target.mediaPlaylists) c.mediaCache.removeResource(manifest)
                status.remove(slug, ep)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // keep it; try again next run
            }
        }
    }

    /** Playlist text through PngStrip -> OkHttp with no cache. */
    private suspend fun fetchText(c: AppContainer, url: String): String? = withContext(Dispatchers.IO) {
        try {
            val ds = PlayerFactory.dataSourceFactory(c.okHttp, null).createDataSource()
            DataSourceInputStream(ds, DataSpec(android.net.Uri.parse(url))).use { String(it.readBytes(), Charsets.UTF_8) }
        } catch (e: Exception) {
            null
        }
    }
}
