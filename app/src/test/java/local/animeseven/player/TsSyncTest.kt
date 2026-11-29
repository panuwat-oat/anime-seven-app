package local.animeseven.player

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class TsSyncTest {
    private fun fixture(): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("fixtures/segment-head.bin")!!.use { it.readBytes() }

    @Test
    fun fixtureStartsAt6455() {
        val b = fixture()
        assertEquals(6455, findTsStart(b, b.size))
    }

    @Test
    fun incrementalScanFindsSameOffset() {
        val b = fixture()
        assertEquals(6455, findTsStart(b, b.size, from = 6000))
    }

    @Test
    fun bufferAlreadyTsReturnsZero() {
        val b = ByteArray(188 * 8)
        for (i in 0 until 8) b[i * 188] = 0x47
        assertEquals(0, findTsStart(b, b.size))
    }

    @Test
    fun randomBytesReturnMinusOne() {
        val b = ByteArray(100_000)
        Random(42).nextBytes(b)
        for (i in b.indices) if (b[i] == 0x47.toByte()) b[i] = 0
        assertEquals(-1, findTsStart(b, b.size))
    }

    @Test
    fun tooShortReturnsMinusOne() {
        val b = ByteArray(188 * 5) { 0x47 }
        assertEquals(-1, findTsStart(b, b.size))
    }
}
