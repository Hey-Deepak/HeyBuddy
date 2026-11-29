package com.heybuddy.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class CliCommandTest {

    @Test
    fun noArgumentsIsTheGuidedFlow() {
        assertEquals(CliCommand.Guided, CliCommand.parse(emptyList()))
    }

    @Test
    fun parsesEachCommand() {
        assertEquals(CliCommand.Link("K7QM-2XAB-CD9F"), CliCommand.parse(listOf("link", "K7QM-2XAB-CD9F")))
        assertEquals(CliCommand.Link(null), CliCommand.parse(listOf("link")))
        assertEquals(CliCommand.ListTerminals, CliCommand.parse(listOf("ls")))
        assertEquals(CliCommand.Attach(null), CliCommand.parse(listOf("attach")))
        assertEquals(CliCommand.Attach("my-app"), CliCommand.parse(listOf("attach", "my-app")))
        assertEquals(CliCommand.Unlink("deepaks-mac"), CliCommand.parse(listOf("unlink", "deepaks-mac")))
        assertEquals(CliCommand.Unlink(null), CliCommand.parse(listOf("unlink")))
        assertEquals(CliCommand.Help, CliCommand.parse(listOf("--help")))
        assertEquals(CliCommand.Help, CliCommand.parse(listOf("-h")))
        assertEquals(CliCommand.Version, CliCommand.parse(listOf("--version")))
    }

    @Test
    fun joinsACodeTypedWithSpaces() {
        assertEquals(CliCommand.Link("K7QM 2XAB CD9F"), CliCommand.parse(listOf("link", "K7QM", "2XAB", "CD9F")))
    }

    @Test
    fun joinsAMacNameWithSpaces() {
        assertEquals(CliCommand.Unlink("Deepak's MacBook"), CliCommand.parse(listOf("unlink", "Deepak's", "MacBook")))
    }

    @Test
    fun refusesUnknownCommandsAndExtraWords() {
        assertIs<CliCommand.Invalid>(CliCommand.parse(listOf("rm")))
        assertIs<CliCommand.Invalid>(CliCommand.parse(listOf("ls", "extra")))
        assertIs<CliCommand.Invalid>(CliCommand.parse(listOf("attach", "a", "b")))
    }
}
