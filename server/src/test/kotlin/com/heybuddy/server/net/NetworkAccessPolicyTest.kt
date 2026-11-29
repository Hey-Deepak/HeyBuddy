package com.heybuddy.server.net

import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.tailscale.TailscaleCli
import com.heybuddy.server.tailscale.TailscaleStatus
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NetworkAccessPolicyTest {

    private fun ip(text: String): InetAddress = InetAddress.getByName(text)

    private val hotspot = DefaultGateway(address = ip("172.20.10.1"), interfaceName = "en0")

    @Test
    fun admitsLoopback() {
        assertTrue(NetworkAccessPolicy.isAllowed(ip("127.0.0.1"), ip("127.0.0.1"), null, null))
        assertTrue(NetworkAccessPolicy.isAllowed(ip("::1"), ip("::1"), null, null))
    }

    @Test
    fun admitsTailscaleOnlyOnATunnelInterface() {
        assertTrue(NetworkAccessPolicy.isAllowed(ip("100.101.1.2"), ip("100.95.0.1"), "utun4", null))
        assertTrue(NetworkAccessPolicy.isAllowed(ip("fd7a:115c:a1e0::1"), ip("fd7a:115c:a1e0::2"), "utun0", null))
        assertFalse(NetworkAccessPolicy.isAllowed(ip("100.101.1.2"), ip("100.95.0.1"), "en0", null))
        // 100.128.0.0 is outside 100.64.0.0/10.
        assertFalse(NetworkAccessPolicy.isAllowed(ip("100.128.0.1"), ip("100.95.0.1"), "utun4", null))
    }

    @Test
    fun admitsTheHotspotPhoneButNotTheRestOfTheLan() {
        assertTrue(NetworkAccessPolicy.isAllowed(ip("172.20.10.1"), ip("172.20.10.2"), "en0", hotspot))
        assertFalse(NetworkAccessPolicy.isAllowed(ip("172.20.10.5"), ip("172.20.10.2"), "en0", hotspot))
        assertFalse(NetworkAccessPolicy.isAllowed(ip("172.20.10.1"), ip("172.20.10.2"), "en1", hotspot))
        assertFalse(NetworkAccessPolicy.isAllowed(ip("192.168.0.20"), ip("192.168.0.103"), "en0", null))
    }

    @Test
    fun neverAdmitsAPublicGateway() {
        val publicGateway = DefaultGateway(address = ip("8.8.8.8"), interfaceName = "en0")

        assertFalse(NetworkAccessPolicy.isAllowed(ip("8.8.8.8"), ip("192.168.0.103"), "en0", publicGateway))
    }

    @Test
    fun parsesTheDefaultRoute() {
        val output = """
               route to: default
            destination: default
                   mask: default
                gateway: 172.20.10.1
              interface: en0
        """.trimIndent()

        assertEquals(DefaultGateway(address = ip("172.20.10.1"), interfaceName = "en0"), RouteOutput.parse(output))
        assertEquals("en0", RouteOutput.parseInterface(output))
        assertNull(RouteOutput.parse("gateway: router.local\ninterface: en0"))
    }

    @Test
    fun picksTailscaleForTheCodeAndListsTheRestAsHosts() {
        val addresses = MacAddresses(
            tailscale = NoTailscale(),
            defaultInterface = { "en0" },
            interfaces = {
                listOf(
                    InterfaceAddress(interfaceName = "utun3", address = ip("100.95.82.94")),
                    InterfaceAddress(interfaceName = "en0", address = ip("172.20.10.2")),
                    InterfaceAddress(interfaceName = "en5", address = ip("10.0.0.7"))
                )
            }
        )

        val where = addresses.current()

        assertEquals("100.95.82.94", where.codeAddress)
        assertEquals(listOf("172.20.10.2", "10.0.0.7"), where.hosts)
    }

    @Test
    fun fallsBackToTheHotspotAddressThenLoopback() {
        val hotspotOnly = MacAddresses(
            tailscale = NoTailscale(),
            defaultInterface = { "en0" },
            interfaces = { listOf(InterfaceAddress(interfaceName = "en0", address = ip("172.20.10.2"))) }
        )
        val nothing = MacAddresses(tailscale = NoTailscale(), defaultInterface = { null }, interfaces = { emptyList() })

        assertEquals("172.20.10.2", hotspotOnly.current().codeAddress)
        assertEquals(MacAddresses.LOOPBACK, nothing.current().codeAddress)
    }
}

private class NoTailscale : TailscaleCli(ProcessRunner()) {
    override fun path(): String? = null

    override fun status(): TailscaleStatus? = null
}
