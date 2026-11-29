package com.heybuddy.cli

import com.heybuddy.cli.data.CredentialStore
import com.heybuddy.cli.data.MacClient
import com.heybuddy.cli.data.MacRepository
import com.heybuddy.cli.terminal.TerminalRelay
import com.heybuddy.server.api.ApiDependencies
import com.heybuddy.server.api.heyBuddyApi
import com.heybuddy.server.devices.DeviceStore
import com.heybuddy.server.net.MacReachability
import com.heybuddy.server.pairing.PairingManager
import com.heybuddy.server.terminal.LiveTerminals
import com.heybuddy.server.terminal.TerminalPipe
import com.heybuddy.server.terminal.TerminalTicketStore
import com.heybuddy.server.tmux.TmuxRunner
import com.heybuddy.server.tmux.TmuxSession
import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.api.DevicePlatform
import com.heybuddy.shared.pairing.PairingCode
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.server.engine.connector
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The CLI against the real server routes (Ktor test host): link as a Mac, list, open, type, resize, leave. */
class EndToEndTest {

    private class FakeTmux(var sessions: List<TmuxSession>) : TmuxRunner {
        override val tmuxPath = "/fake/tmux"

        override fun baseCommand() = listOf("/fake/tmux")

        override fun listSessions() = sessions

        override fun scrollPane(session: String, lines: Int) = true

        override fun cancelPaneMode(session: String) = Unit
    }

    /** Echoes typed bytes back, like a shell with echo on. */
    private class EchoPipe(val cols: Int, val rows: Int) : TerminalPipe {
        private val chunks = Channel<ByteArray>(Channel.UNLIMITED)
        val resizes = CopyOnWriteArrayList<Pair<Int, Int>>()

        override val output: Flow<ByteArray> = chunks.receiveAsFlow()

        override fun write(bytes: ByteArray) {
            chunks.trySend(bytes)
        }

        override fun resize(cols: Int, rows: Int) {
            resizes.add(cols to rows)
            chunks.trySend("resized ${cols}x$rows".toByteArray())
        }

        override fun close() {
            chunks.close()
        }
    }

