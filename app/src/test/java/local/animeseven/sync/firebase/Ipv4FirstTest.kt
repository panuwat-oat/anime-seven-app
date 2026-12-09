package local.animeseven.sync.firebase

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress

class Ipv4FirstTest {
    @Test
    fun ipv4AddressesComeBeforeIpv6AndKeepTheirOrder() {
        val v6a = InetAddress.getByName("2404:6800:4001::a")
        val v4a = InetAddress.getByName("172.217.118.4")
        val v6b = InetAddress.getByName("2404:6800:4001::b")
        val v4b = InetAddress.getByName("172.217.115.4")
        assertEquals(listOf(v4a, v4b, v6a, v6b), ipv4First(listOf(v6a, v4a, v6b, v4b)))
    }
}
