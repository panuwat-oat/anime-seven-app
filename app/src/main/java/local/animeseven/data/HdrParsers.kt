package local.animeseven.data

import org.jsoup.Jsoup
import java.net.URI

/** Pure text -> model functions for 123-hdr.com (WordPress halimmovies theme + 24playerhd HLS). No Android or network. */
object HdrParsers {
    /** One server button of an episode page: [number] (`data-server`), [episode] (`data-episode`), [label] (พากย์ไทย / ซับไทย). */
    data class Server(val number: Int, val episode: String, val label: String)

    /** What the episode page carries for the `halim_ajax_player` call. */
    data class EpisodePage(val nonce: String, val postId: String, val servers: List<Server>)

    /** One master variant: absolute media playlist [url], its [height] (0 if unknown) and [bandwidth]. */
    data class Variant(val url: String, val width: Int, val height: Int, val bandwidth: Int)

    private val nonceRe = Regex("""ajax_player\s*=\s*\{[^}]*"nonce"\s*:\s*"([^"]*)"""")
    private val postIdRe = Regex("""["']post_id["']\s*:\s*"?(\d+)""")
    private val serverRe = Regex(
        """<span[^>]*\bdata-post-id="\d+"[^>]*\bdata-server="(\d+)"[^>]*\bdata-episode="([^"]*)"[^>]*>(.*?)</span>""",
        setOf(RegexOption.DOT_MATCHES_ALL),
    )
    private val tagRe = Regex("""<[^>]*>""")
    private val playerIdRe = Regex("""[?&]id=([A-Za-z0-9]+)""")
    private val backupRe = Regex("""[?&]backup=(\d+)""")
    private val resolutionRe = Regex("""RESOLUTION=(\d+)x(\d+)""")
    private val bandwidthRe = Regex("""BANDWIDTH=(\d+)""")

    /**
     * Episodes (page order) from the series page's `<table id="Sequel">`: number from the second cell, url from the
     * first cell's link. No table (a movie) = one episode `เต็มเรื่อง` on [pageUrl].
     */
    fun parseEpisodes(html: String, pageUrl: String): List<Episode> {
        val rows = Jsoup.parse(html, pageUrl).select("table#Sequel tr").mapNotNull { tr ->
            val tds = tr.select("td")
            val href = tds.firstOrNull()?.selectFirst("a[href]")?.attr("abs:href")?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            href to tds.getOrNull(1)?.text()?.trim()?.toIntOrNull()
        }
        if (rows.isEmpty()) return listOf(Episode(ep = 1, playId = 0, url = pageUrl, label = "เต็มเรื่อง"))
        return rows.mapIndexed { i, (url, n) -> Episode(ep = i + 1, playId = 0, url = url, label = "ตอน ${n ?: (i + 1)}") }
    }

    /** nonce (may be empty: it is not checked), post id (each episode has its own) and the servers, deduped by number. */
    fun parseEpisodePage(html: String): EpisodePage? {
        val postId = postIdRe.find(html)?.groupValues?.get(1) ?: return null
        val nonce = nonceRe.find(html)?.groupValues?.get(1).orEmpty()
        val servers = LinkedHashMap<Int, Server>()
        for (m in serverRe.findAll(html)) {
            val n = m.groupValues[1].toIntOrNull() ?: continue
            if (n in servers) continue
            val label = tagRe.replace(m.groupValues[3], "").replace("&nbsp;", " ").trim()
            servers[n] = Server(n, m.groupValues[2], label)
        }
        if (servers.isEmpty()) return null
        return EpisodePage(nonce, postId, servers.values.toList())
    }

    /** The server whose label equals [preferred] first (the viewer's pick), then dub servers (label contains พากย์), then the rest, each group in page order. */
    fun orderServers(servers: List<Server>, preferred: String? = null): List<Server> {
        val dubFirst = servers.filter { it.label.contains("พากย์") } + servers.filterNot { it.label.contains("พากย์") }
        if (preferred.isNullOrBlank()) return dubFirst
        return dubFirst.filter { it.label == preferred } + dubFirst.filter { it.label != preferred }
    }

    /** Distinct server labels of an episode page, in page order. */
    fun serverLabels(servers: List<Server>): List<String> = servers.map { it.label }.distinct()

    /** `<iframe src="https://main.24playerhd.com/index_th.php?id=<ID>&backup=0">` -> ID and the backup flag. */
    data class PlayerRef(val id: String, val backup: Boolean)

    fun parsePlayerRef(fragment: String): PlayerRef? {
        val src = Regex("""src="([^"]*)"""").find(fragment)?.groupValues?.get(1)?.replace("&amp;", "&") ?: return null
        val id = playerIdRe.find(src)?.groupValues?.get(1) ?: return null
        return PlayerRef(id, backupRe.find(src)?.groupValues?.get(1) == "1")
    }

    /** Master playlist of a player id (`/newplaylist_g/` for the backup stream). */
    fun masterUrl(ref: PlayerRef, host: String = HdrClient.PLAYER_HOST): String {
        val dir = if (ref.backup) "newplaylist_g" else "newplaylist"
        return "$host/$dir/${ref.id}/${ref.id}.m3u8"
    }

    /** Whether [path] is the (malformed) master playlist of 24playerhd. */
    fun isMasterPath(path: String): Boolean = masterPathRe.matches(path)
    private val masterPathRe = Regex("""/newplaylist(_g)?/[^/]+/[^/]+\.m3u8""")

    /**
     * Variants of a malformed master (body repeated, CRLF and LF mixed, no newline before the second copy):
     * split lines, trim `\r`, cut every URI line at the first `#`, resolve against [baseUrl], dedupe by url.
     */
    fun parseMasterVariants(text: String, baseUrl: String): List<Variant> {
        val out = LinkedHashMap<String, Variant>()
        var pending: String? = null
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                pending = line
                continue
            }
            if (line.startsWith("#")) continue
            val uri = line.substringBefore('#').trim()
            if (uri.isEmpty()) continue
            val inf = pending
            pending = null
            val abs = try { URI(baseUrl).resolve(uri).toString() } catch (e: Exception) { continue }
            if (abs in out) continue
            val res = inf?.let { resolutionRe.find(it) }
            out[abs] = Variant(
                abs,
                res?.groupValues?.get(1)?.toIntOrNull() ?: 0,
                res?.groupValues?.get(2)?.toIntOrNull() ?: 0,
                inf?.let { bandwidthRe.find(it) }?.groupValues?.get(1)?.toIntOrNull() ?: 0,
            )
        }
        return out.values.toList()
    }

    /** A well-formed master playlist built from [variants]; null when there are none. */
    fun sanitizeMaster(text: String, baseUrl: String): String? {
        val vs = parseMasterVariants(text, baseUrl)
        if (vs.isEmpty()) return null
        return buildString {
            append("#EXTM3U\n")
            for (v in vs) {
                append("#EXT-X-STREAM-INF:BANDWIDTH=").append(v.bandwidth)
                if (v.height > 0) append(",RESOLUTION=").append(v.width).append('x').append(v.height)
                append('\n').append(v.url).append('\n')
            }
        }
    }
}
