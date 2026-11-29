package com.heybuddy.cli

/** What the user asked for on the command line. */
sealed class CliCommand {
    /** Plain `heybuddy`: link if needed, then open a terminal. */
    data object Guided : CliCommand()

    data class Link(val text: String?) : CliCommand()

    data object ListTerminals : CliCommand()

    data class Attach(val query: String?) : CliCommand()

    data class Unlink(val mac: String?) : CliCommand()

    data object Help : CliCommand()

    data object Version : CliCommand()

    data class Invalid(val message: String) : CliCommand()

    companion object {

        fun parse(args: List<String>): CliCommand {
            val name = args.firstOrNull() ?: return Guided
            val rest = args.drop(1)
            return when (name) {
                "-h", "--help", "help" -> Help
                "-v", "--version", "version" -> Version
                // A typed code may come split by spaces: heybuddy link K7QM 2XAB CD9F
                "link" -> Link(rest.joinToString(" ").takeIf { it.isNotBlank() })
                "ls", "list" -> if (rest.isEmpty()) ListTerminals else tooMany(name)
                "attach", "open" -> when (rest.size) {
                    0 -> Attach(null)
                    1 -> Attach(rest.first())
                    else -> tooMany(name)
                }
                "unlink" -> Unlink(rest.joinToString(" ").takeIf { it.isNotBlank() })
                else -> Invalid("Unknown command: $name. Run heybuddy --help.")
            }
        }

        private fun tooMany(name: String) = Invalid("Too many words after $name. Run heybuddy --help.")

        val HELP = """
            |heybuddy: open your Mac's live Claude terminals here.
            |
            |  heybuddy                  Link if needed, then open a terminal
            |  heybuddy link <code>      Link to a Mac with the code (or link) its Hey Buddy app shows
            |  heybuddy ls               List the terminals on every linked Mac
            |  heybuddy attach [name]    Open a terminal by part of its folder name
            |  heybuddy unlink [mac]     Unlink from a Mac
            |  heybuddy --version        Show the version
            |
            |In a terminal, press Enter then ~ then . to leave it. Claude keeps running on the Mac.
            |Type ~~ after Enter to send one ~.
            |
            |Hey Buddy sends anonymous usage and crash reports to improve the app. Your terminal and code never
            |leave your devices. Set HEYBUDDY_NO_ANALYTICS=1 to turn this off. Log: ~/.heybuddy/logs/heybuddy.log
        """.trimMargin()
    }
}
