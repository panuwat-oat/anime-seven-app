package local.animeseven.data

import okhttp3.Dns
import java.net.Inet6Address
import java.net.InetAddress

/**
 * IPv4 addresses first, IPv6 kept as fallback. OkHttp 4 has no happy-eyeballs: it tries addresses in DNS order, so on a
 * network whose IPv6 route is dead (the user's HONOR phone, 2026-12) every dual-stack host (Cloudflare sites, ytimg,
 * googleapis) burned the connect timeout and posters / Firebase sign-in timed out.
 */
object Ipv4FirstDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> = ipv4First(Dns.SYSTEM.lookup(hostname))
}

internal fun ipv4First(addrs: List<InetAddress>): List<InetAddress> = addrs.sortedBy { it is Inet6Address }
