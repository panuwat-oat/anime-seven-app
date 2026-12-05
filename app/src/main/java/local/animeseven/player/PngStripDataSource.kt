package local.animeseven.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import local.animeseven.data.HdrParsers
import java.io.ByteArrayOutputStream
import java.io.IOException

private const val TS_PACKET = 188
private const val TS_SYNC_RUN = 6
private const val MAX_HEAD_BYTES = 1024 * 1024
private val SEGMENT_PATH = Regex("""/s/[^/]+\.webp$""")
private val HDR_SEGMENT_PATH = Regex("""/file/hls\d+/.+\.webp$""")

/** Whether [path] (no query) is an HLS segment with a fake image header: anime-seven `/s/<x>.webp` or 123-hdr `/file/hls<N>/…webp`. */
fun isStrippedSegmentPath(path: String): Boolean = SEGMENT_PATH.containsMatchIn(path) || HDR_SEGMENT_PATH.containsMatchIn(path)

/**
 * Returns the first offset in [bytes] (looking only at the first [len] bytes) where 6 consecutive
 * MPEG-TS sync bytes (0x47) appear spaced 188 bytes apart, or -1. [from] lets callers resume a scan.
 */
fun findTsStart(bytes: ByteArray, len: Int, from: Int = 0): Int {
    val span = (TS_SYNC_RUN - 1) * TS_PACKET
    var i = maxOf(0, from)
    val last = minOf(len, bytes.size) - span - 1
    while (i <= last) {
        if (bytes[i] == 0x47.toByte()) {
            var ok = true
            for (k in 1 until TS_SYNC_RUN) {
                if (bytes[i + k * TS_PACKET] != 0x47.toByte()) { ok = false; break }
            }
            if (ok) return i
        }
        i++
    }
    return -1
}

/**
 * Wraps a DataSource; for HLS segment URLs (`/s/<x>.webp`, 123-hdr `/file/hls<N>/….webp`) strips the fake
 * image header glued in front of the MPEG-TS payload. The malformed 24playerhd master playlist (123-hdr) is
 * rewritten into a clean one. Everything else passes straight through.
 */
@UnstableApi
class PngStripDataSource(private val upstream: DataSource) : DataSource {

    class Factory(private val upstreamFactory: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = PngStripDataSource(upstreamFactory.createDataSource())
    }

    private var stripping = false
    private var opened = false
    private var uri: Uri? = null
    private var head: ByteArray = ByteArray(0)
    private var headPos = 0
    private var headEnd = 0
    private var rewritten: ByteArray? = null
    private var rewrittenPos = 0

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val path = dataSpec.uri.path ?: ""
        if (HdrParsers.isMasterPath(path)) return openCleanMaster(dataSpec)
        stripping = isStrippedSegmentPath(path)
        if (!stripping) {
            opened = true
            return upstream.open(dataSpec)
        }
        val skip = dataSpec.position
        upstream.open(dataSpec.buildUpon().setPosition(0).setLength(C.LENGTH_UNSET.toLong()).build())
        opened = true
        try {
            fillHead()
            var toSkip = skip
            while (toSkip > 0) {
                val n = read(SKIP_BUF, 0, minOf(toSkip, SKIP_BUF.size.toLong()).toInt())
                if (n == C.RESULT_END_OF_INPUT) break
                toSkip -= n
            }
        } catch (e: Throwable) {
            close()
            throw e
        }
        return C.LENGTH_UNSET.toLong()
    }

    /** 123-hdr master: read it whole, keep only its clean variants (absolute urls) and serve that text. */
    private fun openCleanMaster(dataSpec: DataSpec): Long {
        upstream.open(dataSpec.buildUpon().setPosition(0).setLength(C.LENGTH_UNSET.toLong()).build())
        opened = true
        try {
            val raw = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (raw.size() < MAX_HEAD_BYTES) {
                val n = upstream.read(buf, 0, buf.size)
                if (n == C.RESULT_END_OF_INPUT) break
                raw.write(buf, 0, n)
            }
            val base = dataSpec.uri.toString()
            val clean = HdrParsers.sanitizeMaster(raw.toString(Charsets.UTF_8.name()), base)
                ?: throw IOException("No variants in 123-hdr master")
            val bytes = clean.toByteArray(Charsets.UTF_8)
            rewritten = bytes
            rewrittenPos = minOf(dataSpec.position, bytes.size.toLong()).toInt()
            return (bytes.size - rewrittenPos).toLong()
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    private fun fillHead() {
        var buf = ByteArray(64 * 1024)
        var len = 0
        var scanFrom = 0
        while (true) {
            if (len == buf.size) buf = buf.copyOf(buf.size * 2)
            val n = upstream.read(buf, len, buf.size - len)
            if (n == C.RESULT_END_OF_INPUT) throw IOException("No MPEG-TS sync found in segment (EOF after $len bytes)")
            len += n
            val start = findTsStart(buf, len, scanFrom)
            if (start >= 0) {
                head = buf; headPos = start; headEnd = len
                return
            }
            if (len >= MAX_HEAD_BYTES) throw IOException("No MPEG-TS sync found in first $len bytes of segment")
            // a candidate can start up to 5*188 bytes before the current end
            scanFrom = maxOf(0, len - (TS_SYNC_RUN - 1) * TS_PACKET - 1)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        rewritten?.let { b ->
            if (rewrittenPos >= b.size) return C.RESULT_END_OF_INPUT
            val n = minOf(length, b.size - rewrittenPos)
            System.arraycopy(b, rewrittenPos, buffer, offset, n)
            rewrittenPos += n
            return n
        }
        if (!stripping) return upstream.read(buffer, offset, length)
        if (headPos < headEnd) {
            val n = minOf(length, headEnd - headPos)
            System.arraycopy(head, headPos, buffer, offset, n)
            headPos += n
            if (headPos >= headEnd) head = ByteArray(0)
            return n
        }
        return upstream.read(buffer, offset, length)
    }

    override fun getUri(): Uri? = if (opened) upstream.uri ?: uri else null

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        try {
            upstream.close()
        } finally {
            opened = false
            stripping = false
            head = ByteArray(0)
            headPos = 0
            headEnd = 0
            rewritten = null
            rewrittenPos = 0
            uri = null
        }
    }

    private companion object {
        val SKIP_BUF = ByteArray(8192)
    }
}
