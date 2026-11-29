package com.heybuddy.shared.pairing

import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.auth.DeviceCredential
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PairingLinkTest {

    private val code = PairingCode(macAddress = "100.64.0.9", port = HeyBuddy.DEFAULT_PORT, secret = 777)

    @Test
    fun roundTripsNameWithSpacesAndQuotes() {
        val link = PairingLink(code = code, macName = "Deepak's MacBook Pro", hosts = listOf("deepaks-macbook", "172.20.10.2"))

        val parsed = PairingLink.parse(link.toUri())

        assertEquals(link, parsed)
    }

    @Test
    fun acceptsABareTypedCode() {
        val parsed = PairingLink.parse("  ${code.toText()} ")

        assertEquals(code, parsed?.code)
        assertEquals(listOf("100.64.0.9"), parsed?.allHosts())
    }

    @Test
    fun putsTheCodesAddressFirstWithoutRepeats() {
        val link = PairingLink(code = code, macName = "Mac", hosts = listOf("100.64.0.9", "mac-name"))

        assertEquals(listOf("100.64.0.9", "mac-name"), link.allHosts())
    }

    @Test
    fun rejectsLinksWithoutAValidCode() {
        assertNull(PairingLink.parse("heybuddy://pair?mac=x"))
        assertNull(PairingLink.parse("https://example.com"))
    }

    @Test
    fun readsTheAuthorizationHeaderBack() {
        val credential = DeviceCredential(deviceId = "a1b2c3", key = "k-e_y")

        assertEquals(credential, DeviceCredential.fromAuthorizationHeader(credential.authorizationHeader()))
        assertNull(DeviceCredential.fromAuthorizationHeader("Bearer nodot"))
        assertNull(DeviceCredential.fromAuthorizationHeader("Basic a.b"))
    }
}
