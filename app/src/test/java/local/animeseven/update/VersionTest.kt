package local.animeseven.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {
    @Test fun newerPatch() = assertTrue(compareVersions("1.0.1", "1.0.0") > 0)
    @Test fun olderMinor() = assertTrue(compareVersions("1.0.9", "1.1.0") < 0)
    @Test fun numericNotLexical() = assertTrue(compareVersions("1.10.0", "1.9.0") > 0)
    @Test fun vPrefix() = assertEquals(0, compareVersions("v1.2.3", "1.2.3"))
    @Test fun missingParts() = assertEquals(0, compareVersions("1.2", "1.2.0"))
    @Test fun missingPartsNewer() = assertTrue(compareVersions("2", "1.9.9") > 0)
    @Test fun preReleaseSuffixIgnored() = assertEquals(0, compareVersions("v1.2.3-beta", "1.2.3"))
    @Test fun garbageIsZero() = assertEquals(0, compareVersions("abc", "0.0.0"))
}
