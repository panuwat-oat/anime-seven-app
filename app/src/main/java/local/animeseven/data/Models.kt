package local.animeseven.data

/** A series tile as shown on the home page / search results. */
data class SeriesCard(
    val id: Int,
    val url: String,
    /** Cleaned title: without " ตอนที่ …" / "พากย์ไทย" / "ซับไทย" / status suffix. */
    val title: String,
    val fullTitle: String,
    val posterUrl: String,
    val dub: Boolean,
    val sub: Boolean,
    /** e.g. "ตอนที่ 1-24", empty if the page did not carry one. */
    val episodeRangeText: String,
)

data class Episode(
    val ep: Int,
    val playId: Long,
    val url: String,
)

data class SeriesDetail(
    val id: Int,
    val title: String,
    val fullTitle: String,
    val posterUrl: String,
    val description: String,
    /** Key used by the userscript history, e.g. "swallowed-star". */
    val slug: String,
    val episodes: List<Episode>,
    val dub: Boolean,
    val sub: Boolean,
    val finished: Boolean,
)

data class VideoSource(
    val manifestUrl: String,
    val posterUrl: String?,
    val previewVttUrl: String?,
    val status: String?,
)

enum class ErrorKind { NotFound, Blocked, Network, Parse }

class AnimeSevenException(
    val kind: ErrorKind,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
