package com.heybuddy.server.setup

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WrapperScriptTest {

    @Test
    fun passesBashSyntaxCheckWithAnAwkwardPath() {
        val script = WrapperScript.render("/Users/o'neil/My Apps/claude")
        val file = Files.createTempFile("claude-heybuddy", ".sh").toFile()
        try {
            file.writeText(script)
            val process = ProcessBuilder("/bin/bash", "-n", file.absolutePath).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()

            assertEquals(0, process.waitFor(), output)
        } finally {
            file.delete()
        }
    }

    @Test
    fun bakesTheClaudePathOrFallsBackToPath() {
        assertTrue(WrapperScript.render("/opt/claude").contains("default_claude='/opt/claude'\n"))
        assertTrue(WrapperScript.render(null).contains("default_claude=claude\n"))
        assertFalse(WrapperScript.render(null).contains("@CLAUDE_BIN@"))
    }

    @Test
    fun namesSessionsForThePhoneAndKeepsTheirSettings() {
        val script = WrapperScript.render("/opt/claude")

        assertTrue(script.contains("name=\"heybuddy-\${folder}-\$\$\""))
        assertTrue(script.contains("set-option status off \\; set-option mouse on \\; set-option destroy-unattached on"))
        assertTrue(script.contains("chmod 600 \"\$env_file\""))
    }

    @Test
    fun printModeRunsClaudeDirectly() {
        // Without a terminal on stdin the wrapper never starts tmux, so it must exec the binary with the same arguments.
        val fakeClaude = Files.createTempFile("fake-claude", "").toFile().apply {
            writeText("#!/bin/bash\necho \"ran:\$*\"\n")
            setExecutable(true)
        }
        val wrapper = Files.createTempFile("claude-heybuddy", "").toFile().apply {
            writeText(WrapperScript.render(fakeClaude.absolutePath))
            setExecutable(true)
        }
        try {
            val process = ProcessBuilder(wrapper.absolutePath, "-p", "hello world")
                .redirectInput(File("/dev/null"))
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText().trim()

            assertEquals(0, process.waitFor())
            assertEquals("ran:-p hello world", output)
        } finally {
            fakeClaude.delete()
            wrapper.delete()
        }
    }
}
