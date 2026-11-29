package com.heybuddy.phone.feature

import com.heybuddy.phone.data.MacClient
import com.heybuddy.phone.feature.connecting.ConnectingViewModel
import com.heybuddy.phone.feature.terminal.ctrlChord
import com.heybuddy.phone.feature.terminalList.ageText
import com.heybuddy.phone.platform.TerminalTicket
import com.heybuddy.phone.platform.TicketStatus
import com.heybuddy.phone.platform.jsString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HelpersTest {

    @Test
    fun agesReadShort() {
        val now = 10_000_000_000L
        assertEquals("just now", ageText(now - 30_000, now))
        assertEquals("5m", ageText(now - 5 * 60_000, now))
        assertEquals("2h", ageText(now - 2 * 3_600_000, now))
        assertEquals("3d", ageText(now - 3 * 86_400_000L, now))
        assertEquals("just now", ageText(now + 5_000, now))
    }

    @Test
    fun ctrlTurnsLettersIntoControlBytes() {
        assertEquals("\u0003", ctrlChord('c'))
        assertEquals("\u0003", ctrlChord('C'))
        assertNull(ctrlChord('1'))
    }

    @Test
    fun ticketScriptCannotBreakOutOfItsString() {
        val script = TerminalTicket(TicketStatus.Ok, ticket = "a\"b</script>", socketUrl = "ws://h:7337/terminal/x").toScript(7)

        assertEquals(
            "window.heyTerm&&heyTerm.ticketResult(7,\"ok\",\"a\\\"b\\u003c/script>\",\"ws://h:7337/terminal/x\")",
            script
        )
        assertEquals("\"\\u003c\"", jsString("<"))
    }

    @Test
    fun hostsBecomeUrls() {
        assertEquals("http://100.95.82.94:7337", MacClient.baseUrl("100.95.82.94", 7337))
        assertEquals("http://[fd7a:115c:a1e0::1]:7337", MacClient.baseUrl("fd7a:115c:a1e0::1", 7337))
    }

    @Test
    fun saysWhichWayReachedTheMac() {
        assertEquals("on Tailscale at 100.95.82.94", ConnectingViewModel.describeHost("100.95.82.94"))
        assertEquals("over the USB cable", ConnectingViewModel.describeHost("127.0.0.1"))
        assertEquals("at 172.20.10.2", ConnectingViewModel.describeHost("172.20.10.2"))
        assertEquals("at 100.1.2.3", ConnectingViewModel.describeHost("100.1.2.3"))
    }
}
