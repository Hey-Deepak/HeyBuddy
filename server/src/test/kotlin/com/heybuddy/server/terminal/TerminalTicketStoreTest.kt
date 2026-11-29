package com.heybuddy.server.terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TerminalTicketStoreTest {

    private var now = 0L
    private val store = TerminalTicketStore(clock = { now })

    @Test
    fun aTicketWorksOnceForItsOwnTerminal() {
        val ticket = store.issue(terminalId = "heybuddy-app-1", deviceId = "phone1")

        assertEquals("phone1", store.consume(terminalId = "heybuddy-app-1", ticket = ticket))
        assertNull(store.consume(terminalId = "heybuddy-app-1", ticket = ticket))
    }

    @Test
    fun aTicketForAnotherTerminalIsRefusedAndSpent() {
        val ticket = store.issue(terminalId = "heybuddy-app-1", deviceId = "phone1")

        assertNull(store.consume(terminalId = "heybuddy-app-2", ticket = ticket))
        assertNull(store.consume(terminalId = "heybuddy-app-1", ticket = ticket))
    }

    @Test
    fun aTicketExpiresAfterThirtySeconds() {
        val ticket = store.issue(terminalId = "heybuddy-app-1", deviceId = "phone1")

        now += TerminalTicketStore.TICKET_TTL_MILLIS

        assertNull(store.consume(terminalId = "heybuddy-app-1", ticket = ticket))
    }

    @Test
    fun keepsAtMostSixtyFourOutstanding() {
        val first = store.issue(terminalId = "heybuddy-app-1", deviceId = "phone1")
        repeat(TerminalTicketStore.MAX_OUTSTANDING) { store.issue(terminalId = "heybuddy-app-1", deviceId = "phone1") }

        assertEquals(TerminalTicketStore.MAX_OUTSTANDING, store.size)
        assertNull(store.consume(terminalId = "heybuddy-app-1", ticket = first))
    }
}
