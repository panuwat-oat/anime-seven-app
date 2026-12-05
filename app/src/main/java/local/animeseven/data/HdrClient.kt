package local.animeseven.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * 123-hdr.com (series + movies, Thai dub / sub): series page -> episodes, episode page -> halim ajax player -> 24playerhd master.
 * The master itself is malformed; [local.animeseven.player.PngStripDataSource] cleans it up when the player (or a download) loads it.
 */
class HdrClient(private val http: OkHttpClient) {

    private suspend fun call(req: Request): String = withContext(Dispatchers.IO) {
        try {
            http.newCall(req).execute().use { r ->
                when {
                    r.code == 404 -> throw AnimeSevenException(ErrorKind.NotFound, "404 ${req.url}")
                    r.code == 403 -> throw AnimeSevenException(ErrorKind.Blocked, "403 ${req.url}")
                    !r.isSuccessful -> throw AnimeSevenException(ErrorKind.Network, "HTTP ${r.code} ${req.url}")
                    else -> r.body?.string().orEmpty()
                }
            }
        } catch (e: IOException) {
            throw AnimeSevenException(ErrorKind.Network, e.message ?: "network error", e)
        }
    }

    private fun builder(url: String, referer: String?) = Request.Builder().url(url)
        .header("User-Agent", AnimeSevenClient.USER_AGENT)
        .apply { if (referer != null) header("Referer", referer) }

    /** A catalog series with its episodes read live from its page. */
    suspend fun series(id: Int): SeriesDetail {
        val base = HdrCatalog.detail(id) ?: throw AnimeSevenException(ErrorKind.NotFound, "no 123-hdr series $id")
        val eps = HdrParsers.parseEpisodes(call(builder(base.pageUrl, "$HOME/").build()), base.pageUrl)
        return base.copy(episodes = eps)
    }

    /**
     * Resolve an episode page to a playable stream: the [preferred] server label first (the viewer's pick), then the dub, then the others when one fails.
     * The returned manifest is the (malformed) 24playerhd master; [VideoSource.audioLabel] is the server's label.
     */
    suspend fun resolve(episodeUrl: String, preferred: String? = null): VideoSource {
        val page = HdrParsers.parseEpisodePage(call(builder(episodeUrl, "$HOME/").build()))
            ?: throw AnimeSevenException(ErrorKind.NotFound, "123-hdr: no player servers ($episodeUrl)")
        var last: AnimeSevenException? = null
        var allNetwork = true
        for (server in HdrParsers.orderServers(page.servers, preferred)) {
            try {
                return resolveServer(episodeUrl, page, server).copy(serverLabels = HdrParsers.serverLabels(page.servers))
            } catch (e: CancellationException) {
                throw e
            } catch (e: AnimeSevenException) {
                last = e
                if (e.kind != ErrorKind.Network) allNetwork = false
            }
        }
        if (last != null && allNetwork) throw last
        throw AnimeSevenException(ErrorKind.NotFound, "123-hdr: no working server ($episodeUrl): ${last?.message}", last)
    }

    private suspend fun resolveServer(episodeUrl: String, page: HdrParsers.EpisodePage, server: HdrParsers.Server): VideoSource {
        fun fail(what: String): Nothing =
            throw AnimeSevenException(ErrorKind.NotFound, "123-hdr: $what (server ${server.number}, $episodeUrl)")
        val body = FormBody.Builder()
            .add("action", "halim_ajax_player").add("nonce", page.nonce).add("episode", server.episode)
            .add("server", server.number.toString()).add("postid", page.postId).build()
        val fragment = call(builder("$HOME/api/get.php", episodeUrl).header("X-Requested-With", "XMLHttpRequest").post(body).build())
        val ref = HdrParsers.parsePlayerRef(fragment) ?: fail("no player id")
        val master = HdrParsers.masterUrl(ref)
        if (HdrParsers.parseMasterVariants(call(builder(master, null).build()), master).isEmpty()) fail("empty master")
        return VideoSource(manifestUrl = master, posterUrl = null, previewVttUrl = null, status = null, audioLabel = server.label)
    }

    companion object {
        const val HOME = "https://www.123-hdr.com"
        const val PLAYER_HOST = "https://main.24playerhd.com"
    }
}
