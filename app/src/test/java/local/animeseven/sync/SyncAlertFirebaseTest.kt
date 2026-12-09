package local.animeseven.sync

import local.animeseven.sync.firebase.FirebaseSync
import local.animeseven.sync.firebase.RELOGIN_MESSAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncAlertFirebaseTest {
    @Test fun revokedFirebaseLoginAsksForSettings() {
        val c = syncCauseOf(RELOGIN_MESSAGE)
        assertTrue(c.reconnect)
        assertEquals("ต้องล็อกอิน Google ใหม่", c.short)
    }

    @Test fun firebaseOfflineRetriesByItself() {
        val c = syncCauseOf(FirebaseSync.NO_NETWORK)
        assertFalse(c.reconnect)
        assertEquals("ประวัติยังอยู่ในเครื่อง", c.hint)
    }
}
