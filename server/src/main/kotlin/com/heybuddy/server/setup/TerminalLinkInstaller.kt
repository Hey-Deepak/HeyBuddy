package com.heybuddy.server.setup

import com.heybuddy.server.PrivateFiles
import com.heybuddy.server.process.ShellQuote
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Makes `claude` typed in any terminal (VS Code, Android Studio, Terminal…) start through the wrapper:
 * the wrapper in the data dir plus a marked block in the shell's rc file. Never logs the rc file's contents.
 * With a [cliLauncher], the block also puts the `heybuddy` command on PATH.
 */
class TerminalLinkInstaller(
    private val home: File,
    private val wrapperFile: File,
    private val shell: String,
    private val cliLauncher: CliLauncher? = null,
    private val clock: () -> LocalDateTime = LocalDateTime::now
) {

    sealed class Inspection {
        data class Installed(val rc: File) : Inspection()
        data class NeedsInstall(val rc: File, val outdated: Boolean) : Inspection()

        /** The user wrote their own `claude` function or alias; we never edit around it. */
        data class OwnClaude(val rc: File) : Inspection()

        /** A lone marker would make the block removal eat the rest of the file. */
        data class UnmatchedMarkers(val rc: File) : Inspection()
        data class UnsupportedShell(val shellName: String) : Inspection()
    }

    /** zsh reads ~/.zshrc; macOS terminals open login bash shells, which read only the first login file that exists. */
    fun rcFile(): File? {
        return when (File(shell).name) {
            ZSH -> File(home, ".zshrc")
            BASH -> BASH_LOGIN_FILES.map { File(home, it) }.firstOrNull { it.exists() } ?: File(home, BASH_LOGIN_FILES.first())
            else -> null
        }
    }

    fun inspect(claudePath: String?): Inspection {
        val rc = rcFile() ?: return Inspection.UnsupportedShell(File(shell).name.ifEmpty { "unknown" })
        val text = if (rc.exists()) rc.readText() else ""
        if (!markersPaired(text)) return Inspection.UnmatchedMarkers(rc)

        val outside = withoutBlock(text)
        if (hasOwnClaude(outside)) return Inspection.OwnClaude(rc)

        val realClaude = plainPathAlias(outside, home.absolutePath) ?: claudePath
        val wrapperCurrent = wrapperFile.exists() && wrapperFile.readText() == WrapperScript.render(realClaude)
        val cliCurrent = cliLauncher == null || (cliLauncher.file.exists() && cliLauncher.file.readText() == cliLauncher.render())
        val blockCurrent = currentBlock(text) == block(realClaude)
        return when {
            wrapperCurrent && cliCurrent && blockCurrent -> Inspection.Installed(rc)
            else -> Inspection.NeedsInstall(rc = rc, outdated = wrapperFile.exists() || currentBlock(text) != null)
        }
    }

    /** Writes the wrapper and the rc block, backing the rc file up first. Returns what is in place afterwards. */
    fun install(claudePath: String?): Inspection {
        when (val inspection = inspect(claudePath)) {
            is Inspection.Installed, is Inspection.OwnClaude -> return inspection
            is Inspection.UnmatchedMarkers -> throw SetupException(
                "${display(inspection.rc)} has an unmatched '$START_MARKER' or '$END_MARKER' line. Fix or remove it, then try again."
            )
            is Inspection.UnsupportedShell -> throw SetupException(
                "Your shell (${inspection.shellName}) isn't supported yet: Hey Buddy sets up zsh and bash."
            )
            is Inspection.NeedsInstall -> {
                val text = if (inspection.rc.exists()) inspection.rc.readText() else ""
                val outside = withoutBlock(text)
                val realClaude = plainPathAlias(outside, home.absolutePath) ?: claudePath

                PrivateFiles.write(file = wrapperFile, text = WrapperScript.render(realClaude), executable = true)
                cliLauncher?.let { PrivateFiles.write(file = it.file, text = it.render(), executable = true) }
                val base = if (outside.isEmpty() || outside.endsWith("\n")) outside else "$outside\n"
                writeRc(inspection.rc, base + block(realClaude) + "\n")
                return inspect(claudePath)
            }
        }
    }

    /** Removes the rc block (after a backup) and the wrapper. A user's own `claude` stays untouched. */
    fun uninstall(): Boolean {
        val rc = rcFile() ?: return false
        if (!rc.exists()) return false
        val text = rc.readText()
        if (!markersPaired(text)) throw SetupException("${display(rc)} has an unmatched '$START_MARKER' or '$END_MARKER' line.")
        val outside = withoutBlock(text)
        if (outside != text) writeRc(rc, outside)
        wrapperFile.delete()
        cliLauncher?.file?.delete()
        return outside != text
    }

    fun display(file: File): String {
        val path = file.absolutePath
        val homePath = home.absolutePath
        return if (path.startsWith("$homePath/")) "~/" + path.removePrefix("$homePath/") else path
    }

    private fun block(realClaude: String?): String {
        val wrapper = ShellQuote.quote(wrapperFile.absolutePath)
        val fallback = realClaude?.let(ShellQuote::quote) ?: "command claude"
        val path = cliLauncher?.let { "export PATH=${ShellQuote.quote(it.file.absoluteFile.parent)}:\"\$PATH\"" }
        // `function name {` (not `name()`): zsh would expand a `claude` alias inside `claude() {`.
        return listOfNotNull(
            START_MARKER,
            "# Runs Claude in tmux so the Hey Buddy phone app can show this terminal. Remove this block to undo.",
            "unalias claude 2>/dev/null",
            "function claude { if [ -x $wrapper ]; then $wrapper \"\$@\"; else $fallback \"\$@\"; fi; }",
            path,
            END_MARKER
        ).joinToString("\n")
    }

    // Writing into the existing path (not a rename) keeps a dotfiles symlink pointing at its target.
    private fun writeRc(rc: File, text: String) {
        if (rc.exists()) {
            Files.copy(rc.toPath(), backupFile(rc).toPath(), StandardCopyOption.COPY_ATTRIBUTES)
        }
        rc.writeText(text)
    }

    private fun backupFile(rc: File): File {
        val stamp = clock().format(STAMP_FORMAT)
        var candidate = File(rc.parentFile, "${rc.name}.bak-$stamp")
        var suffix = 1
        while (candidate.exists()) {
            candidate = File(rc.parentFile, "${rc.name}.bak-$stamp-$suffix")
            suffix++
        }
        return candidate
    }

    companion object {
        const val START_MARKER = "# >>> hey buddy >>>"
        const val END_MARKER = "# <<< hey buddy <<<"

        private const val ZSH = "zsh"
        private const val BASH = "bash"
        private val BASH_LOGIN_FILES = listOf(".bash_profile", ".bash_login", ".profile")
        private val STAMP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        private val OWN_FUNCTION = Regex("""^\s*(function\s+claude(\s|\(|\{|$)|claude\s*\(\s*\))""")
        private val ANY_ALIAS = Regex("""^\s*alias\s+claude=""")

        // Claude's own installer writes `alias claude="/Users/me/.claude/local/claude"`.
        private val PLAIN_PATH_ALIAS = Regex("""^\s*alias\s+claude=(["']?)((?:/|~/)[^"'\s;|&$`\\]+)\1\s*(#.*)?$""")

        fun markersPaired(text: String): Boolean {
            var open = false
            for (line in text.lines()) {
                when (line) {
                    START_MARKER -> if (open) return false else open = true
                    END_MARKER -> if (!open) return false else open = false
                }
            }
            return !open
        }

        /** The text with our block's lines removed; everything else byte for byte. */
        fun withoutBlock(text: String): String {
            var inside = false
            val kept = text.split("\n").filter { line ->
                when {
                    line == START_MARKER -> {
                        inside = true
                        false
                    }
                    line == END_MARKER -> {
                        inside = false
                        false
                    }
                    else -> !inside
                }
            }
            return kept.joinToString("\n")
        }

        fun currentBlock(text: String): String? {
            val lines = text.split("\n")
            val start = lines.indexOf(START_MARKER)
            val end = lines.indexOf(END_MARKER)
            if (start < 0 || end < start) return null
            return lines.subList(start, end + 1).joinToString("\n")
        }

        fun hasOwnClaude(text: String): Boolean {
            return codeLines(text).any { line ->
                OWN_FUNCTION.containsMatchIn(line) || (ANY_ALIAS.containsMatchIn(line) && !PLAIN_PATH_ALIAS.matches(line))
            }
        }

        /** The binary a plain `alias claude=/path` points at (the last one wins, as in the shell). */
        fun plainPathAlias(text: String, home: String): String? {
            val path = codeLines(text).mapNotNull { PLAIN_PATH_ALIAS.matchEntire(it)?.groupValues?.get(2) }.lastOrNull() ?: return null
            return if (path.startsWith("~/")) "$home/${path.removePrefix("~/")}" else path
        }

        private fun codeLines(text: String) = text.lines().filterNot { it.trimStart().startsWith("#") }
    }
}
