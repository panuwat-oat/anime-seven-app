package local.animeseven.sync.firebase

import org.junit.Assert.assertEquals
import org.junit.Test

class SlugKeyTest {
    @Test fun encodes() {
        assertEquals("a%2Eb", encodeSlugKey("a.b"))
        assertEquals("x%2Fy%23z", encodeSlugKey("x/y#z"))
        assertEquals("50%25", encodeSlugKey("50%"))
        assertEquals("swallowed-star", encodeSlugKey("swallowed-star"))
    }

    @Test fun roundTrips() {
        val s = ".\$#[]/%abc"
        assertEquals(s, decodeSlugKey(encodeSlugKey(s)))
        assertEquals("a.b", decodeSlugKey("a%2Eb"))
    }
}
