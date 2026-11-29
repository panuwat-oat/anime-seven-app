package local.animeseven.update

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class ThaiDateTest {
    @Test fun utcEveningIsNextDayInBangkok() {
        val old = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Bangkok"))
            assertEquals("30 พ.ย. 2569", thaiDate("2026-11-29T20:00:00Z"))
        } finally {
            TimeZone.setDefault(old)
        }
    }
}