    private val root = Files.createTempDirectory("heybuddy-cli-e2e").toFile()
    private val devices = DeviceStore(file = root.resolve("devices.json"))
    private val pairing = PairingManager(
        macName = { MAC_NAME },
        reachability = { MacReachability(codeAddress = MAC_ADDRESS, hosts = emptyList()) }
    ).apply { start(HeyBuddy.DEFAULT_PORT) }
    private val tmux = FakeTmux(
        listOf(
            TmuxSession(name = "heybuddy-qa-cli-1", createdEpochSeconds = 1_700_000_000, attachedClients = 1, command = "2.1.331", path = "/Users/me/qa-cli"),
            TmuxSession(name = "buddy-other-7", createdEpochSeconds = 1_700_000_000, attachedClients = 0, command = "zsh", path = "/tmp")
        )
    )
    private val pipes = CopyOnWriteArrayList<EchoPipe>()
    private val api = ApiDependencies(
        devices = devices,
        pairing = pairing,
        tmux = tmux,
        tickets = TerminalTicketStore(),
        liveTerminals = LiveTerminals(),
        pipeFactory = { _, cols, rows -> EchoPipe(cols, rows).also { pipes.add(it) } },
        macName = { MAC_NAME },
        onPaired = {}
    )
    private val store = CredentialStore.inHome(root)

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun cliTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        // The test host answers only at its connectors, so the Mac lives at the code's address.
        engine {
            connector {
                host = MAC_ADDRESS
                port = HeyBuddy.DEFAULT_PORT
            }
        }
        application { heyBuddyApi(api) }
        block()
    }

    private fun ApplicationTestBuilder.cli(console: FakeConsole): HeyBuddyCli {
        val httpClient = createClient {
            install(HttpTimeout)
            install(WebSockets)
        }
        return HeyBuddyCli(
            repository = MacRepository(store = store, client = MacClient(httpClient)),
            relay = TerminalRelay(httpClient = httpClient, console = console),
            console = console,
            deviceName = { "qa-box" },
            platform = DevicePlatform.Mac,
            version = "test"
        )
    }

    private fun code() = pairing.code.value!!.text

    @Test
    fun firstRunLinksOpensTheOnlyTerminalTypesResizesAndLeaves() = cliTest {
        val console = FakeConsole(lines = listOf(code()))
        console.type(waitFor = "", text = "echo cli-ok\r")
        console.resize(waitFor = "echo cli-ok", cols = 120, rows = 40)
        console.type(waitFor = "resized 120x40", text = "~.")

        val exit = cli(console).run(CliCommand.Guided)

        assertEquals(0, exit, console.errors.joinToString())
        assertEquals(listOf("Code from the Mac: "), console.prompts)
        assertTrue(console.printed.contains("Linked to $MAC_NAME."))
        val device = devices.devices.value.single()
        assertEquals(DevicePlatform.Mac, device.platform)
        assertEquals("qa-box", device.name)
        assertTrue(console.screenText.contains("echo cli-ok\r"))
        assertEquals(100 to 30, pipes.single().cols to pipes.single().rows)
        assertEquals(listOf(120 to 40), pipes.single().resizes)
        assertEquals(1, console.rawEntered)
        assertEquals(1, console.rawLeft)
        assertEquals("Left qa-cli. Claude keeps running on $MAC_NAME.", console.printed.last())
    }

    @Test
    fun aWrongCodeAtThePromptSaysTriesLeftAndAsksAgain() = cliTest {
        val real = pairing.code.value!!.link.code
        val wrong = real.copy(secret = (real.secret + 1) % PairingCode.MAX_SECRET).toText()
        val console = FakeConsole(lines = listOf(wrong, code()))

        val exit = cli(console).run(CliCommand.Link(null))

        assertEquals(0, exit, console.errors.joinToString())
        assertEquals(listOf("That code is not right. 4 tries left."), console.errors)
        assertEquals(1, devices.devices.value.size)
    }

    @Test
    fun listsAndOpensByName() = cliTest {
        cli(FakeConsole()).run(CliCommand.Link(code()))
        val console = FakeConsole()
        console.type(waitFor = "", text = "~.")

        assertEquals(0, cli(console).run(CliCommand.ListTerminals))
        assertTrue(console.printed.single().startsWith("  1  $MAC_NAME  qa-cli  claude · "), console.printed.single())

        assertEquals(0, cli(console).run(CliCommand.Attach("qa")))
        assertEquals(1, pipes.size)
    }

    @Test
    fun theTerminalEndingOnTheMacSaysSo() = cliTest {
        cli(FakeConsole()).run(CliCommand.Link(code()))
        val console = FakeConsole()
        console.type(waitFor = "", text = "bye")
        val opened = Thread {
            val deadline = System.currentTimeMillis() + WAIT_MILLIS
            while ((pipes.isEmpty() || !console.screenText.contains("bye")) && System.currentTimeMillis() < deadline) {
                Thread.sleep(POLL_MILLIS)
            }
            pipes.firstOrNull()?.close()
        }.apply { start() }

        val exit = cli(console).run(CliCommand.Attach(null))
        opened.join()

        assertEquals(0, exit, console.errors.joinToString())
        assertEquals("Terminal ended on $MAC_NAME", console.printed.last())
    }

    @Test
    fun aRemovedMachineIsToldToLinkAgainAndForgetsTheMac() = cliTest {
        cli(FakeConsole()).run(CliCommand.Link(code()))
        devices.remove(devices.devices.value.single().id)
        val console = FakeConsole()

        val exit = cli(console).run(CliCommand.ListTerminals)

        assertEquals(1, exit)
        assertTrue(console.errors.single().startsWith("This machine was removed from $MAC_NAME"))
        assertEquals(emptyList(), store.macs())
    }

    @Test
    fun noTerminalsSaysWhereToStartOne() = cliTest {
        tmux.sessions = emptyList()
        cli(FakeConsole()).run(CliCommand.Link(code()))
        val console = FakeConsole()

        val exit = cli(console).run(CliCommand.Guided)

        assertEquals(1, exit)
        assertEquals(listOf("No terminals yet. Type claude in a terminal on $MAC_NAME."), console.errors)
    }

    @Test
    fun unlinkRemovesThisMachineFromTheMacAndHere() = cliTest {
        cli(FakeConsole()).run(CliCommand.Link(code()))
        val console = FakeConsole()

        val exit = cli(console).run(CliCommand.Unlink(null))

        assertEquals(0, exit)
        assertEquals(listOf("Unlinked from $MAC_NAME."), console.printed)
        assertEquals(emptyList(), devices.devices.value)
        assertEquals(emptyList(), store.macs())
    }

    private companion object {
        const val MAC_NAME = "Test Mac"
        const val MAC_ADDRESS = "100.64.0.9"
        const val POLL_MILLIS = 10L
        const val WAIT_MILLIS = 5_000L
    }
}
