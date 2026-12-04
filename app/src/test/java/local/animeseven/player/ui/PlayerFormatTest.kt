package local.animeseven.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

class QualityFormatTest {
    private val hs = listOf(1080, 360)

    @Test fun heightsDistinctDescending() {
        assertEquals(listOf(1080, 720, 360), videoHeightsOf(listOf(360, 1080, 720, 1080, 0, -1)))
        assertEquals(emptyList<Int>(), videoHeightsOf(listOf(0)))
        assertEquals(false, hasQualityChoice(listOf(1080)))
        assertEquals(true, hasQualityChoice(hs))
    }

    @Test fun currentHeight() {
        assertEquals(360, currentHeightOf(360, QualityChoice.Auto, hs))
        assertEquals(1080, currentHeightOf(0, QualityChoice.Best, hs))
        assertEquals(720, currentHeightOf(0, QualityChoice.Fixed(720), hs))
        assertEquals(0, currentHeightOf(0, QualityChoice.Auto, hs))
    }

    @Test fun pillLabel() {
        assertEquals("1080p", qualityPillLabel(QualityChoice.Best, hs, 360))
        assertEquals("360p", qualityPillLabel(QualityChoice.Fixed(360), hs, 360))
        assertEquals("อัตโนมัติ · 360p", qualityPillLabel(QualityChoice.Auto, hs, 360))
        assertEquals("อัตโนมัติ", qualityPillLabel(QualityChoice.Auto, hs, 0))
    }

    @Test fun menuDefault() {
        val m = qualityMenuItems(hs, QualityChoice.Best, 1080)
        assertEquals(listOf("ชัดสุด · 1080p", "360p", "อัตโนมัติ"), m.map { it.label })
        assertEquals(listOf("ค่าเริ่มต้น", "ประหยัดเน็ต", "ตามความเร็วเน็ต"), m.map { it.hint })
        assertEquals(listOf(true, false, false), m.map { it.selected })
        assertEquals(listOf(QualityChoice.Best, QualityChoice.Fixed(360), QualityChoice.Auto), m.map { it.choice })
    }

    @Test fun menuFixedAndAuto() {
        assertEquals(listOf(false, true, false), qualityMenuItems(hs, QualityChoice.Fixed(360), 360).map { it.selected })
        val auto = qualityMenuItems(hs, QualityChoice.Auto, 360)
        assertEquals(listOf(false, false, true), auto.map { it.selected })
        assertEquals("ตอนนี้ 360p", auto.last().hint)
        assertEquals("ตามความเร็วเน็ต", qualityMenuItems(hs, QualityChoice.Auto, 0).last().hint)
    }

    @Test fun menuThreeRenditions() {
        val m = qualityMenuItems(listOf(1080, 720, 360), QualityChoice.Best, 1080)
        assertEquals(listOf("ชัดสุด · 1080p", "720p", "360p", "อัตโนมัติ"), m.map { it.label })
        assertEquals(listOf("ค่าเริ่มต้น", "", "ประหยัดเน็ต", "ตามความเร็วเน็ต"), m.map { it.hint })
        assertEquals(emptyList<QualityMenuItem>(), qualityMenuItems(emptyList(), QualityChoice.Best, 0))
    }

    @Test fun slowNetHint() {
        assertEquals(true, shouldHintSlowNet(QualityChoice.Best, hs, 1080, 4001, false))
        assertEquals(false, shouldHintSlowNet(QualityChoice.Best, hs, 1080, 4000, false)) // not over 4 s
        assertEquals(false, shouldHintSlowNet(QualityChoice.Best, hs, 1080, 9000, true)) // once per episode
        assertEquals(false, shouldHintSlowNet(QualityChoice.Auto, hs, 360, 9000, false))
        assertEquals(false, shouldHintSlowNet(QualityChoice.Fixed(360), hs, 360, 9000, false)) // already lowest
        assertEquals(false, shouldHintSlowNet(QualityChoice.Best, listOf(1080), 1080, 9000, false))
        assertEquals(true, shouldHintSlowNet(QualityChoice.Fixed(720), listOf(1080, 720, 360), 720, 9000, false))
        assertEquals("กำลังโหลด 1080p… เน็ตช้าเลือก 360p ได้ที่ปุ่มบนขวา", slowNetHint(1080, 360))
    }
}

class WatchPageTest {
    @Test fun watchPage_onlyWhenTallerThanWide_andNotSplitScreen() {
        org.junit.Assert.assertTrue(isWatchPage(360, 780, false))
        org.junit.Assert.assertFalse(isWatchPage(780, 360, false))
        org.junit.Assert.assertFalse(isWatchPage(500, 500, false))
        org.junit.Assert.assertFalse(isWatchPage(360, 780, true))
        org.junit.Assert.assertFalse(isWatchPage(0, 780, false))
    }

    @Test fun subtitle_dropsEmptyParts() {
        assertEquals("anime-seven · ซับไทย · 1080p", watchSubtitle("anime-seven", "ซับไทย", 1080))
        assertEquals("FairyAnime", watchSubtitle("FairyAnime", "", 0))
    }

    @Test fun episodes_currentAndLaterAscending_thenEarlierNearestFirst() {
        val w = watchEpisodes(listOf(5, 1, 3, 2, 4, 3), 3)
        assertEquals(listOf(3, 4, 5), w.upcoming)
        assertEquals(listOf(2, 1), w.earlier)
        assertEquals(emptyList<Int>(), watchEpisodes(listOf(1, 2), 1).earlier)
    }

    @Test fun rowStatus() {
        assertEquals("กำลังเล่น", episodeRowStatus(true, true))
        assertEquals("ดูแล้ว", episodeRowStatus(false, true))
        assertEquals("ยังไม่ดู", episodeRowStatus(false, false))
    }

    @Test fun layout_portraitWideFullAndForced() {
        assertEquals(WatchLayout.Portrait, watchLayoutFor(360, 780, false, false))
        assertEquals(WatchLayout.Full, watchLayoutFor(780, 360, false, false))
        assertEquals(WatchLayout.Wide, watchLayoutFor(744, 700, false, false))
        assertEquals(WatchLayout.Wide, watchLayoutFor(900, 600, false, false))
        assertEquals(WatchLayout.Full, watchLayoutFor(900, 400, false, false))
        assertEquals(WatchLayout.Full, watchLayoutFor(360, 780, false, true))
        assertEquals(WatchLayout.Full, watchLayoutFor(744, 700, false, true))
        assertEquals(WatchLayout.Full, watchLayoutFor(360, 780, true, false))
    }

    @Test fun rateMatches_ignoresFloatNoiseOnly() {
        assertTrue(rateMatches(1.5f, 1.5f))
        assertTrue(rateMatches(1.4999f, 1.5f))
        assertFalse(rateMatches(1f, 1.5f))
        assertFalse(rateMatches(1.25f, 1.5f))
    }
}
