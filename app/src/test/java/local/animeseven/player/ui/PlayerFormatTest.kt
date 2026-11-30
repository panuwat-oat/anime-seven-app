package local.animeseven.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerFormatTest {
    @Test fun time() {
        assertEquals("0:00", formatTime(0.0))
        assertEquals("2:20", formatTime(140.9))
        assertEquals("5:10", formatTime(310.0))
        assertEquals("65:05", formatTime(3905.0))
        assertEquals("0:00", formatTime(-3.0))
        assertEquals("0:00", formatTime(Double.NaN))
    }

    @Test fun remaining() {
        assertEquals("−16:15", formatRemaining(310.0, 1285.0))
        assertEquals("−0:00", formatRemaining(1300.0, 1285.0))
    }

    @Test fun rate() {
        assertEquals("1.5×", formatRate(1.5f))
        assertEquals("1×", formatRate(1.0f))
        assertEquals("1.25×", formatRate(1.25f))
        assertEquals("2×", formatRate(2.0f))
    }

    @Test fun segments() {
        val s = seekSegments(1400.0, 140.0, 180.0)
        assertEquals(0.1f, s.op!!.end, 1e-4f)
        assertEquals(0f, s.op!!.start, 0f)
        assertEquals((1400.0 - 180.0).div(1400.0).toFloat(), s.ed!!.start, 1e-4f)
        assertEquals(1f, s.ed!!.end, 0f)
    }

    @Test fun segmentsDisabledOrUnknown() {
        val a = seekSegments(0.0, 140.0, 180.0)
        assertNull(a.op); assertNull(a.ed)
        val b = seekSegments(1400.0, 0.0, 0.0)
        assertNull(b.op); assertNull(b.ed)
        val c = seekSegments(100.0, 140.0, 500.0)
        assertEquals(1f, c.op!!.end, 0f)
        assertNotNull(c.ed); assertEquals(0f, c.ed!!.start, 0f)
    }

    @Test fun fractionAndNeighbours() {
        assertEquals(0.25f, fraction(25.0, 100.0), 0f)
        assertEquals(0f, fraction(5.0, 0.0), 0f)
        assertEquals(1f, fraction(500.0, 100.0), 0f)
        val eps = listOf(1, 2, 3, 5)
        assertEquals(5, neighbourEp(eps, 3, true))
        assertEquals(2, neighbourEp(eps, 3, false))
        assertNull(neighbourEp(eps, 5, true))
        assertNull(neighbourEp(eps, 1, false))
    }
}

class SplitTitleTest {
    @Test fun split() {
        assertEquals("Swallowed Star" to "มหาศึกล้างพิภพ", splitTitle("Swallowed Star มหาศึกล้างพิภพ"))
        assertEquals("Naruto" to "", splitTitle("Naruto"))
        assertEquals("มหาศึก" to "", splitTitle("มหาศึก"))
    }

    @Test fun layoutFor() {
        assertEquals(PlayerLayout.Panel, playerLayoutFor(390, 420))   // 7a folded, top half
        assertEquals(PlayerLayout.Panel, playerLayoutFor(395, 856))   // 7b unfolded split
        assertEquals(PlayerLayout.OverlayCompact, playerLayoutFor(790, 400)) // 7c
        assertEquals(PlayerLayout.Overlay, playerLayoutFor(790, 560))
    }

    @Test fun audioNames() {
        assertEquals("ภาษาไทย", audioMenuLabel("ภาษาไทย", "th", 0))
        assertEquals("อังกฤษ", audioMenuLabel(null, "en", 1))
        assertEquals("เสียง 3", audioMenuLabel("", "und", 2))
        assertEquals("ไทย", audioShortName("th", "ภาษาไทย"))
        assertEquals("อังกฤษ", audioShortName("en-US", "English"))
        assertEquals("Deutsch", audioShortName("de", "Deutsch"))
    }
}
