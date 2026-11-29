package com.heybuddy.server

import com.heybuddy.server.api.ApiDependencies
import com.heybuddy.server.api.heyBuddyApi
import com.heybuddy.server.devices.DeviceStore
import com.heybuddy.server.devices.PairedDevice
import com.heybuddy.server.net.CachedGatewayLookup
import com.heybuddy.server.net.MacAddresses
import com.heybuddy.server.net.RouteCommandGatewayLookup
import com.heybuddy.server.net.admitOnlyTrustedNetworks
import com.heybuddy.server.net.macComputerName
import com.heybuddy.server.pairing.ActiveCode
import com.heybuddy.server.pairing.PairingManager
import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.tailscale.TailscaleCli
import com.heybuddy.server.terminal.LiveTerminals
import com.heybuddy.server.terminal.TerminalBridge
import com.heybuddy.server.terminal.TerminalTicketStore
import com.heybuddy.server.tmux.TmuxCli
import com.heybuddy.server.tmux.TmuxRunner
import com.heybuddy.server.usb.UsbBridge
import com.heybuddy.server.usb.UsbPhone
import com.heybuddy.shared.HeyBuddy
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.net.BindException

/**
 * The engine inside the Mac app: HTTP/WS server, pairing, paired phones, USB phones.
 * The app reads its state from the flows below and never touches Ktor.
 */
class HeyBuddyServer(
    private val paths: MacPaths,
    private val processRunner: ProcessRunner = ProcessRunner(),
    private val tmux: TmuxRunner = TmuxCli(processRunner),
    private val usbEnabled: Boolean = true
) {

    sealed class Status {
        data object Starting : Status()
        data class Running(val port: Int) : Status()
        data class Failed(val message: String) : Status()
    }

    private val logger = LoggerFactory.getLogger(HeyBuddyServer::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val gateway = RouteCommandGatewayLookup(processRunner)
    private val addresses = MacAddresses(tailscale = TailscaleCli(processRunner), defaultInterface = gateway::defaultInterface)
    private val usb = UsbBridge(processRunner)
    private val liveTerminals = LiveTerminals()

    val macName: String by lazy { macComputerName(processRunner) }

    private val deviceStore by lazy { DeviceStore(paths.devicesFile) }
    private val pairingManager = PairingManager(macName = { macName }, reachability = addresses::current)

    private val statusState = MutableStateFlow<Status>(Status.Starting)
    val status: StateFlow<Status> = statusState.asStateFlow()

    /** The code and link the Mac shows now; null until the server is up. */
    val pairing: StateFlow<ActiveCode?> = pairingManager.code

    val devices: StateFlow<List<PairedDevice>> get() = deviceStore.devices

    /** Ids of phones with a terminal open right now. */
    val devicesInTerminal: StateFlow<Set<String>> = liveTerminals.devices

    val usbPhones: StateFlow<List<UsbPhone>> = usb.phones
    val usbAvailable: StateFlow<Boolean> = usb.available

    private val pairedEvents = MutableSharedFlow<PairedDevice>(extraBufferCapacity = EVENT_BUFFER)

    /** Fires once each time a phone pairs. */
    val paired: SharedFlow<PairedDevice> = pairedEvents.asSharedFlow()

    private var engine: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>? = null

    /** Binds the first free port of 7337..7340 on all interfaces. Blocking: call it off the main thread. Never throws; see [status]. */
    @Synchronized
    fun start() {
        if (engine != null) return
        try {
            bindFirstFreePort()
        } catch (e: Exception) {
            logger.error("Server failed to start", e)
            statusState.value = Status.Failed("Hey Buddy couldn't start its server: ${e.message ?: e::class.simpleName}")
        }
    }

    private fun bindFirstFreePort() {
        PrivateFiles.ensureDir(paths.dataDir)
        PrivateFiles.ensureDir(paths.logsDir)

        val api = ApiDependencies(
            devices = deviceStore,
            pairing = pairingManager,
            tmux = tmux,
            tickets = TerminalTicketStore(),
            liveTerminals = liveTerminals,
            pipeFactory = { id, cols, rows ->
                TerminalBridge(tmuxCommand = tmux.baseCommand() ?: error("tmux not found"), sessionName = id, cols = cols, rows = rows)
            },
            macName = { macName },
            onPaired = { pairedEvents.tryEmit(it) }
        )

        for (port in HeyBuddy.DEFAULT_PORT until HeyBuddy.DEFAULT_PORT + HeyBuddy.PORT_CHOICES) {
            val candidate = createEngine(port, api)
            try {
                candidate.start(wait = false)
            } catch (e: Exception) {
                if (!isBindFailure(e)) throw e
                logger.info("Port {} is busy, trying the next one", port)
                candidate.stop(0, 0)
                continue
            }
            engine = candidate
            pairingManager.start(port)
            statusState.value = Status.Running(port)
            logger.info("Hey Buddy server listening on port {}", port)
            launchBackgroundWork(port)
            return
        }
        val last = HeyBuddy.DEFAULT_PORT + HeyBuddy.PORT_CHOICES - 1
        statusState.value = Status.Failed("Ports ${HeyBuddy.DEFAULT_PORT}–$last are all in use by other apps.")
    }

    fun stop() {
        engine?.stop(STOP_GRACE_MILLIS, STOP_TIMEOUT_MILLIS)
        engine = null
        scope.cancel()
    }

    /** Deletes the phone's key, so it can't connect again without a new code, and ends its open terminals. */
    fun removeDevice(id: String) {
        deviceStore.remove(id)
        liveTerminals.closeAll(id)
    }

    fun newCode() {
        if (status.value is Status.Running) pairingManager.rotate()
    }

    private fun createEngine(port: Int, api: ApiDependencies) = embeddedServer(Netty, configure = {
        connector {
            host = ALL_INTERFACES
            this.port = port
        }
        admitOnlyTrustedNetworks(CachedGatewayLookup(gateway))
    }) {
        heyBuddyApi(api)
    }

    private fun launchBackgroundWork(port: Int) {
        scope.launch {
            var tick = 0
            while (isActive) {
                delay(CODE_EXPIRY_CHECK_MILLIS)
                tick++
                runCatching {
                    pairingManager.rotateIfExpired()
                    if (tick % ADDRESS_CHECK_EVERY_TICKS == 0) pairingManager.refreshAddresses()
                }.onFailure { logger.warn("Code refresh failed: {}", it.toString()) }
            }
        }
        // Never in the startup path: Buddy once took 100 s to open its port while it waited on adb.
        if (usbEnabled) usb.start(scope, port)
    }

    private fun isBindFailure(error: Throwable): Boolean {
        return generateSequence(error) { it.cause }.any { it is BindException }
    }

    companion object {
        private const val ALL_INTERFACES = "0.0.0.0"
        private const val CODE_EXPIRY_CHECK_MILLIS = 5_000L
        private const val ADDRESS_CHECK_EVERY_TICKS = 6
        private const val STOP_GRACE_MILLIS = 500L
        private const val STOP_TIMEOUT_MILLIS = 2_000L
        private const val EVENT_BUFFER = 8
    }
}
