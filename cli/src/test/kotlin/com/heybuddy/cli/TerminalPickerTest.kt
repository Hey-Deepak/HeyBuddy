package com.heybuddy.cli

import com.heybuddy.cli.data.LinkedMac
import com.heybuddy.cli.data.MacTerminal
import com.heybuddy.cli.platform.ThisMachine
import com.heybuddy.shared.api.DevicePlatform
import com.heybuddy.shared.api.TerminalSession
import kotlin.test.Test
import kotlin.test.assertEquals

class TerminalPickerTest {

    private val home = mac("deepaks-mac")
    private val office = mac("office-mac")

    private val terminals = listOf(
        terminal(home, "heybuddy-my-app-42", "my-app"),
        terminal(home, "heybuddy-my-app2-7", "my-app2"),
        terminal(office, "heybuddy-heydeepak-dev-9", "heydeepak.dev")
    )

    private fun mac(name: String) = LinkedMac(
        name = name,
        hosts = emptyList(),
        port = 7337,
        deviceId = name,
        key = "k",
        lastGoodHost = "100.64.0.9"
    )

    private fun terminal(mac: LinkedMac, id: String, folder: String, startedAt: Long = 0) = MacTerminal(
        mac = mac,
        session = TerminalSession(id = id, folder = folder, command = "claude", startedAtEpochMs = startedAt, attachedClients = 1)
    )

    private fun folders(query: String) = TerminalPicker.matching(terminals, query).map { it.session.folder }

    @Test
    fun aUniqueSubstringPicksOne() {
        assertEquals(listOf("heydeepak.dev"), folders("deepak"))
    }

    @Test
    fun matchesAnyCaseAndTheSessionId() {
        assertEquals(listOf("heydeepak.dev"), folders("DEV-9"))
    }

    @Test
    fun anExactFolderWinsOverLongerOnes() {
        assertEquals(listOf("my-app"), folders("my-app"))
    }

    @Test
    fun anAmbiguousNameGivesEveryMatch() {
        assertEquals(listOf("my-app", "my-app2"), folders("app"))
    }

    @Test
    fun noMatchIsEmpty() {
        assertEquals(emptyList(), folders("nothing"))
    }

    @Test
    fun macsMatchTheSameWay() {
        assertEquals(listOf("office-mac"), TerminalPicker.matchingMacs(listOf(home, office), "office").map { it.name })
        assertEquals(2, TerminalPicker.matchingMacs(listOf(home, office), "mac").size)
    }

    @Test
    fun theTableNumbersEachTerminalWithItsMacAndAge() {
        val now = 4 * 60_000L
        val rows = TerminalPicker.table(listOf(terminal(home, "heybuddy-a-1", "a"), terminal(office, "heybuddy-bb-2", "bb", startedAt = now)), now)

        assertEquals(listOf("  1  deepaks-mac  a   claude · 4m", "  2  office-mac   bb  claude · just now"), rows)
    }

    @Test
    fun agesReadLikeThePhone() {
        assertEquals("just now", TerminalPicker.ageText(0, 59_000))
        assertEquals("2h", TerminalPicker.ageText(0, 2 * 3_600_000L))
        assertEquals("3d", TerminalPicker.ageText(0, 3 * 86_400_000L))
    }

    @Test
    fun platformComesFromTheOsName() {
        assertEquals(DevicePlatform.Mac, ThisMachine.platform("Mac OS X"))
        assertEquals(DevicePlatform.Windows, ThisMachine.platform("Windows 11"))
        assertEquals(DevicePlatform.Linux, ThisMachine.platform("Linux"))
    }
}
