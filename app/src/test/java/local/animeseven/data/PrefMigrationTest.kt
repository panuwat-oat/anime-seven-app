package local.animeseven.data

import local.animeseven.alwaysFullscreenDefault
import org.junit.Assert.assertEquals
import org.junit.Test

class PrefMigrationTest {
    @Test fun alwaysFullscreen_defaultOff_onlyOldExplicitOnCarriesOver() {
        assertEquals(false, alwaysFullscreenDefault(hadOldSwitch = false, oldValue = true))
        assertEquals(false, alwaysFullscreenDefault(hadOldSwitch = true, oldValue = false))
        assertEquals(true, alwaysFullscreenDefault(hadOldSwitch = true, oldValue = true))
    }
}
