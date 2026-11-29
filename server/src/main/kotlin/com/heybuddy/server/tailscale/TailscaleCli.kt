package com.heybuddy.server.tailscale

import com.heybuddy.server.process.Executables
import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.shared.pairing.PairingCode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The part of `tailscale status --json` Hey Buddy reads. */
@Serializable
data class TailscaleStatus(
    @SerialName("BackendState") val backendState: String = "",
    @SerialName("AuthURL") val authUrl: String = "",
    @SerialName("Self") val self: Node? = null
) {

    @Serializable
    data class Node(
        @SerialName("HostName") val hostName: String = "",
        @SerialName("DNSName") val dnsName: String = "",
        @SerialName("TailscaleIPs") val tailscaleIps: List<String> = emptyList()
    )

    val isRunning get() = backendState == RUNNING
    val needsLogin get() = backendState == NEEDS_LOGIN || backendState == NO_STATE
    val isStopped get() = backendState == STOPPED

    val ipv4 get() = self?.tailscaleIps?.firstOrNull { PairingCode.parseIpv4(it) != null }

    /** `my-mac.tailnet.ts.net`, without the trailing dot. */
    val magicDnsName get() = self?.dnsName?.trimEnd('.')?.takeIf { it.isNotEmpty() }

    /** What the user calls this Mac on the tailnet: the first label of the MagicDNS name. */
    val machineName get() = magicDnsName?.substringBefore('.') ?: self?.hostName?.takeIf { it.isNotEmpty() }

    companion object {
        const val RUNNING = "Running"
        const val NEEDS_LOGIN = "NeedsLogin"
        const val NO_STATE = "NoState"
        const val STOPPED = "Stopped"

        // Signed out, Tailscale sends null for lists such as TailscaleIPs.
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        /** Warnings may come before the JSON (for example a client/daemon version mismatch). */
        fun parse(output: String): TailscaleStatus? {
            val start = output.indexOf('{')
            if (start < 0) return null
            return try {
                json.decodeFromString(serializer(), output.substring(start))
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}

open class TailscaleCli(private val processRunner: ProcessRunner) {

    /** The app bundle, Homebrew, or the standalone install; any of them is fine. */
    open fun path(): String? = Executables.find(name = "tailscale", candidates = CANDIDATES)

    fun isAppBundle(path: String) = path == APP_CLI

    /** Null when the CLI is missing or its daemon doesn't answer. */
    open fun status(): TailscaleStatus? {
        val cli = path() ?: return null
        val result = processRunner.run(command = listOf(cli, "status", "--json"), timeoutMillis = STATUS_TIMEOUT_MILLIS)
        return TailscaleStatus.parse(result.output)
    }

    companion object {
        const val APP_CLI = "/Applications/Tailscale.app/Contents/MacOS/Tailscale"
        private val CANDIDATES = listOf(APP_CLI, "/opt/homebrew/bin/tailscale", "/usr/local/bin/tailscale")
        private const val STATUS_TIMEOUT_MILLIS = 5_000L
    }
}
