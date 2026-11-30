package local.animeseven.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * 4hd.me (Western series, Thai dub): show page -> seasons/episodes, episode page -> master.m3u8.
 * Every request must use the same User-Agent the player later uses: the m3u8 token is bound to it.
 */
class FourHdClient(private val http: OkHttpClient) {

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
        // User-Agent only: the m3u8 token is bound to the request headers of the /dl call (an extra
        // Accept-Language there makes every playlist request 403), and the player sends just the UA.
        .header("User-Agent", AnimeSevenClient.USER_AGENT)
        .apply { if (referer != null) header("Referer", referer) }

    private suspend fun get(url: String, referer: String? = null, ajax: Boolean = false): String =
        call(builder(url, referer).apply { if (ajax) header("X-Requested-With", "XMLHttpRequest") }.build())

    private suspend fun post(url: String, form: Map<String, String>, referer: String): String {
        val body = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        return call(builder(url, referer).post(body).build())
    }

    /** A catalog series with its seasons/episodes read live from the show page. */
    suspend fun series(id: Int): SeriesDetail {
        val base = FourHdCatalog.detail(id) ?: throw AnimeSevenException(ErrorKind.NotFound, "no 4hd series $id")
        val seasons = FourHdParsers.parseShowPage(get(base.pageUrl))
        if (seasons.isEmpty()) throw AnimeSevenException(ErrorKind.Parse, "no seasons on ${base.pageUrl}")
        return withEpisodes(base, seasons)
    }

    /** Resolve an episode page to its master.m3u8 (valid ~3 h, bound to the User-Agent): call again on every play. */
    suspend fun resolve(episodeUrl: String): VideoSource {
        fun fail(what: String): Nothing = throw AnimeSevenException(ErrorKind.NotFound, "4hd: $what ($episodeUrl)")
        val opt = FourHdParsers.parsePlayerOption(get(episodeUrl, referer = "$HOME/")) ?: fail("no player option")
        val ajax = post(
            "$HOME/wp-admin/admin-ajax.php",
            mapOf("action" to "doo_player_ajax", "post" to opt.post, "nume" to opt.nume, "type" to opt.type),
            referer = "$HOME/",
        )
        val embed = FourHdParsers.parseEmbedUrl(ajax) ?: fail("no embed_url")
        val ids = FourHdParsers.parseEmbedIds(embed) ?: fail("no embed ids in $embed")
        val sources = FourHdParsers.parseSources(
            get("$PLAYER_HOST/ajax/serie/get_sources/${ids.id}/${ids.ep}/s3", referer = embed, ajax = true),
        ) ?: fail("no plasma source")
        val code = FourHdParsers.parsePlasmaCode(sources) ?: fail("no plasma code in $sources")
        val dl = post(
            "$PLASMA_HOST/dl",
            mapOf("op" to "embed", "file_code" to code, "auto" to "1", "referer" to "$PLAYER_HOST/"),
            referer = sources,
        )
        val m3u8 = FourHdParsers.parseMasterUrl(dl) ?: fail("no m3u8 in plasma response")
        return VideoSource(manifestUrl = m3u8, posterUrl = null, previewVttUrl = null, status = null)
    }

    companion object {
        const val HOME = "https://4hd.me"
        const val PLAYER_HOST = "https://4hd.player-247.com"
        const val PLASMA_HOST = "https://plasmaplayer.com"

        /** Episodes numbered 1..N across seasons; season index 1-based. */
        fun withEpisodes(base: SeriesDetail, seasons: List<FourHdParsers.ParsedSeason>): SeriesDetail {
            val eps = ArrayList<Episode>()
            seasons.forEachIndexed { si, se ->
                val name = se.name.ifBlank { "ซีซั่น ${si + 1}" }
                se.episodes.forEachIndexed { ei, (n, url) ->
                    eps += Episode(
                        ep = eps.size + 1, playId = 0, url = url,
                        season = si + 1, label = "$name ตอน ${if (n > 0) n else ei + 1}",
                    )
                }
            }
            return base.copy(
                episodes = eps,
                seasons = seasons.mapIndexed { i, s -> Season(s.name.ifBlank { "ซีซั่น ${i + 1}" }, false) },
            )
        }
    }
}
