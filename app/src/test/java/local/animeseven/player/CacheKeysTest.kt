package local.animeseven.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CacheKeysTest {
    private val seg1 =
        "https://cstr3-gera.plasmacdn.com/hls2/03/00006/i9iao6svusff_h/seg-1-v1-a2.ts?t=iRx0Tl&s=1796028937&e=10800&f=34480&i=0.3&sp=0"
    private val seg1NewToken =
        "https://cstr3-gera.plasmacdn.com/hls2/03/00006/i9iao6svusff_h/seg-1-v1-a2.ts?t=8zumi8&s=1796028941&e=10800&f=34480&i=0.3&sp=0"

    @Test fun plasmaSegment_sameKeyAcrossTokens() {
        assertEquals("plasma:/hls2/03/00006/i9iao6svusff_h/seg-1-v1-a2.ts", CacheKeys.stableKey(seg1))
        assertEquals(CacheKeys.keyFor(seg1, null), CacheKeys.keyFor(seg1NewToken, null))
    }

    @Test fun plasmaSegment_otherCdnHostSameKey() {
        assertEquals(CacheKeys.stableKey(seg1), CacheKeys.stableKey(seg1.replace("cstr3-gera", "cstr9-other")))
    }

    @Test fun plasmaSegment_ignoresSpecKey() {
        assertEquals(CacheKeys.stableKey(seg1), CacheKeys.keyFor(seg1, "4hd-https://4hd.me/episodes/x/"))
    }

    @Test fun plasmaPlaylists_keepFullUrl() {
        val m = "https://cstr3-gera.plasmacdn.com/hls2/03/00006/i9iao6svusff_n/index-a1.m3u8?t=abc&s=1"
        assertNull(CacheKeys.stableKey(m))
        assertEquals(m, CacheKeys.keyFor(m, null))
    }

    @Test fun otherHosts_unchanged() {
        val u = "https://cat.animenani.com/o/abc/s/1.webp?x=1"
        assertNull(CacheKeys.stableKey(u))
        assertEquals(u, CacheKeys.keyFor(u, null))
        assertEquals("custom", CacheKeys.keyFor(u, "custom"))
        assertNull(CacheKeys.stableKey("not a url"))
    }

    private val hdrSeg = "https://www.life26092026.online/file/hls13/290855f2d010ae48b814c7f087d7bda0_1080/290855f2d010ae48b814c7f087d7bda0-3.webp?s=m13"

    @Test fun hdrSegment_keyedByPath_hostAndQueryIgnored() {
        val key = "hdr:/file/hls13/290855f2d010ae48b814c7f087d7bda0_1080/290855f2d010ae48b814c7f087d7bda0-3.webp"
        assertEquals(key, CacheKeys.stableKey(hdrSeg))
        assertEquals(key, CacheKeys.keyFor(hdrSeg.replace("life26092026.online", "moon26092026.online").replace("?s=m13", "?s=m99"), "hdr-spec"))
    }

    @Test fun hdrPlaylists_keepFullUrl() {
        val m = "https://main.24playerhd.com/m3u8/abc/abc438.m3u8"
        assertNull(CacheKeys.stableKey(m))
        assertEquals(m, CacheKeys.keyFor(m, null))
    }
}
