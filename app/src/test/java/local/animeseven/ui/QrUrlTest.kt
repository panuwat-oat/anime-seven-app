package local.animeseven.ui

import local.animeseven.sync.firebase.DeviceCode
import local.animeseven.ui.settings.qrUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class QrUrlTest {
    @Test fun qrCarriesUserCode() {
        val dc = DeviceCode("RBP-PSC-TZXW", "https://www.google.com/device", "d", 5, 0)
        assertEquals("https://www.google.com/device?user_code=RBP-PSC-TZXW", qrUrl(dc))
    }
}
