package io.github.matguitarist.androidlib.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress

class DiscoveryTest {
    private val v4 = InetAddress.getByName("192.168.1.20")
    private val v6 = InetAddress.getByName("2001:db8::1")
    private val linkLocal = InetAddress.getByName("fe80::1")

    @Test
    fun typesAsAndroidWantsThem() {
        for (type in listOf("_http._tcp", "_http._tcp.", "._http._tcp", "_http._tcp.local.")) {
            assertEquals("_http._tcp", ServiceDiscovery.normalizedType(type))
        }
    }

    @Test
    fun prefersIpv4() {
        assertEquals(v4, ServiceDiscovery.pickAddress(listOf(linkLocal, v6, v4), allowsIpv6 = true))
        assertEquals(v6, ServiceDiscovery.pickAddress(listOf(linkLocal, v6), allowsIpv6 = true))
        assertNull(ServiceDiscovery.pickAddress(listOf(v6), allowsIpv6 = false))
    }

    @Test
    fun aServiceThatLeftWhileItsAddressWasLookedUpStaysAway() {
        val found = Found()
        val mac = FoundService("Mac", "_a._tcp", v4, 80)
        val first = found.appeared("_a._tcp", "Mac")
        assertNull(found.left("_a._tcp", "Mac"))
        assertNull(found.resolved(mac, first))
        val second = found.appeared("_a._tcp", "Mac")
        assertNull(found.resolved(mac, first))
        assertEquals(listOf(mac), found.resolved(mac, second))
        val tv = FoundService("a TV", "_a._tcp", v4, 81)
        assertEquals(listOf(tv, mac), found.resolved(tv, found.appeared("_a._tcp", "a TV")))
        assertEquals(listOf(tv), found.left("_a._tcp", "Mac"))
    }
}
