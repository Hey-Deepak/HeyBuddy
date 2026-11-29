package com.heybuddy.phone.domain.model

import com.heybuddy.shared.HeyBuddy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinkedMacTest {

    private fun mac(hosts: List<String>, lastGoodHost: String) = LinkedMac(
        name = "Mac",
        hosts = hosts,
        port = HeyBuddy.DEFAULT_PORT,
        deviceId = "d1",
        lastGoodHost = lastGoodHost
    )

    @Test
    fun triesTheLastGoodHostFirst() {
        val linked = mac(hosts = listOf("100.95.82.94", "deepaks-mac", "172.20.10.2"), lastGoodHost = "172.20.10.2")

        assertEquals(listOf("172.20.10.2", "100.95.82.94", "deepaks-mac", "127.0.0.1"), linked.hostsToTry())
    }

    @Test
    fun keepsLinkOrderWithoutRepeatsOrBlanks() {
        val linked = mac(hosts = listOf("100.95.82.94", "", "deepaks-mac", "100.95.82.94"), lastGoodHost = "100.95.82.94")

        assertEquals(listOf("100.95.82.94", "deepaks-mac", "127.0.0.1"), linked.hostsToTry())
    }

    @Test
    fun acceptsOnlyPlainHostNamesAndAddresses() {
        assertTrue(LinkedMac.isValidHost("100.95.82.94"))
        assertTrue(LinkedMac.isValidHost("deepaks-macbook.tail1234.ts.net"))
        assertTrue(LinkedMac.isValidHost("fd7a:115c:a1e0::1"))
        assertFalse(LinkedMac.isValidHost("evil.com/path"))
        assertFalse(LinkedMac.isValidHost("a\"</script>"))
        assertFalse(LinkedMac.isValidHost(""))
    }
}
