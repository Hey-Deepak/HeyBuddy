package com.heybuddy.server.setup

import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TerminalLinkInstallerTest {

    private val home = Files.createTempDirectory("heybuddy-home").toFile()
    private val wrapper = File(home, "Library/Application Support/HeyBuddy/bin/claude-heybuddy")
    private val zshrc = File(home, ".zshrc")
    private var now = LocalDateTime.of(2026, 11, 25, 10, 0, 0)
    private val claude = "/opt/claude/bin/claude"

    private fun installer(shell: String = "/bin/zsh") =
        TerminalLinkInstaller(home = home, wrapperFile = wrapper, shell = shell, clock = { now })

    private fun backups(rc: File = zshrc) = home.listFiles()!!.filter { it.name.startsWith("${rc.name}.bak-") }

    @AfterTest
    fun cleanUp() {
        home.deleteRecursively()
    }

    @Test
    fun installsTheWrapperAndAMarkedBlockAfterABackup() {
        zshrc.writeText("export PATH=\"/opt/bin:\$PATH\"\n")

        val result = installer().install(claude)

        assertIs<TerminalLinkInstaller.Inspection.Installed>(result)
        assertTrue(wrapper.canExecute())
        assertTrue(wrapper.readText().contains("default_claude='$claude'"))
        val text = zshrc.readText()
        assertTrue(text.startsWith("export PATH=\"/opt/bin:\$PATH\"\n"))
        assertTrue(text.contains("${TerminalLinkInstaller.START_MARKER}\n"))
        assertTrue(text.contains("function claude {"))
        assertTrue(text.contains("unalias claude 2>/dev/null"))
        assertTrue(text.endsWith("${TerminalLinkInstaller.END_MARKER}\n"))
        assertEquals(listOf("export PATH=\"/opt/bin:\$PATH\"\n"), backups().map { it.readText() })
    }

    @Test
    fun isIdempotent() {
        zshrc.writeText("alias ll='ls -l'\n")
        installer().install(claude)
        val once = zshrc.readText()

        now = now.plusMinutes(1)
        val again = installer().install(claude)

        assertIs<TerminalLinkInstaller.Inspection.Installed>(again)
        assertEquals(once, zshrc.readText())
        assertEquals(1, backups().size)
    }

    @Test
    fun reinstallsWhenClaudeMoved() {
        installer().install(claude)

        val moved = installer().inspect("/new/place/claude")

        assertIs<TerminalLinkInstaller.Inspection.NeedsInstall>(moved)
        assertTrue(moved.outdated)
        installer().install("/new/place/claude")
        assertTrue(wrapper.readText().contains("default_claude='/new/place/claude'"))
        assertEquals(1, zshrc.readText().split(TerminalLinkInstaller.START_MARKER).size - 1)
    }

    @Test
    fun uninstallLeavesTheUsersLinesAsTheyWere() {
        val original = "# my settings\nexport EDITOR=vim\n"
        zshrc.writeText(original)
        installer().install(claude)

        assertTrue(installer().uninstall())

        assertEquals(original, zshrc.readText())
        assertFalse(wrapper.exists())
    }

    @Test
    fun leavesTheUsersOwnClaudeFunctionAlone() {
        val own = "claude() { command claude --model opus \"\$@\"; }\n"
        zshrc.writeText(own)

        val result = installer().install(claude)

        assertIs<TerminalLinkInstaller.Inspection.OwnClaude>(result)
        assertEquals(own, zshrc.readText())
        assertTrue(backups().isEmpty())
        assertFalse(wrapper.exists())
    }

    @Test
    fun treatsAnAliasWithFlagsAsTheUsersOwn() {
        zshrc.writeText("alias claude='claude --dangerously-skip-permissions'\n")

        assertIs<TerminalLinkInstaller.Inspection.OwnClaude>(installer().inspect(claude))
    }

    @Test
    fun replacesAPlainPathAliasAndUsesItsPathAsTheRealBinary() {
        zshrc.writeText("alias claude=\"/Users/me/.claude/local/claude\"\n")

        installer().install(claude)

        val text = zshrc.readText()
        assertTrue(text.startsWith("alias claude=\"/Users/me/.claude/local/claude\"\n"))
        assertTrue(text.contains("unalias claude 2>/dev/null\nfunction claude {"))
        assertTrue(text.contains("else '/Users/me/.claude/local/claude' \"\$@\""))
        assertTrue(wrapper.readText().contains("default_claude='/Users/me/.claude/local/claude'"))
    }

    @Test
    fun theInstalledBlockMakesClaudeRunTheWrapperEvenAfterAnAlias() {
        val zsh = File("/bin/zsh")
        if (!zsh.canExecute()) return
        zshrc.writeText("alias claude=\"/Users/me/.claude/local/claude\"\n")
        installer().install(claude)

        val process = ProcessBuilder(zsh.path, "-c", "source ${zshrc.absolutePath}; whence -w claude")
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText().trim()
        process.waitFor()

        assertEquals("claude: function", output)
    }

    @Test
    fun refusesAnUnmatchedMarker() {
        val broken = "export A=1\n${TerminalLinkInstaller.START_MARKER}\nexport B=2\n"
        zshrc.writeText(broken)

        assertFailsWith<SetupException> { installer().install(claude) }
        assertEquals(broken, zshrc.readText())
        assertIs<TerminalLinkInstaller.Inspection.UnmatchedMarkers>(installer().inspect(claude))
    }

    @Test
    fun writesThroughADotfilesSymlink() {
        val target = File(home, "dotfiles/zshrc").apply {
            parentFile.mkdirs()
            writeText("export A=1\n")
        }
        Files.createSymbolicLink(zshrc.toPath(), target.toPath())

        installer().install(claude)

        assertTrue(Files.isSymbolicLink(zshrc.toPath()))
        assertTrue(target.readText().contains(TerminalLinkInstaller.START_MARKER))
    }

    @Test
    fun bashUsesTheFirstLoginFileThatExists() {
        File(home, ".profile").writeText("export A=1\n")

        installer(shell = "/bin/bash").install(claude)

        assertTrue(File(home, ".profile").readText().contains(TerminalLinkInstaller.START_MARKER))
        assertFalse(File(home, ".bash_profile").exists())
    }

    @Test
    fun createsTheRcFileWhenThereIsNone() {
        installer().install(null)

        assertTrue(zshrc.readText().startsWith(TerminalLinkInstaller.START_MARKER))
        assertTrue(zshrc.readText().contains("else command claude \"\$@\""))
        assertTrue(backups().isEmpty())
    }

    @Test
    fun installsTheHeybuddyCommandAndPutsItsFolderOnPath() {
        val jars = File(home, "Hey Buddy.app/Contents/app/resources/cli").apply { mkdirs() }
        val launcher = CliLauncher(file = File(wrapper.parentFile, "heybuddy"), java = File("/opt/app/runtime/bin/java"), jarsDir = jars)
        val withCli = TerminalLinkInstaller(home = home, wrapperFile = wrapper, shell = "/bin/zsh", cliLauncher = launcher, clock = { now })

        assertIs<TerminalLinkInstaller.Inspection.Installed>(withCli.install(claude))

        assertTrue(launcher.file.canExecute())
        assertTrue(launcher.file.readText().contains("jars='${jars.absolutePath}'"))
        assertTrue(zshrc.readText().contains("export PATH='${wrapper.parentFile.absolutePath}':\"\$PATH\"\n"))
        val zsh = File("/bin/zsh")
        if (!zsh.canExecute()) return
        val process = ProcessBuilder(zsh.path, "-c", "source ${zshrc.absolutePath}; whence -p heybuddy")
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText().trim()
        process.waitFor()
        assertEquals(launcher.file.absolutePath, output)
    }

    @Test
    fun anOlderInstallWithoutTheCommandNeedsAnUpdate() {
        installer().install(claude)
        val jars = File(home, "cli").apply { mkdirs() }
        val launcher = CliLauncher(file = File(wrapper.parentFile, "heybuddy"), java = File("/opt/java"), jarsDir = jars)

        val inspection = TerminalLinkInstaller(home = home, wrapperFile = wrapper, shell = "/bin/zsh", cliLauncher = launcher).inspect(claude)

        assertIs<TerminalLinkInstaller.Inspection.NeedsInstall>(inspection)
        assertTrue(inspection.outdated)
    }

    @Test
    fun saysWhenTheShellIsNotSupported() {
        assertIs<TerminalLinkInstaller.Inspection.UnsupportedShell>(installer(shell = "/opt/homebrew/bin/fish").inspect(claude))
    }
}
