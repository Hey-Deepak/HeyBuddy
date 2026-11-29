package com.heybuddy.server.net

import java.net.InetAddress

/** Who may connect: this Mac, Tailscale on a tunnel interface, or the hotspot phone that is the Mac's gateway. */
object NetworkAccessPolicy {

    private val TAILNET_IPV4_PREFIX = byteArrayOf(100, 64, 0, 0)
    private const val TAILNET_IPV4_PREFIX_BITS = 10

    private val TAILNET_IPV6_PREFIX = byteArrayOf(0xfd.toByte(), 0x7a, 0x11, 0x5c, 0xa1.toByte(), 0xe0.toByte())
    private const val TAILNET_IPV6_PREFIX_BITS = 48

    private val TUNNEL_INTERFACE_PREFIXES = listOf("utun", "tailscale")

    // RFC 1918 private IPv4 ranges.
    private val PRIVATE_IPV4_RANGES = listOf(
        byteArrayOf(10, 0, 0, 0) to 8,
        byteArrayOf(172.toByte(), 16, 0, 0) to 12,
        byteArrayOf(192.toByte(), 168.toByte(), 0, 0) to 16
    )
    private const val IPV4_BYTES = 4
    private const val BITS_PER_BYTE = 8

    fun isAllowed(remote: InetAddress, local: InetAddress, localInterfaceName: String?, gateway: DefaultGateway?): Boolean {
        return isLoopback(remote, local) ||
            isTailnetLink(remote, local, localInterfaceName) ||
            isHotspotGateway(remote, local, localInterfaceName, gateway)
    }

    fun isLoopback(remote: InetAddress, local: InetAddress) = remote.isLoopbackAddress && local.isLoopbackAddress

    fun isTailnetLink(remote: InetAddress, local: InetAddress, localInterfaceName: String?): Boolean {
        return isTailnet(remote) && isTailnet(local) && isTunnel(localInterfaceName)
    }

    /** The private [gateway] itself, reached on the interface it routes through. */
    fun isHotspotGateway(remote: InetAddress, local: InetAddress, localInterfaceName: String?, gateway: DefaultGateway?): Boolean {
        return gateway != null &&
            isPrivateIpv4(gateway.address) &&
            remote == gateway.address &&
            isPrivateIpv4(local) &&
            localInterfaceName != null &&
            localInterfaceName == gateway.interfaceName
    }

    fun isPrivateIpv4(address: InetAddress): Boolean {
        val bytes = address.address
        return bytes.size == IPV4_BYTES && PRIVATE_IPV4_RANGES.any { (prefix, bits) -> hasPrefix(bytes, prefix, bits) }
    }

    fun isTailnet(address: InetAddress): Boolean {
        val bytes = address.address
        return when (bytes.size) {
            IPV4_BYTES -> hasPrefix(bytes, TAILNET_IPV4_PREFIX, TAILNET_IPV4_PREFIX_BITS)
            else -> hasPrefix(bytes, TAILNET_IPV6_PREFIX, TAILNET_IPV6_PREFIX_BITS)
        }
    }

    fun isTunnel(interfaceName: String?): Boolean {
        return interfaceName != null && TUNNEL_INTERFACE_PREFIXES.any { interfaceName.startsWith(it) }
    }

    private fun hasPrefix(address: ByteArray, prefix: ByteArray, bits: Int): Boolean {
        val fullBytes = bits / BITS_PER_BYTE
        val remainderBits = bits % BITS_PER_BYTE
        for (index in 0 until fullBytes) {
            if (address[index] != prefix[index]) return false
        }
        if (remainderBits == 0) return true
        val mask = (0xff shl (BITS_PER_BYTE - remainderBits)) and 0xff
        return (address[fullBytes].toInt() and mask) == (prefix[fullBytes].toInt() and mask)
    }
}
