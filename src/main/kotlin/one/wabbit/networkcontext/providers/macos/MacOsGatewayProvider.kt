package one.wabbit.networkcontext.providers.macos

import one.wabbit.networkcontext.GatewayInfo
import one.wabbit.networkcontext.GatewayProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class MacOsGatewayProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(3))
) : GatewayProvider {

    override fun getGateway(): GatewayInfo? {
        val res = runner.run("route", "-n", "get", "default", timeout = Duration.ofSeconds(2))
        if (res.exitCode != 0) return null
        var gw: String? = null
        var netif: String? = null
        res.stdout.lines().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("gateway:") -> gw = t.substringAfter("gateway:").trim()
                t.startsWith("interface:") -> netif = t.substringAfter("interface:").trim()
            }
        }
        return GatewayInfo(ipv4Gateway = gw, interfaceName = netif)
    }
}
