package com.heybuddy.server.setup

import com.heybuddy.server.process.Executables
import com.heybuddy.server.process.ProcessRunner
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The Mac tab owns its Claude session: closing it ends the session even while the phone is attached,
 * and the phone leaving never ends it. Real zsh, rc block, wrapper and tmux (on a private server). Skipped without them.
 */
class WrapperTabCloseTest {

    @Test
    fun closingTheMacTabEndsTheSessionButThePhoneLeavingDoesNot() {
        val tmux = Executables.find(name = "tmux", candidates = listOf("/opt/homebrew/bin/tmux", "/usr/local/bin/tmux")) ?: return
        val python = Executables.find(name = "python3", candidates = listOf("/usr/bin/python3", "/opt/homebrew/bin/python3")) ?: return
        if (!File(ZSH).canExecute()) return

        val root = Files.createTempDirectory("hbtab").toFile()
        val environment = mapOf("HOME" to "${root.absolutePath}/home", "TMUX_TMPDIR" to root.absolutePath, "TERM" to "xterm-256color")
        try {
            val home = File(root, "home").apply { mkdirs() }
            val project = File(root, "my-app").apply { mkdirs() }
            val fakeClaude = File(root, "claude").apply {
                writeText("#!/bin/bash\necho fake claude ready\nsleep 600\n")
                setExecutable(true)
            }
            TerminalLinkInstaller(home = home, wrapperFile = File(root, "data/bin/claude-heybuddy"), shell = ZSH)
                .install(fakeClaude.absolutePath)
            val script = File(root, "repro.py").apply {
                writeBytes(WrapperTabCloseTest::class.java.getResourceAsStream("/tab-close/repro.py")!!.readBytes())
            }

            val process = ProcessBuilder(python, "-I", script.absolutePath, project.absolutePath, tmux)
                .redirectErrorStream(true)
                .apply {
                    environment().putAll(environment)
                    environment().remove("TMUX")
                }
                .start()
            val output = process.inputStream.bufferedReader().readText()
            println(output)

            assertEquals(0, process.waitFor(), output)
        } finally {
            // An inherited TMUX beats TMUX_TMPDIR, so without `env -u TMUX` this killed the developer's own tmux server.
            ProcessRunner().run(
                command = listOf(ENV, "-u", "TMUX", tmux, "kill-server"),
                timeoutMillis = TMUX_TIMEOUT_MILLIS,
                environment = environment
            )
            root.deleteRecursively()
        }
    }

    private companion object {
        const val ZSH = "/bin/zsh"
        const val ENV = "/usr/bin/env"
        const val TMUX_TIMEOUT_MILLIS = 5_000L
    }
}
