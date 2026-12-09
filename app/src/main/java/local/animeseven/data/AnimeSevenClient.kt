package local.animeseven.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class AnimeSevenClient(context: Context) {
    private val cfFetcher = CfWebFetcher(context)

    val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(WebViewCookieJar())
        .dns(Ipv4FirstDns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private class Page(val code: Int, val body: String)

    private suspend fun rawGet(url: String, referer: String? = null): Page = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "th,en;q=0.8")
            .apply { if (referer != null) header("Referer", referer) }
            .build()
        try {
            http.newCall(req).execute().use { r -> Page(r.code, r.body?.string().orEmpty()) }
        } catch (e: IOException) {
            throw AnimeSevenException(ErrorKind.Network, e.message ?: "network error", e)
        }
    }

    /** GET and map status codes to typed errors. */
    private suspend fun get(url: String, referer: String? = null): String {
        val p = rawGet(url, referer)
        if (Parsers.isCloudflareChallenge(p.code, p.body)) {
            throw AnimeSevenException(ErrorKind.Blocked, "Cloudflare challenge at $url")
        }
        return when {
            p.code == 404 -> throw AnimeSevenException(ErrorKind.NotFound, "404 $url")
            p.code == 403 -> throw AnimeSevenException(ErrorKind.Blocked, "403 $url")
            p.code !in 200..299 -> throw AnimeSevenException(ErrorKind.Network, "HTTP ${p.code} $url")
            else -> p.body
        }
    }

    /** OkHttp first; on a Cloudflare challenge fall back to the hidden WebView. */
    private suspend fun getWithCfFallback(url: String): String {
        val p = rawGet(url)
        if (Parsers.isCloudflareChallenge(p.code, p.body)) return cfFetcher.fetch(url)
        return when {
            p.code == 404 -> throw AnimeSevenException(ErrorKind.NotFound, "404 $url")
            p.code == 403 -> cfFetcher.fetch(url)
            p.code !in 200..299 -> throw AnimeSevenException(ErrorKind.Network, "HTTP ${p.code} $url")
            else -> p.body
        }
    }

    suspend fun home(): List<SeriesCard> = Parsers.parseSeriesCards(get("$BASE/"))

    /** 4hd.me (Western series, Thai dub) resolver; shares this OkHttp. */
    val fourHd = FourHdClient(http)

    /** 123-hdr.com resolver; shares this OkHttp. */
    val hdr = HdrClient(http)

    /** FairyAnime (Thai dub) resolver; shares this OkHttp. */
    val fairy = FairyClient(http)

    /** Last good series details on disk: a downloaded episode can still be opened offline. */
    val seriesStore = SeriesStore(java.io.File(context.filesDir, "series"))

    /** Live series details; when that fails (offline, site down) the last good copy saved on this device. */
    suspend fun series(id: Int): SeriesDetail = try {
        fetchSeries(id).also { if (!YtCatalog.isYt(id) && !FairyCatalog.isFairy(id)) seriesStore.save(it) }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        seriesStore.load(id) ?: throw e
    }

    private suspend fun fetchSeries(id: Int): SeriesDetail = when {
        FairyCatalog.isFairy(id) -> FairyCatalog.detail(id) ?: throw AnimeSevenException(ErrorKind.NotFound, "no fairy series $id")
        FourHdCatalog.isFourHd(id) -> fourHd.series(id)
        HdrCatalog.isHdr(id) -> hdr.series(id)
        else -> YtCatalog.detail(id) ?: Parsers.parseSeriesDetail(get("$BASE/$id/"), fallbackId = id)
    }

    suspend fun seriesBySlugUrl(url: String): SeriesDetail {
        val id = Regex("""anime-seven\.com/(\d+)/?""").find(url)?.groupValues?.get(1)?.toIntOrNull()
        return Parsers.parseSeriesDetail(get(url), fallbackId = id)
    }

    suspend fun search(query: String): List<SeriesCard> {
        val url = "$BASE/index.php".toHttpUrl().newBuilder().addQueryParameter("search", query).build().toString()
        return Parsers.parseSeriesCards(getWithCfFallback(url))
    }

    suspend fun playerUrls(playId: Long): List<String> {
        val html = get("$BASE/playervy/$playId", referer = "$BASE/playery/$playId")
        return Parsers.parsePlayerUrls(html)
    }

    suspend fun videoSource(playId: Long): VideoSource {
        val players = playerUrls(playId)
        val nya = players.firstOrNull { it.contains("nya.animenani.com") }
            ?: throw AnimeSevenException(ErrorKind.NotFound, "no nya player for play $playId (found ${players.size} other)")
        return Parsers.parseEmbed(get(nya, referer = "$BASE/"))
    }

    companion object {
        const val BASE = Parsers.BASE
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 16; MBH-N49) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Mobile Safari/537.36"

        /** Referer the player must send to cat.animenani.com. */
        const val VIDEO_REFERER = "https://nya.animenani.com/"
    }
}
