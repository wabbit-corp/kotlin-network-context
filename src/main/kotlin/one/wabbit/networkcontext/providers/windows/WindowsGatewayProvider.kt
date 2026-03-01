package one.wabbit.networkcontext.providers.windows

import one.wabbit.networkcontext.GatewayInfo
import one.wabbit.networkcontext.GatewayProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class WindowsGatewayProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4))
) : GatewayProvider {

    override fun getGateway(): GatewayInfo? {
        // Use PowerShell to avoid locale-dependent parsing of ipconfig/route.
        val script = $$"""
            $c = Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -ne $null } | Select-Object -First 1
            if ($c -ne $null) {
              'gw=' + $c.IPv4DefaultGateway.NextHop
              'if=' + $c.InterfaceAlias
            }
        """.trimIndent()

        val res = WindowsPowerShell.run(runner, script, timeout = Duration.ofSeconds(3))
        if (res.exitCode != 0) return null

        var gw: String? = null
        var netif: String? = null
        res.stdout.lines().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("gw=") -> gw = t.substringAfter("gw=").trim().ifBlank { null }
                t.startsWith("if=") -> netif = t.substringAfter("if=").trim().ifBlank { null }
            }
        }
        return if (gw != null || netif != null) GatewayInfo(ipv4Gateway = gw, interfaceName = netif) else null
    }
}
