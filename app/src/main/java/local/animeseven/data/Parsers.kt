package local.animeseven.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.ByteArrayOutputStream
import java.util.Base64

/** Pure HTML/text -> model functions. No Android or network classes here. */
object Parsers {
    const val BASE = "https://www.anime-seven.com"

    private val seriesHref = Regex("""^(?:https?://(?:www\.)?anime-seven\.com)?/(\d+)/?$""")
    private val playHref = Regex("""/play/(\d+)/(.+)-(\d+)\.html""")
    private val epRange = Regex("""ตอนที่\s*[\d\-–,.\s]+""")
    private val trailingFlags = Regex("""(\s|พากย์ไทย|ซับไทย|ยังไม่จบ|จบแล้ว)+$""")
    private val siteSuffix = Regex("""\s*-\s*Anime-Seven\s*$""", RegexOption.IGNORE_CASE)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun isCloudflareChallenge(code: Int, html: String): Boolean {
        val head = html.take(4000)
        if (head.contains("<title>Just a moment", ignoreCase = true)) return true
        return (code == 403 || code == 503) && html.contains("challenges.cloudflare.com")
    }

    fun absolute(url: String?): String {
        val u = url?.trim().orEmpty()
        return when {
            u.isEmpty() -> ""
            u.startsWith("//") -> "https:$u"
            u.startsWith("/") -> BASE + u
            u.startsWith("http") -> u
            else -> "$BASE/$u"
        }
    }

    fun cleanTitle(full: String): String {
        var t = full.replace(siteSuffix, "").trim()
        val m = epRange.find(t)
        if (m != null) t = t.substring(0, m.range.first)
        t = t.replace(trailingFlags, "")
        return t.trim()
    }

    private fun episodeRangeOf(full: String): String = epRange.find(full)?.value?.trim().orEmpty()

    private fun imgUrl(img: Element): String {
        for (attr in listOf("data-src", "data-original", "src")) {
            val v = img.attr(attr)
            if (v.contains("upload/")) return absolute(v)
        }
        return ""
    }

    /** Home page and (assumed) search results: any anchor to /<id>/ is a series card. */
    fun parseSeriesCards(html: String): List<SeriesCard> {
        val doc = Jsoup.parse(html, BASE)
        class Acc(var title: String = "", var poster: String = "")
        val byId = LinkedHashMap<Int, Acc>()
        for (a in doc.select("a[href]")) {
            val id = seriesHref.find(a.attr("href").trim())?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val acc = byId.getOrPut(id) { Acc() }
            if (acc.poster.isEmpty()) {
                val img = a.selectFirst("img")
                if (img != null) acc.poster = imgUrl(img)
            }
            // Prefer visible text (h3 / b) which carries the "ตอนที่ ..." suffix.
            val text = a.text().trim()
            if (text.isNotEmpty() && text.length > acc.title.length) acc.title = text
            if (acc.title.isEmpty()) {
                val t = a.attr("title").trim().ifEmpty { a.selectFirst("img")?.attr("alt")?.trim().orEmpty() }
                if (t.isNotEmpty()) acc.title = t
            }
        }
        return byId.mapNotNull { (id, acc) ->
            if (acc.title.isEmpty()) return@mapNotNull null
            val full = acc.title
            SeriesCard(
                id = id,
                url = "$BASE/$id/",
                title = cleanTitle(full),
                fullTitle = full,
                posterUrl = acc.poster,
                dub = full.contains("พากย์ไทย"),
                sub = full.contains("ซับไทย"),
                episodeRangeText = episodeRangeOf(full),
            )
        }
    }

    fun parseSeriesDetail(html: String, fallbackId: Int? = null): SeriesDetail {
        val doc = Jsoup.parse(html, BASE)
        fun meta(p: String) = doc.selectFirst("meta[property=$p]")?.attr("content")?.trim().orEmpty()
        val fullTitle = meta("og:title").ifEmpty { doc.title() }.replace(siteSuffix, "").trim()
        if (fullTitle.isEmpty()) throw AnimeSevenException(ErrorKind.Parse, "series title not found")
        val id = Regex("""/(\d+)/?$""").find(meta("og:url"))?.groupValues?.get(1)?.toIntOrNull()
            ?: fallbackId
            ?: throw AnimeSevenException(ErrorKind.Parse, "series id not found")
        val eps = LinkedHashMap<Int, Episode>()
        var slug = ""
        for (a in doc.select("a[href*=/play/]")) {
            val href = a.attr("href")
            val m = playHref.find(href) ?: continue
            val playId = m.groupValues[1].toLongOrNull() ?: continue
            val ep = m.groupValues[3].toIntOrNull() ?: continue
            if (slug.isEmpty()) slug = m.groupValues[2]
            eps.putIfAbsent(ep, Episode(ep, playId, absolute(href)))
        }
        return SeriesDetail(
            id = id,
            title = cleanTitle(fullTitle),
            fullTitle = fullTitle,
            posterUrl = absolute(meta("og:image")),
            description = meta("og:description"),
            slug = slug,
            episodes = eps.values.sortedBy { it.ep },
            dub = fullTitle.contains("พากย์ไทย"),
            sub = fullTitle.contains("ซับไทย"),
            finished = fullTitle.contains("จบแล้ว") || !fullTitle.contains("ยังไม่จบ"),
        )
    }

    /** All player URLs from /playervy/<id>, nya.animenani.com first. */
    fun parsePlayerUrls(html: String): List<String> {
        val doc = Jsoup.parse(html, BASE)
        return doc.select("[data-video]").map { it.attr("data-video").trim() }
            .filter { it.startsWith("http") }
            .distinct()
            .sortedBy { if (it.contains("nya.animenani.com")) 0 else 1 }
    }

    /** Port of the embed page's bootstrap script. */
    fun parseEmbed(html: String): VideoSource {
        val s = Regex("""const\s+s\s*=\s*"([^"]+)"""").find(html)?.groupValues?.get(1)
            ?: throw AnimeSevenException(ErrorKind.Parse, "embed bootstrap not found")
        val obj = try {
            val n = s.reversed().replace('-', '+').replace('_', '/')
            val padded = n.padEnd((n.length + 3) / 4 * 4, '=')
            val bytes = Base64.getDecoder().decode(padded)
            // atob gives a binary string (one char per byte); decodeURIComponent percent-decodes it as UTF-8.
            val decoded = percentDecode(String(bytes, Charsets.ISO_8859_1))
            json.parseToJsonElement(decoded) as? JsonObject
        } catch (e: Exception) {
            throw AnimeSevenException(ErrorKind.Parse, "embed bootstrap decode failed", e)
        } ?: throw AnimeSevenException(ErrorKind.Parse, "embed bootstrap is not an object")
        fun str(k: String): String? = (obj[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
        val manifest = str("manifestUrl")
        if (manifest.isNullOrEmpty()) {
            throw AnimeSevenException(ErrorKind.Parse, "no manifestUrl (status=${str("status")})")
        }
        return VideoSource(manifest, str("posterUrl"), str("previewVttUrl"), str("status"))
    }

    /** Like JS decodeURIComponent: %XX as UTF-8 bytes, '+' stays '+'. */
    fun percentDecode(s: String): String {
        val out = ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length) {
                val h = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (h != null) {
                    out.write(h)
                    i += 3
                    continue
                }
            }
            out.write(c.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}
