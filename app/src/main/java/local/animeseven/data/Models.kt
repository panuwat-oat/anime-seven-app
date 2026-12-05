package local.animeseven.data

import kotlinx.serialization.Serializable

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

@Serializable
data class Episode(
    val ep: Int,
    val playId: Long,
    val url: String,
    /** YouTube series only: season index (1-based), 0 = anime-seven. */
    val season: Int = 0,
    /** e.g. "ภาค 1 ตอน 3"; empty = show "ตอนที่ <ep>". */
    val label: String = "",
    /** One long clip for a whole season: no OP/ED skipping. */
    val compilation: Boolean = false,
    /** YouTube catalog only: OP window [opStart, opEnd) in seconds, detected per episode; null = use series value. */
    val opStart: Int? = null,
    val opEnd: Int? = null,
    /** YouTube catalog only: ED starts this many seconds before the end; null = use series value. */
    val edBeforeEnd: Int? = null,
)

@Serializable
data class Season(val name: String, val compilation: Boolean)

@Serializable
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
    val seasons: List<Season> = emptyList(),
    val youtube: Boolean = false,
    val channel: String = "",
    /** 4hd.me catalog series (Western, Thai dub): seasons/episodes come from the show page. */
    val fourHd: Boolean = false,
    /** 4hd.me show page URL (history `seriesUrl`); empty for other sources. */
    val pageUrl: String = "",
    /** FairyAnime catalog series (Thai dub): fixed episode list, video resolved at play time. */
    val fairy: Boolean = false,
    /** 123-hdr.com catalog series / movie (dub or sub per episode): episodes come from its page (`pageUrl`). */
    val hdr: Boolean = false,
)

data class VideoSource(
    val manifestUrl: String,
    val posterUrl: String?,
    val previewVttUrl: String?,
    val status: String?,
    /** 123-hdr.com: label of the server that was resolved ("พากย์ไทย" / "ซับไทย"); null elsewhere. */
    val audioLabel: String? = null,
    /** 123-hdr.com: every server label the episode offers (dub / sub switch needs 2 or more); empty elsewhere. */
    val serverLabels: List<String> = emptyList(),
)

enum class ErrorKind { NotFound, Blocked, Network, Parse }

class AnimeSevenException(
    val kind: ErrorKind,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
