package local.animeseven.download

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Size estimate of one episode (~1080p, 20 min), shown before a manual download. */
const val EST_BYTES_PER_EP: Long = 350L * 1024 * 1024

/** Pure maths for the manual-download tray / button (no Android, unit tested). */
/** 4hd / 123-hdr episodes are ~45 min series episodes (~800 MB at 1080p). */
const val EST_BYTES_PER_EP_4HD: Long = 800L * 1024 * 1024

object DownloadBudget {
    fun estimate(episodes: Int, perEp: Long = EST_BYTES_PER_EP): Long = episodes.toLong() * perEp

    /**
     * Expected size of one episode of [slug]: the average of its finished downloads when there are
     * any (keys "<slug>#<ep>" in [statuses]), else a per-source default.
     */
    fun perEp(slug: String, statuses: Map<String, EpStatus>): Long {
        val done = statuses.filter { (k, v) -> v.state == EpState.Done && v.bytes > 0 && k.substringBeforeLast('#') == slug }.values
        if (done.isNotEmpty()) return done.sumOf { it.bytes } / done.size
        return if (slug.startsWith("4hd-") || slug.startsWith("hdr-")) EST_BYTES_PER_EP_4HD else EST_BYTES_PER_EP
    }

    /**
     * Whether [n] more episodes may be queued: what manual downloads already hold or will hold
     * ([manualBytes], which counts queued ones by estimate) plus the new estimate must stay within
     * the cache limit, and the new estimate must fit in the free disk space.
     */
    fun fits(manualBytes: Long, n: Int, cacheLimitBytes: Long, freeDiskBytes: Long, perEp: Long = EST_BYTES_PER_EP): Boolean {
        val add = estimate(n, perEp)
        return manualBytes + add <= cacheLimitBytes && add <= freeDiskBytes
    }

    /**
     * Bytes manual downloads hold: finished ones by their real size, unfinished (queued, downloading,
     * paused) by the estimate. Failed ones hold nothing worth counting.
     */
    fun manualBytes(statuses: Collection<EpStatus>): Long = statuses.filter { it.manual }.sumOf {
        when (it.state) {
            EpState.Done -> it.bytes
            EpState.Queued, EpState.Downloading, EpState.Paused -> maxOf(EST_BYTES_PER_EP, it.bytes)
            EpState.Failed -> 0L
        }
    }

    /** Real bytes of finished downloads, manual / auto. */
    fun doneBytes(statuses: Collection<EpStatus>, manual: Boolean): Long =
        statuses.filter { it.state == EpState.Done && it.manual == manual }.sumOf { it.bytes }

    private fun fmt(pattern: String) = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US))

    /** "352 MB" below 1 GB, otherwise "1.4 GB". */
    fun format(bytes: Long): String {
        val gb = bytes / 1_073_741_824.0
        if (gb >= 1.0) return fmt("0.0").format(gb) + " GB"
        return fmt("0").format(bytes / 1_048_576.0) + " MB"
    }

    /** Always in GB with one decimal ("5.5 GB"), for storage totals. */
    fun formatGb(bytes: Long): String = fmt("0.0").format(bytes / 1_073_741_824.0) + " GB"
}
