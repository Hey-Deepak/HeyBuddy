package com.heybuddy.server.net

import com.heybuddy.server.process.ProcessRunner
import java.io.File
import java.net.InetAddress

/** The Mac's default route; when the phone's hotspot carries the Mac, [address] is the phone. */
data class DefaultGateway(
    val address: InetAddress,
    val interfaceName: String
)

fun interface DefaultGatewayLookup {
    fun current(): DefaultGateway?

    companion object {
        val NONE = DefaultGatewayLookup { null }
    }
}

/** Parses `route -n get default` (macOS). Only an IPv4 literal counts, so parsing never does DNS. */
object RouteOutput {

    private val GATEWAY_LINE = Regex("""^\s*gateway:\s*(\S+)\s*$""", RegexOption.MULTILINE)
    private val INTERFACE_LINE = Regex("""^\s*interface:\s*(\S+)\s*$""", RegexOption.MULTILINE)
    private val IPV4_LITERAL = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    fun parse(output: String): DefaultGateway? {
        val gateway = GATEWAY_LINE.find(output)?.groupValues?.get(1)?.takeIf { IPV4_LITERAL.matches(it) } ?: return null
        val interfaceName = INTERFACE_LINE.find(output)?.groupValues?.get(1) ?: return null
        val address = runCatching { InetAddress.getByName(gateway) }.getOrNull() ?: return null
        return DefaultGateway(address = address, interfaceName = interfaceName)
    }

    /** Only the interface; a VPN default route has no gateway address but still names the interface. */
    fun parseInterface(output: String): String? = INTERFACE_LINE.find(output)?.groupValues?.get(1)
}

/** Asks the routing table; null when `route` is missing, slow or shows no IPv4 gateway. */
class RouteCommandGatewayLookup(private val processRunner: ProcessRunner) : DefaultGatewayLookup {

    override fun current(): DefaultGateway? = RouteOutput.parse(routeOutput() ?: return null)

    fun defaultInterface(): String? = RouteOutput.parseInterface(routeOutput() ?: return null)

    private fun routeOutput(): String? {
        if (!File(ROUTE_BINARY).canExecute()) return null
        val result = processRunner.run(command = listOf(ROUTE_BINARY, "-n", "get", "default"), timeoutMillis = ROUTE_TIMEOUT_MILLIS)
        return result.output.takeIf { result.ok }
    }

    private companion object {
        const val ROUTE_BINARY = "/sbin/route"
        const val ROUTE_TIMEOUT_MILLIS = 2_000L
    }
}

/** Remembers [source]'s answer (including "none") for [ttlMillis], so connections don't each run `route`. */
class CachedGatewayLookup(
    private val source: DefaultGatewayLookup,
    private val ttlMillis: Long = GATEWAY_CACHE_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis
) : DefaultGatewayLookup {

    private var cached: DefaultGateway? = null
    private var fetchedAt: Long? = null

    @Synchronized
    override fun current(): DefaultGateway? {
        val now = clock()
        val last = fetchedAt
        if (last == null || now - last >= ttlMillis) {
            cached = source.current()
            fetchedAt = now
        }
        return cached
    }

    private companion object {
        const val GATEWAY_CACHE_MILLIS = 30_000L
    }
}
