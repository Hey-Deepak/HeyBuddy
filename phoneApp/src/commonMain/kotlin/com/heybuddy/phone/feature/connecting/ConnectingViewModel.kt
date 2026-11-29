package com.heybuddy.phone.feature.connecting

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.heybuddy.base.BaseViewModel
import com.heybuddy.base.BusinessException
import com.heybuddy.base.execute
import com.heybuddy.base.readableMessage
import com.heybuddy.base.ui.comp.Status
import com.heybuddy.phone.data.LinkedMacRepository
import com.heybuddy.phone.data.MacClient
import com.heybuddy.phone.data.MacException
import com.heybuddy.phone.data.PairingInbox
import com.heybuddy.phone.domain.model.LinkedMac
import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.DeviceInfo
import com.heybuddy.phone.platform.UsageEvents
import com.heybuddy.shared.api.PairRequest
import com.heybuddy.shared.pairing.PairingCode
import com.heybuddy.shared.pairing.PairingLink
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class ConnectingViewModel(
    private val pairingInbox: PairingInbox,
    private val macClient: MacClient,
    private val repository: LinkedMacRepository,
    private val deviceInfo: DeviceInfo,
    private val analytics: Analytics
) : BaseViewModel() {

    enum class Stage(val title: String, val failedTitle: String) {
        Find("Found your Mac", "Couldn't find your Mac"),
        Pair("Code accepted", "Code not accepted"),
        Open("Opening your terminals", "Couldn't open your terminals")
    }

    data class StageState(
        val status: Status = Status.NotYet,
        val detail: String = ""
    )

    fun titleOf(stage: Stage): String {
        return if (stages.getValue(stage).status == Status.Failed) stage.failedTitle else stage.title
    }

    // TryAgain repeats the failed step; NewCode sends the user back for a fresh code.
    enum class Fix { TryAgain, NewCode }

    var macName by mutableStateOf("")
        private set

    var stages by mutableStateOf(Stage.entries.associateWith { StageState() })
        private set

    var fix by mutableStateOf<Fix?>(null)
        private set

    var linked by mutableStateOf(false)
        private set

    private var link: PairingLink? = null
    private var paired = false

    fun start() {
        if (link != null) return
        val taken = pairingInbox.take()
        if (taken == null) {
            update(Stage.Find, Status.Failed, "No code to connect with")
            fix = Fix.NewCode
            return
        }
        link = taken.link
        macName = taken.link.macName
        analytics.event(UsageEvents.PAIR_START, mapOf("method" to taken.method.wire))
        connect()
    }

    fun connect() {
        val link = link ?: return
        fix = null
        execute(showLoader = false) {
            var stage = Stage.Find
            try {
                if (!paired) {
                    val host = findMac(link)
                    stage = Stage.Pair
                    pair(link, host)
                }
                stage = Stage.Open
                openTerminals()
                linked = true
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                analytics.event(UsageEvents.PAIR_ERROR, mapOf("kind" to MacException.kindOf(e), "stage" to stage.name.lowercase()))
                if (e !is MacException && e !is BusinessException) analytics.recordError(e, where = "connect_${stage.name.lowercase()}")
                val detail = if (e is MacException.Unreachable) UNREACHABLE_TEXT else readableMessage(e)
                update(stage, Status.Failed, detail)
                fix = if (e is BusinessException) Fix.NewCode else Fix.TryAgain
            }
        }
    }

    private suspend fun findMac(link: PairingLink): String {
        // The link never lists 127.0.0.1 (USB cable, simulator); MacClient asks it last, and only when its gate allows.
        analytics.breadcrumb("connect: finding the Mac")
        val hosts = macClient.hostsToAsk(LinkedMac.withLoopback(validHosts(link)))
        update(Stage.Find, Status.Working, "Trying ${hosts.joinToString()}")
        update(Stage.Pair, Status.NotYet)
        update(Stage.Open, Status.NotYet)
        return macClient.findMac(hosts, link.code.port) ?: throw MacException.Unreachable()
    }

    private suspend fun pair(link: PairingLink, host: String) {
        update(Stage.Find, Status.Done, describeHost(host))
        update(Stage.Pair, Status.Working, "Checking the code")
        analytics.breadcrumb("connect: pairing")
        val request = PairRequest(
            code = link.code.toText(),
            deviceName = deviceInfo.name,
            platform = deviceInfo.platform
        )
        val response = macClient.pair(host, link.code.port, request)
        val mac = LinkedMac(
            name = response.macName,
            hosts = validHosts(link),
            port = link.code.port,
            deviceId = response.deviceId,
            lastGoodHost = host
        )
        repository.save(mac, response.deviceKey)
        paired = true
        analytics.event(UsageEvents.PAIR_SUCCESS)
        macName = response.macName
        update(Stage.Pair, Status.Done, "this phone now has its own key")
    }

    private suspend fun openTerminals() {
        update(Stage.Open, Status.Working, "")
        analytics.breadcrumb("connect: opening terminals")
        repository.terminals()
        update(Stage.Open, Status.Done, "")
    }

    private fun validHosts(link: PairingLink) = link.allHosts().filter { LinkedMac.isValidHost(it) }

    private fun update(stage: Stage, status: Status, detail: String = "") {
        stages = stages + (stage to StageState(status, detail))
    }

    companion object {
        private const val UNREACHABLE_TEXT = "Can't reach your Mac. Is Tailscale on, or the cable/hotspot connected?"
        private const val USB_HOST = "127.0.0.1"
        private const val EMULATOR_HOST = "10.0.2.2"

        /** Says which of the three ways reached the Mac. */
        fun describeHost(host: String): String {
            return when {
                host == USB_HOST -> "over the USB cable"
                host == EMULATOR_HOST -> "from the emulator"
                isTailscale(host) -> "on Tailscale at $host"
                else -> "at $host"
            }
        }

        // Tailscale hands out 100.64.0.0/10.
        private fun isTailscale(host: String): Boolean {
            val address = PairingCode.parseIpv4(host) ?: return host.endsWith(".ts.net")
            val firstOctet = address shr 24
            val secondOctet = (address shr 16) and 0xFF
            return firstOctet == 100L && secondOctet in 64L..127L
        }
    }
}
