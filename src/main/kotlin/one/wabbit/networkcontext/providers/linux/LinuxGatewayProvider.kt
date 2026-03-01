package one.wabbit.networkcontext.providers.linux

import one.wabbit.networkcontext.GatewayInfo
import one.wabbit.networkcontext.GatewayProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class LinuxGatewayProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(3))
) : GatewayProvider {

    override fun getGateway(): GatewayInfo? {
        // Prefer `ip route`.
        val ipRes = runner.run("ip", "route", "show", "default", timeout = Duration.ofSeconds(2))
        if (ipRes.exitCode == 0) {
            val line = ipRes.stdout.lines().firstOrNull { it.trim().startsWith("default ") }
            if (line != null) {
                val gw = Regex("""\bvia\s+([^\s]+)""").find(line)?.groupValues?.getOrNull(1)
                val dev = Regex("""\bdev\s+([^\s]+)""").find(line)?.groupValues?.getOrNull(1)
                if (gw != null || dev != null) return GatewayInfo(ipv4Gateway = gw, interfaceName = dev)
            }
        }

        // Fallback: `route -n` (older systems).
        val rRes = runner.run("route", "-n", timeout = Duration.ofSeconds(2))
        if (rRes.exitCode != 0) return null
        // Typical:
        // 0.0.0.0         192.168.1.1     0.0.0.0         UG    600    0        0 wlp3s0
        for (line in rRes.stdout.lines()) {
            val t = line.trim()
            if (!t.startsWith("0.0.0.0")) continue
            val parts = t.split(Regex("\\s+"))
            if (parts.size < 8) continue
            val gw = parts.getOrNull(1)
            val netif = parts.lastOrNull()
            return GatewayInfo(ipv4Gateway = gw, interfaceName = netif)
        }
        return null
    }
}
