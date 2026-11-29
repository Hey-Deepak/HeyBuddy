package com.heybuddy.server.net

import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.tailscale.TailscaleCli
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** How a phone can reach this Mac: [codeAddress] goes in the pairing code, [hosts] are fallbacks in the link. */
data class MacReachability(
    val codeAddress: String,
    val hosts: List<String>
)

/** One IPv4 on one interface. */
data class InterfaceAddress(
    val interfaceName: String,
    val address: InetAddress
)

class MacAddresses(
    private val tailscale: TailscaleCli,
    private val defaultInterface: () -> String?,
    private val interfaces: () -> List<InterfaceAddress> = ::systemIpv4Addresses
) {

    fun current(): MacReachability {
        val addresses = interfaces()
        val status = tailscale.status()?.takeIf { it.isRunning }
        val tailscaleIpv4 = status?.ipv4 ?: addresses.firstOrNull { isTailscale(it) }?.address?.hostAddress
        val routeInterface = defaultInterface()
        val hotspotIpv4 = addresses.firstOrNull { it.interfaceName == routeInterface && !isTailscale(it) }?.address?.hostAddress
        val others = addresses
            .filter { !isTailscale(it) && NetworkAccessPolicy.isPrivateIpv4(it.address) }
            .map { it.address.hostAddress }

        val codeAddress = tailscaleIpv4 ?: hotspotIpv4 ?: LOOPBACK
        val hosts = (listOfNotNull(status?.magicDnsName, tailscaleIpv4, hotspotIpv4) + others)
            .distinct()
            .filter { it != codeAddress }
            .take(MAX_HOSTS)
        return MacReachability(codeAddress = codeAddress, hosts = hosts)
    }

    private fun isTailscale(address: InterfaceAddress): Boolean {
        return NetworkAccessPolicy.isTunnel(address.interfaceName) && NetworkAccessPolicy.isTailnet(address.address)
    }

    companion object {
        const val LOOPBACK = "127.0.0.1"

        // The link sits in a QR code; a handful of fallbacks keeps it easy to scan.
        private const val MAX_HOSTS = 5

        fun systemIpv4Addresses(): List<InterfaceAddress> {
            val all = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
            return all
                .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
                .flatMap { networkInterface ->
                    networkInterface.inetAddresses.toList()
                        .filterIsInstance<Inet4Address>()
                        .filter { !it.isLinkLocalAddress && !it.isLoopbackAddress }
                        .map { InterfaceAddress(interfaceName = networkInterface.name, address = it) }
                }
        }
    }
}

private const val SCUTIL_TIMEOUT_MILLIS = 3_000L

/** The name set in System Settings > General > Sharing, e.g. "Asha's MacBook Pro". */
fun macComputerName(processRunner: ProcessRunner): String {
    val result = processRunner.run(command = listOf("/usr/sbin/scutil", "--get", "ComputerName"), timeoutMillis = SCUTIL_TIMEOUT_MILLIS)
    return result.output.trim().takeIf { result.ok && it.isNotEmpty() }
        ?: runCatching { InetAddress.getLocalHost().hostName }.getOrDefault("Mac")
}
