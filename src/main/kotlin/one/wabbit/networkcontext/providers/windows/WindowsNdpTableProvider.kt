package one.wabbit.networkcontext.providers.windows

import one.wabbit.networkcontext.MacAddress
import one.wabbit.networkcontext.NdpEntry
import one.wabbit.networkcontext.NdpTableProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class WindowsNdpTableProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4))
) : NdpTableProvider {

    override fun getNdpEntries(): List<NdpEntry> {
        val script = $$"""
            Get-NetNeighbor -AddressFamily IPv6 |
              Where-Object { $_.LinkLayerAddress -ne $null -and $_.LinkLayerAddress -ne '00-00-00-00-00-00' } |
              ForEach-Object { $_.IPAddress + ',' + $_.LinkLayerAddress + ',' + $_.InterfaceAlias }
        """.trimIndent()

        val ps = WindowsPowerShell.run(runner, script, timeout = Duration.ofSeconds(3))
        if (ps.exitCode != 0 || ps.stdout.isBlank()) return emptyList()

        val out = ArrayList<NdpEntry>()
        ps.stdout.lines().forEach { line ->
            val t = line.trim()
            if (t.isEmpty()) return@forEach
            val parts = t.split(',', limit = 3)
            if (parts.size < 2) return@forEach
            val ip = parts[0].trim()
            val mac = MacAddress.parseOrNull(parts[1].trim()) ?: return@forEach
            val netif = parts.getOrNull(2)?.trim().takeUnless { it.isNullOrEmpty() }
            // Exclude weird rows that aren't real addresses.
            if (!ip.contains(':')) return@forEach
            out.add(NdpEntry(ipv6 = ip, mac = mac, netif = netif))
        }
        return out
    }
}
