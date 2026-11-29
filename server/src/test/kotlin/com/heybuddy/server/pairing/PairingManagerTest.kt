package com.heybuddy.server.pairing

import com.heybuddy.server.net.MacReachability
import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.pairing.PairingCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PairingManagerTest {

    private var now = 1_000_000L
    private var where = MacReachability(codeAddress = "100.64.0.9", hosts = listOf("my-mac.example.ts.net"))
    private val manager = PairingManager(macName = { "Test Mac" }, reachability = { where }, clock = { now }).apply {
        start(HeyBuddy.DEFAULT_PORT)
    }

    private fun currentText() = manager.code.value!!.text

    @Test
    fun codeCarriesTheAddressPortAndHosts() {
        val code = manager.code.value!!

        assertEquals("100.64.0.9", code.link.code.macAddress)
        assertEquals(HeyBuddy.DEFAULT_PORT, code.link.code.port)
        assertEquals(listOf("my-mac.example.ts.net"), code.link.hosts)
        assertEquals("Test Mac", code.link.macName)
        assertEquals(now + PairingManager.CODE_LIFETIME_MILLIS, code.expiresAtEpochMs)
    }

    @Test
    fun acceptsTheCodeTypedLooselyAndRotatesIt() {
        val first = currentText()
        val typed = first.lowercase().replace("-", " ").replace('0', 'o')

        assertEquals(PairingManager.Attempt.Accepted, manager.attempt(typed))
        assertNotEquals(first, currentText())
        assertEquals(PairingManager.Attempt.Wrong(attemptsLeft = 4), manager.attempt(first))
    }

    @Test
    fun countsWrongTriesThenBurnsTheCode() {
        val good = currentText()
        val wrong = wrongCode(good)

        for (left in 4 downTo 0) {
            assertEquals(PairingManager.Attempt.Wrong(attemptsLeft = left), manager.attempt(wrong))
        }
        assertTrue(manager.code.value!!.burned)
        assertEquals(PairingManager.Attempt.Burned, manager.attempt(good))
        assertEquals(PairingManager.Attempt.Burned, manager.attempt(wrong))
    }

    @Test
    fun aBurnedCodePastItsLifetimeCountsAsExpired() {
        repeat(PairingManager.MAX_WRONG_TRIES) { manager.attempt("garbage") }

        now += PairingManager.CODE_LIFETIME_MILLIS

        assertEquals(PairingManager.Attempt.Expired, manager.attempt(currentText()))
    }

    @Test
    fun aBurnedCodeStaysDeadUntilItExpiresOrIsReplaced() {
        repeat(PairingManager.MAX_WRONG_TRIES) { manager.attempt("garbage") }
        val burned = currentText()

        now += PairingManager.CODE_LIFETIME_MILLIS - 1
        manager.rotateIfExpired()
        assertEquals(burned, currentText())

        now += 1
        manager.rotateIfExpired()
        assertNotEquals(burned, currentText())
        assertEquals(PairingManager.MAX_WRONG_TRIES, manager.code.value!!.attemptsLeft)
    }

    @Test
    fun anExpiredCodeIsRefusedEvenBeforeItRotates() {
        val good = currentText()

        now += PairingManager.CODE_LIFETIME_MILLIS

        assertEquals(PairingManager.Attempt.Expired, manager.attempt(good))
    }

    @Test
    fun newAddressMeansNewCodeButNewHostsKeepTheCode() {
        val first = currentText()

        where = where.copy(hosts = listOf("192.168.43.2"))
        manager.refreshAddresses()
        assertEquals(first, currentText())
        assertEquals(listOf("192.168.43.2"), manager.code.value!!.link.hosts)

        where = where.copy(codeAddress = "172.20.10.2")
        manager.refreshAddresses()
        assertNotEquals(first, currentText())
        assertEquals("172.20.10.2", manager.code.value!!.link.code.macAddress)
    }

    private fun wrongCode(good: String): String {
        val code = PairingCode.parse(good)!!
        return code.copy(secret = (code.secret + 1) % (PairingCode.MAX_SECRET + 1)).toText()
    }
}
