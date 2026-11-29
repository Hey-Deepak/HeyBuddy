package com.heybuddy.cli

import com.heybuddy.cli.data.CliException
import com.heybuddy.cli.data.LinkedMac
import com.heybuddy.cli.data.MacClient
import com.heybuddy.cli.data.MacRepository
import com.heybuddy.cli.data.MacTerminal
import com.heybuddy.cli.data.RemovedException
import com.heybuddy.cli.data.UnreachableException
import com.heybuddy.cli.data.WrongCodeException
import com.heybuddy.cli.terminal.AttachEnd
import com.heybuddy.cli.terminal.Console
import com.heybuddy.cli.terminal.TerminalRelay
import com.heybuddy.shared.api.DevicePlatform
import com.heybuddy.shared.pairing.PairingLink
import com.heybuddy.telemetry.Analytics
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** The `heybuddy` commands. Every user-facing failure is a [CliException], printed by [run]. */
class HeyBuddyCli(
    private val repository: MacRepository,
    private val relay: TerminalRelay,
    private val console: Console,
    private val deviceName: () -> String,
    private val platform: DevicePlatform,
    private val version: String,
    private val analytics: Analytics = Analytics.Off,
    private val clock: () -> Long = System::currentTimeMillis
) {

    /** Returns the process exit code. */
    suspend fun run(command: CliCommand): Int {
        val commandName = command::class.simpleName.orEmpty().lowercase()
        analytics.breadcrumb("command: $commandName")
        return try {
            when (command) {
                CliCommand.Guided -> guided()
                is CliCommand.Link -> link(command.text)
                CliCommand.ListTerminals -> list()
                is CliCommand.Attach -> attach(command.query)
                is CliCommand.Unlink -> unlink(command.mac)
                CliCommand.Help -> printLine(CliCommand.HELP)
                CliCommand.Version -> printLine("heybuddy $version")
                is CliCommand.Invalid -> {
                    console.error(command.message)
                    EXIT_USAGE
                }
            }
        } catch (e: CliException) {
            // The message stays in the local log only: it can name a Mac or a folder.
            analytics.breadcrumb("error: ${e.message}")
            analytics.event(EVENT_ERROR, mapOf("error_type" to e::class.simpleName.orEmpty(), "command" to commandName))
            console.error(e.message.orEmpty())
            EXIT_FAILED
        }
    }

    private fun printLine(text: String): Int {
        console.println(text)
        return EXIT_OK
    }

    private suspend fun guided(): Int {
        if (repository.macs().isEmpty()) linkWithPrompt(typed = null)
        return attach(query = null)
    }

    private suspend fun link(text: String?): Int {
        linkWithPrompt(typed = text)
        console.println("Run heybuddy to open a terminal.")
        return EXIT_OK
    }

    /** A code typed at the prompt gets another go when it's wrong; one given on the command line doesn't. */
    private suspend fun linkWithPrompt(typed: String?): LinkedMac {
        if (typed == null) console.println("Open Hey Buddy on your Mac and type the code it shows.")
        while (true) {
            val text = typed ?: console.readLine(CODE_PROMPT) ?: throw CliException("No code typed.")
            if (text.isBlank()) continue
            val link = PairingLink.parse(text)
            if (link == null) {
                if (typed != null) throw CliException(NOT_A_CODE)
                console.error(NOT_A_CODE)
                continue
            }
            try {
                val mac = repository.link(link = link, deviceName = deviceName(), platform = platform)
                analytics.event(EVENT_LINK, mapOf("via" to if (typed == null) "prompt" else "argument"))
                console.println("Linked to ${mac.name}.")
                return mac
            } catch (e: WrongCodeException) {
                if (typed != null) throw e
                console.error(e.message.orEmpty())
            }
        }
    }

    private suspend fun list(): Int {
        val terminals = allTerminals()
        console.println(TerminalPicker.table(terminals, clock()).joinToString("\n"))
        return EXIT_OK
    }

    private suspend fun attach(query: String?): Int {
        val terminals = allTerminals()
        val choices = if (query == null) terminals else TerminalPicker.matching(terminals, query)
        if (choices.isEmpty()) {
            console.error("No terminal matches \"$query\". Open ones:")
            console.error(TerminalPicker.table(terminals, clock()).joinToString("\n"))
            return EXIT_FAILED
        }
        val terminal = pick(choices) ?: return EXIT_OK
        return open(terminal)
    }

    private fun pick(choices: List<MacTerminal>): MacTerminal? {
        if (choices.size == 1) return choices.single()
        console.println(TerminalPicker.table(choices, clock()).joinToString("\n"))
        while (true) {
            val answer = console.readLine(PICK_PROMPT)?.trim() ?: return null
            if (answer.isEmpty()) return null
            val number = answer.toIntOrNull()
            if (number != null && number in 1..choices.size) return choices[number - 1]
            console.error("Type a number from 1 to ${choices.size}, or press Enter to stop.")
        }
    }

    private suspend fun open(terminal: MacTerminal): Int {
        val mac = terminal.mac
        val folder = terminal.session.folder
        val (host, ticket) = repository.ticket(terminal)
        val size = console.size()
        val url = MacClient.terminalUrl(
            host = host,
            port = mac.port,
            terminalId = terminal.session.id,
            ticket = ticket,
            cols = size.cols,
            rows = size.rows
        )
        analytics.event(EVENT_ATTACH, mapOf("macs" to repository.macs().size))
        console.println("Opening $folder on ${mac.name}. Press Enter ~ . to leave it.")
        val end = console.enterRaw().use { relay.run(url) }
        analytics.event(EVENT_DETACH, mapOf("end" to end.name.lowercase()))
        when (end) {
            AttachEnd.Detached -> console.println("Left $folder. Claude keeps running on ${mac.name}.")
            AttachEnd.Ended -> console.println("Terminal ended on ${mac.name}")
            AttachEnd.Removed -> {
                repository.forget(mac)
                console.error("This machine was removed from ${mac.name} — run heybuddy link")
            }
            AttachEnd.Gone -> console.error("That terminal has ended on ${mac.name}.")
            AttachEnd.Refused -> console.error("${mac.name} refused the terminal. Try again.")
            AttachEnd.Lost -> console.error("Connection lost to ${mac.name}. Run heybuddy attach $folder to open it again.")
        }
        return if (end == AttachEnd.Detached || end == AttachEnd.Ended) EXIT_OK else EXIT_FAILED
    }

    /** Terminals on every linked Mac, Mac by Mac, newest first. A Mac that fails is reported and skipped. */
    private suspend fun allTerminals(): List<MacTerminal> {
        val macs = repository.macs()
        if (macs.isEmpty()) throw CliException(NOT_LINKED)
        val results = coroutineScope {
            macs.map { mac -> async { mac to runCatching { repository.terminals(mac) } } }.awaitAll()
        }

        val failures = results.mapNotNull { (mac, result) -> result.exceptionOrNull()?.let { mac to it } }
        for ((mac, failure) in failures) {
            if (failure !is CliException) throw failure
            if (failure is RemovedException) repository.forget(mac)
        }
        val terminals = results.flatMap { (_, result) -> result.getOrNull().orEmpty() }
            .sortedWith(compareBy<MacTerminal> { it.mac.name }.thenByDescending { it.session.startedAtEpochMs })
        if (failures.size == macs.size) throw failures.first().second
        failures.forEach { (_, failure) -> console.error(failure.message.orEmpty()) }

        if (terminals.isEmpty()) {
            val reachable = results.filter { it.second.isSuccess }.joinToString(" or ") { it.first.name }
            throw CliException("No terminals yet. Type claude in a terminal on $reachable.")
        }
        return terminals
    }

    private suspend fun unlink(query: String?): Int {
        val macs = repository.macs()
        if (macs.isEmpty()) throw CliException(NOT_LINKED)
        val matches = if (query == null) macs else TerminalPicker.matchingMacs(macs, query)
        val mac = when {
            matches.size == 1 -> matches.single()
            matches.isEmpty() -> throw CliException("No linked Mac matches \"$query\". Linked: ${macs.joinToString { it.name }}.")
            else -> throw CliException("Which Mac? Run heybuddy unlink <name> with one of: ${matches.joinToString { it.name }}.")
        }
        try {
            repository.unlink(mac)
            console.println("Unlinked from ${mac.name}.")
        } catch (e: UnreachableException) {
            console.println(
                "Unlinked here, but ${mac.name} couldn't be reached. " +
                    "In Hey Buddy on the Mac, click Remove next to \"${platformTitle()}\"."
            )
        } catch (e: RemovedException) {
            console.println("Unlinked from ${mac.name} (it had already removed this machine).")
        }
        return EXIT_OK
    }

    private fun platformTitle() = "${platform.name}: ${deviceName()}"

    companion object {
        const val EXIT_OK = 0
        const val EXIT_FAILED = 1
        const val EXIT_USAGE = 2

        private const val EVENT_LINK = "cli_link"
        private const val EVENT_ATTACH = "cli_attach"
        private const val EVENT_DETACH = "cli_detach"
        private const val EVENT_ERROR = "cli_error"

        private const val CODE_PROMPT = "Code from the Mac: "
        private const val PICK_PROMPT = "Open which? "
        private const val NOT_A_CODE = "That is not a Hey Buddy code. It looks like K7QM-2XAB-CD9F."
        private const val NOT_LINKED = "Not linked to a Mac yet. Run heybuddy to link one."
    }
}
