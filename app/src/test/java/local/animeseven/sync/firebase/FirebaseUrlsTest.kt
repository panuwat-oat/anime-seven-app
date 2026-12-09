package local.animeseven.sync.firebase

import org.junit.Assert.assertEquals
import org.junit.Test

class FirebaseUrlsTest {
    private val real = "https://x.firebasedatabase.app/"

    @Test fun realFirebase() {
        val base = FirebaseUrls.dbBase(real, "")
        assertEquals("https://x.firebasedatabase.app", base)
        assertEquals("https://x.firebasedatabase.app/users/u/history.json?auth=T", FirebaseUrls.rtdb(base, "users/u/history", "T", ""))
        assertEquals("https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=K", FirebaseUrls.identity("accounts:signInWithIdp", "K", ""))
        assertEquals("https://securetoken.googleapis.com/v1/token?key=K", FirebaseUrls.secureToken("K", ""))
    }

    @Test fun emulator() {
        val base = FirebaseUrls.dbBase(real, "10.0.2.2")
        assertEquals("http://10.0.2.2:9000", base)
        assertEquals("http://10.0.2.2:9000/users/u/events.json?ns=anime-seven-sync-default-rtdb&auth=T", FirebaseUrls.rtdb(base, "users/u/events", "T", "10.0.2.2"))
        assertEquals("http://10.0.2.2:9099/identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=K", FirebaseUrls.identity("accounts:signInWithIdp", "K", "10.0.2.2"))
        assertEquals("http://10.0.2.2:9099/securetoken.googleapis.com/v1/token?key=K", FirebaseUrls.secureToken("K", "10.0.2.2"))
    }
}
