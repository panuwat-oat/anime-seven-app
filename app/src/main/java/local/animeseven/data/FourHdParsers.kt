package local.animeseven.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup

/** Pure text -> model functions for 4hd.me (WordPress DooPlay + nanaplayer + plasmaplayer). No Android or network. */
object FourHdParsers {
    /** One season of a show page: its title ("ซีซั่น 1") and episodes (number within the season, page URL). */
    class ParsedSeason(val name: String, val episodes: List<Pair<Int, String>>)

    /** `data-*` of the `dooplay_player_option` item on an episode page. */
    data class PlayerOption(val type: String, val post: String, val nume: String)

    /** Id and episode number taken out of `https://4hd.player-247.com/tv/<id>/<ep>`. */
    data class EmbedIds(val id: String, val ep: String)

    private val numerando = Regex("""^\s*(\d+)\s*-\s*(\d+)\s*$""")
    private val embedIdsRe = Regex("""/tv/(\d+)/(\d+)""")
    private val plasmaCodeRe = Regex("""/e/([A-Za-z0-9]+)""")
    private val m3u8Re = Regex("""file\s*:\s*["'](https?://[^"']+\.m3u8[^"']*)["']""")
    private val packedTail = Regex("""^,\s*(\d+)\s*,\s*(\d+)\s*,\s*'""")
    private val token = Regex("""\b\w+\b""")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Seasons (page order) with their episodes, from the show page. */
    fun parseShowPage(html: String): List<ParsedSeason> {
        val doc = Jsoup.parse(html)
        return doc.select("#seasons .se-c").mapNotNull { se ->
            val name = se.selectFirst(".se-q .title")?.ownText()?.trim().orEmpty()
            val eps = se.select("li").mapNotNull { li ->
                val href = li.selectFirst(".episodiotitle a[href]")?.attr("href")?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val n = li.selectFirst(".numerando")?.text()?.let { numerando.find(it) }?.groupValues?.get(2)?.toIntOrNull()
                (n ?: 0) to href
            }
            if (eps.isEmpty()) null else ParsedSeason(name, eps)
        }
    }

    /** The first Thai-dub (else first) player option of an episode page; trailers are skipped. */
    fun parsePlayerOption(html: String): PlayerOption? {
        val opts = Jsoup.parse(html).select("li.dooplay_player_option")
            .filter { it.hasAttr("data-post") && it.attr("data-nume") != "trailer" }
        val pick = opts.firstOrNull { it.selectFirst(".title")?.text()?.contains("พากย์ไทย") == true } ?: opts.firstOrNull()
        return pick?.let { PlayerOption(it.attr("data-type").ifBlank { "tv" }, it.attr("data-post"), it.attr("data-nume")) }
    }

    /** `{"embed_url":"https://4hd.player-247.com/tv/796511/1",...}` -> embed url. */
    fun parseEmbedUrl(body: String): String? =
        runCatching { json.parseToJsonElement(body).jsonObject["embed_url"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            ?.takeIf { it.isNotBlank() }

    fun parseEmbedIds(embedUrl: String): EmbedIds? =
        embedIdsRe.find(embedUrl)?.let { EmbedIds(it.groupValues[1], it.groupValues[2]) }

    /** get_sources JSON -> `https://plasmaplayer.com/e/<code>`. */
    fun parseSources(body: String): String? =
        runCatching { json.parseToJsonElement(body).jsonObject["sources"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            ?.takeIf { it.startsWith("http") }

    fun parsePlasmaCode(plasmaUrl: String): String? = plasmaCodeRe.find(plasmaUrl)?.groupValues?.get(1)

    private const val DIGITS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"

    private fun baseN(s: String, radix: Int): Int? {
        var n = 0L
        for (ch in s) {
            val d = DIGITS.indexOf(ch)
            if (d < 0 || d >= radix) return null
            n = n * radix + d
            if (n > Int.MAX_VALUE) return null
        }
        return n.toInt()
    }

    /**
     * Unpacks every Dean Edwards `eval(function(p,a,c,k,e,d){...}('PAYLOAD',BASE,COUNT,'k1|k2|...'.split('|')...))`
     * in [html] and returns the unpacked sources joined by newlines (empty if there is none).
     */
    fun unpack(html: String): String {
        val out = StringBuilder()
        var from = 0
        while (true) {
            val at = html.indexOf("}('", from)
            if (at < 0) break
            from = at + 3
            val payloadEnd = endOfQuoted(html, from) ?: continue
            val payload = unescapeJs(html.substring(from, payloadEnd))
            val tailText = html.substring(payloadEnd + 1, minOf(html.length, payloadEnd + 40))
            val tail = packedTail.find(tailText) ?: continue
            val radix = tail.groupValues[1].toInt()
            val count = tail.groupValues[2].toInt()
            val kStart = payloadEnd + 1 + tail.value.length
            val kEnd = endOfQuoted(html, kStart) ?: continue
            val dict = unescapeJs(html.substring(kStart, kEnd)).split('|')
            if (radix !in 2..62) continue
            out.append(substitute(payload, radix, minOf(count, dict.size), dict)).append('\n')
            from = kEnd
        }
        return out.toString()
    }

    private fun substitute(payload: String, radix: Int, count: Int, dict: List<String>): String =
        token.replace(payload) { m ->
            val n = baseN(m.value, radix)
            if (n != null && n < count && dict[n].isNotEmpty()) dict[n] else m.value
        }

    /** Index of the closing single quote of a JS string whose body starts at [start], or null. */
    private fun endOfQuoted(s: String, start: Int): Int? {
        var i = start
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i++
                '\'' -> return i
            }
            i++
        }
        return null
    }

    private fun unescapeJs(s: String): String {
        if (!s.contains('\\')) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                i++
                sb.append(
                    when (val n = s[i]) {
                        'n' -> '\n'
                        't' -> '\t'
                        else -> n
                    },
                )
            } else sb.append(c)
            i++
        }
        return sb.toString()
    }

    /** First `file:"https://...m3u8..."` of the unpacked player script (`\/` escapes undone). */
    fun extractM3u8(unpacked: String): String? =
        m3u8Re.find(unpacked)?.groupValues?.get(1)?.replace("\\/", "/")

    /** Unpack the plasmaplayer /dl response and return the master playlist URL. */
    fun parseMasterUrl(dlHtml: String): String? = extractM3u8(unpack(dlHtml))
}
