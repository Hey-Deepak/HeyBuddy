package com.heybuddy.server.net

import io.ktor.server.netty.NettyApplicationEngine
import io.netty.channel.ChannelFuture
import io.netty.channel.ChannelHandler
import io.netty.channel.ChannelHandlerContext
import io.netty.handler.ipfilter.AbstractRemoteAddressFilter
import org.slf4j.LoggerFactory
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap

private const val HANDLER_NAME = "heybuddy-network-access"

/** Closes connections that [NetworkAccessPolicy] refuses, before any HTTP is parsed. */
@ChannelHandler.Sharable
class NetworkAccessFilter(
    // Asked only for private IPv4 peers, so loopback and Tailscale never wait on it.
    private val gatewayLookup: DefaultGatewayLookup,
    // Looked up per connection, so Tailscale coming up later still works.
    private val interfaceNameOf: (InetAddress) -> String? = { NetworkInterface.getByInetAddress(it)?.name }
) : AbstractRemoteAddressFilter<InetSocketAddress>() {

    private val logger = LoggerFactory.getLogger(NetworkAccessFilter::class.java)
    private val warnedRemotes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // Netty removes this handler before calling accept, so any failure here must refuse, not pass.
    override fun accept(ctx: ChannelHandlerContext, remoteAddress: InetSocketAddress): Boolean {
        return try {
            val local = ctx.channel().localAddress() as? InetSocketAddress
            local != null && admits(remoteAddress.address, local.address)
        } catch (e: Exception) {
            warnOnce(remoteAddress.hostString, "Refused {}: access check failed ({})", e)
            false
        }
    }

    private fun admits(remote: InetAddress, local: InetAddress): Boolean {
        if (NetworkAccessPolicy.isLoopback(remote, local)) return true
        val interfaceName = interfaceNameOf(local)
        if (NetworkAccessPolicy.isTailnetLink(remote, local, interfaceName)) return true
        return NetworkAccessPolicy.isPrivateIpv4(remote) &&
            NetworkAccessPolicy.isHotspotGateway(remote, local, interfaceName, gatewayLookup.current())
    }

    override fun channelRejected(ctx: ChannelHandlerContext, remoteAddress: InetSocketAddress): ChannelFuture? {
        warnOnce(remoteAddress.hostString, "Refused {}: only this Mac, Tailscale and the hotspot phone may connect")
        return null
    }

    // Once per address, so a phone retrying on the LAN doesn't flood the log.
    private fun warnOnce(address: String, message: String, cause: Exception? = null) {
        if (!warnedRemotes.add(address)) return
        if (cause == null) logger.warn(message, address) else logger.warn(message, address, cause.toString())
    }
}

/** Puts [NetworkAccessFilter] first in every connection's pipeline. */
fun NettyApplicationEngine.Configuration.admitOnlyTrustedNetworks(gateway: DefaultGatewayLookup) {
    val filter = NetworkAccessFilter(gateway)
    channelPipelineConfig = { addFirst(HANDLER_NAME, filter) }
}
