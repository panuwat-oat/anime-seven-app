package local.animeseven.data

/** Pure parsing for the fairyanime.net -> streaming.tonytonychopper.com chain (no Android, unit tested on the JVM). */
object FairyParsers {
    const val HOME = "https://fairyanime.net"
    const val STREAMING = "https://streaming.tonytonychopper.com"

    private val watchIdRe = Regex("""/watch/([A-Za-z0-9]+)\.html""")
    private val keyRe = Regex("""playback/f/([A-Za-z0-9]+)/""")
    private val embedRe = Regex("""src="https://([a-z0-9.-]+)/v2/([A-Za-z0-9]+)"""")

    fun watchUrl(w: String) = "$HOME/watch/$w.html"
    fun watchId(url: String): String? = watchIdRe.find(url)?.groupValues?.get(1)

    /** `/base/<w>/` JS -> playback key `k`; null when missing (the site answers the literal `null` for dead files). */
    fun parseBaseKey(js: String): String? {
        if (js.trim() == "null") return null
        return keyRe.find(js)?.groupValues?.get(1)?.takeIf { it != "null" }
    }

    /** `/playback/v/<k>/` HTML -> (host, video id) of the player embed; null when missing. */
    fun parsePlayback(html: String): Pair<String, String>? =
        embedRe.find(html)?.let { it.groupValues[1] to it.groupValues[2] }

    /** HLS master playlist (children are absolute URLs). */
    fun manifestUrl(host: String, vid: String) = "https://$host/file2/$vid/"
}
