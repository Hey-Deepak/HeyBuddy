package com.heybuddy.cli

import com.heybuddy.cli.data.CredentialStore
import com.heybuddy.cli.data.MacClient
import com.heybuddy.cli.data.MacRepository
import com.heybuddy.cli.platform.ThisMachine
import com.heybuddy.cli.terminal.JLineConsole
import com.heybuddy.cli.terminal.TerminalRelay
import com.heybuddy.telemetry.Analytics
import com.heybuddy.telemetry.RollingLog
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.system.exitProcess

private const val DEV_VERSION = "dev"
private const val LOG_FILE = "logs/heybuddy.log"

// The command is over by now; a slow network may hold its exit this long at most.
private const val ANALYTICS_FLUSH_MILLIS = 1_000L

fun main(args: Array<String>) {
    val version = HeyBuddyCli::class.java.`package`?.implementationVersion ?: DEV_VERSION
    val dataDir = File(CredentialStore.userHome(), CredentialStore.DIR_NAME)
    val analytics = Analytics.create(dataDir = dataDir, appVersion = version, trail = RollingLog(File(dataDir, LOG_FILE))::write)
    val httpClient = MacClient.createHttpClient()
    val console = JLineConsole()
    val cli = HeyBuddyCli(
        repository = MacRepository(store = CredentialStore.inHome(), client = MacClient(httpClient)),
        relay = TerminalRelay(httpClient = httpClient, console = console),
        console = console,
        deviceName = ThisMachine::name,
        platform = ThisMachine.platform(),
        version = version,
        analytics = analytics
    )
    val code = try {
        runBlocking { cli.run(CliCommand.parse(args.toList())) }
    } catch (e: Exception) {
        analytics.event("cli_error", mapOf("error_type" to e::class.simpleName.orEmpty(), "command" to "crash"))
        throw e
    } finally {
        httpClient.close()
        analytics.flush(ANALYTICS_FLUSH_MILLIS)
    }
    // JLine and Ktor keep non-daemon threads; the command is done.
    exitProcess(code)
}
