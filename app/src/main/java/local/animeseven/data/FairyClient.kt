package local.animeseven.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

// FairyAnime resolver: watch id -> playback key -> player embed -> HLS master. Plain HTTP, no tokens.
// Every request must send the header "Accept: any/any" (star-slash-star): without it
// tonytonychopper answers the literal body `null` instead of the playlist.
class FairyClient(private val http: OkHttpClient) {

    private suspend fun get(url: String, referer: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url)
            .header("User-Agent", AnimeSevenClient.USER_AGENT)
            .header("Accept", "*/*")
            .header("Referer", referer)
            .build()
        try {
            http.newCall(req).execute().use { r ->
                when {
                    r.code == 403 -> throw AnimeSevenException(ErrorKind.Blocked, "403 $url")
                    r.code == 404 || r.code == 410 -> throw AnimeSevenException(ErrorKind.NotFound, "${r.code} $url")
                    !r.isSuccessful -> throw AnimeSevenException(ErrorKind.Network, "HTTP ${r.code} $url")
                    else -> r.body?.string().orEmpty()
                }
            }
        } catch (e: IOException) {
            throw AnimeSevenException(ErrorKind.Network, e.message ?: "network error", e)
        }
    }

    /** Resolve an episode (`https://fairyanime.net/watch/<w>.html`) to its HLS master; NotFound when the file is gone. */
    suspend fun resolve(episodeUrl: String): VideoSource {
        fun gone(what: String): Nothing = throw AnimeSevenException(ErrorKind.NotFound, "fairy: $what ($episodeUrl)")
        val w = FairyParsers.watchId(episodeUrl) ?: gone("no watch id")
        val js = get("${FairyParsers.HOME}/base/$w/", referer = "${FairyParsers.HOME}/watch/$w.html")
        val k = FairyParsers.parseBaseKey(js) ?: gone("no playback key")
        val html = get("${FairyParsers.STREAMING}/playback/v/$k/", referer = "${FairyParsers.HOME}/")
        val (host, vid) = FairyParsers.parsePlayback(html) ?: gone("no player embed")
        return VideoSource(manifestUrl = FairyParsers.manifestUrl(host, vid), posterUrl = null, previewVttUrl = null, status = null)
    }
}
