package one.wabbit.networkcontext.providers.windows

import one.wabbit.networkcontext.DnsInfo
import one.wabbit.networkcontext.DnsProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class WindowsDnsProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4))
) : DnsProvider {

    override fun getDnsInfo(): DnsInfo? {
        // Grab the first adapter with server addresses.
        val script = $$"""
            $a = Get-DnsClientServerAddress -AddressFamily IPv4 |
                 Where-Object { $_.ServerAddresses -ne $null -and $_.ServerAddresses.Count -gt 0 } |
                 Select-Object -First 1
            if ($a -ne $null) { $a.ServerAddresses -join ',' }
        """.trimIndent()

        val res = WindowsPowerShell.run(runner, script, timeout = Duration.ofSeconds(3))
        if (res.exitCode != 0) return null
        val line = res.stdout.trim()
        if (line.isEmpty()) return null
        val servers = line.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return if (servers.isEmpty()) null else DnsInfo(servers = servers)
    }
}
