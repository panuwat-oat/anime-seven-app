package local.animeseven.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HdrSegmentTest {
    private fun fixture(): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("fixtures/hdr/segment-head.bin")!!.use { it.readBytes() }

    @Test
    fun tsStartsAfter42ByteWebpHeader() {
        val b = fixture()
        assertEquals("RIFF", String(b, 0, 4, Charsets.US_ASCII))
        assertEquals("WEBP", String(b, 8, 4, Charsets.US_ASCII))
        assertEquals(42, findTsStart(b, b.size))
    }

    @Test
    fun segmentPathsAreStripped() {
        assertTrue(isStrippedSegmentPath("/file/hls13/290855f2d010ae48b814c7f087d7bda0_1080/290855f2d010ae48b814c7f087d7bda0-0.webp"))
        assertTrue(isStrippedSegmentPath("/s/abc123.webp"))
        assertFalse(isStrippedSegmentPath("/file/hls13/x/y.m3u8"))
        assertFalse(isStrippedSegmentPath("/wp-content/uploads/poster.webp"))
        assertFalse(isStrippedSegmentPath("/m3u8/abc/abc438.m3u8"))
    }
}
