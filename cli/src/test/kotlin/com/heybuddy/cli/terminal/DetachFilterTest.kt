package com.heybuddy.cli.terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DetachFilterTest {

    private val filter = DetachFilter()

    private fun feed(text: String) = filter.feed(text.toByteArray())

    private fun DetachFilter.Step.text() = forward.toString(Charsets.UTF_8)

    @Test
    fun enterTildeDotDetaches() {
        val step = feed("ls\r~.")

        assertTrue(step.detach)
        assertEquals("ls\r", step.text())
    }

    @Test
    fun tildeDotFirstThingDetaches() {
        assertTrue(feed("~.").detach)
    }

    @Test
    fun worksAcrossSeparateReads() {
        assertFalse(feed("echo hi\r").detach)
        val tilde = feed("~")
        assertFalse(tilde.detach)
        assertEquals("", tilde.text())

        assertTrue(feed(".").detach)
    }

    @Test
    fun aTildeMidLineIsSentAsTyped() {
        val step = feed("cd ~.")

        assertFalse(step.detach)
        assertEquals("cd ~.", step.text())
    }

    @Test
    fun doubleTildeSendsOneTilde() {
        val step = feed("\r~~.")

        assertFalse(step.detach)
        assertEquals("\r~.", step.text())
    }

    @Test
    fun tildeThenAnotherKeySendsBoth() {
        val step = feed("\r~/x")

        assertFalse(step.detach)
        assertEquals("\r~/x", step.text())
    }

    @Test
    fun aNewlineAlsoStartsALine() {
        assertTrue(feed("a\n~.").detach)
    }

    @Test
    fun tildeEnterTildeDotStillDetaches() {
        val step = feed("\r~\r~.")

        assertTrue(step.detach)
        assertEquals("\r~\r", step.text())
    }
}
