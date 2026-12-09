package local.animeseven.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsFormatTest {
    @Test fun hmUnderAnHour() {
        assertEquals("0 น.", hm(0))
        assertEquals("22 น.", hm(1320))
        assertEquals("59 น.", hm(3540))
    }

    @Test fun hmHoursDropZeroMinutes() {
        assertEquals("1 ชม.", hm(3600))
        assertEquals("1 ชม. 23 น.", hm(83 * 60L))
        assertEquals("9 ชม. 40 น.", hm(580 * 60L))
        // 59 min 40 s rounds up to the hour instead of printing "60 น."
        assertEquals("1 ชม.", hm(3580))
    }

    @Test fun hmCompactForBars() {
        assertEquals("2ช. 40น.", hmCompact(160 * 60L))
        assertEquals("45น.", hmCompact(45 * 60L))
        assertEquals("1ช.", hmCompact(3600))
    }

    @Test fun titleCleanerRemovesThaiBracketsAndEpisodeText() {
        assertEquals("Swallowed Star", cleanTitleForAniList("Swallowed Star มหาศึกล้างพิภพ"))
        assertEquals("Frieren", cleanTitleForAniList("Frieren (พากย์ไทย) คำอธิษฐานในวันที่จากลา"))
        assertEquals("Dr. Stone", cleanTitleForAniList("Dr. Stone [ซับไทย]  ตอนที่ 5"))
        assertEquals("Perfect World", cleanTitleForAniList("Perfect World ตอนที่ 12 พากย์ไทย"))
    }

    @Test fun titleCleanerThaiOnlyIsEmpty() {
        assertEquals("", cleanTitleForAniList("สัประยุทธ์ทะลุฟ้า"))
        assertEquals("", cleanTitleForAniList("  (ภาค 2) ตอนที่ 3  "))
    }

    @Test fun csvQuotesCommasQuotesAndNewlines() {
        val csv = csvOf(listOf("a", "b"), listOf(listOf("x,y", "say \"hi\""), listOf("line1\nline2", "plain")))
        assertTrue(csv.startsWith("﻿"))
        assertEquals("﻿a,b\r\n\"x,y\",\"say \"\"hi\"\"\"\r\n\"line1\nline2\",plain\r\n", csv)
    }

    @Test fun thaiDates() {
        assertEquals("5 ธ.ค. 2569", thaiFullDate(20792))
        assertEquals("6 พ.ย.", thaiShortDate(20792 - 29))
        assertEquals("20261205", compactDate(20792))
    }

    @Test fun claudePromptWithAndWithoutGist() {
        val withGist = claudePrompt("abc123")
        assertTrue(withGist.contains("gh api gists/abc123"))
        assertTrue(withGist.lines().size == 2)
        val noGist = claudePrompt(null)
        assertTrue(noGist.contains("ไฟล์ JSON ที่แนบ"))
        assertEquals(withGist.lines()[1], noGist.lines()[1])
        val fb = claudePrompt("abc123", "u1", "proj-x")
        assertTrue(fb.contains("npx -y firebase-tools database:get /users/u1/events --project proj-x"))
        assertFalse(fb.contains("gh api"))
        assertEquals(withGist.lines()[1], fb.lines()[1])
    }
}
