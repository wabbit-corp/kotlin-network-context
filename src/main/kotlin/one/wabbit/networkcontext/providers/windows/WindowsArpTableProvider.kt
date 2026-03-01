package one.wabbit.networkcontext.providers.windows

import one.wabbit.networkcontext.ArpEntry
import one.wabbit.networkcontext.ArpTableProvider
import one.wabbit.networkcontext.MacAddress
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class WindowsArpTableProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4))
) : ArpTableProvider {

    override fun getArpEntries(): List<ArpEntry> {
        // Prefer PowerShell; output is far more parseable than `arp -a`.
        val script = $$"""
            Get-NetNeighbor -AddressFamily IPv4 |
              Where-Object { $_.LinkLayerAddress -ne $null -and $_.LinkLayerAddress -ne '00-00-00-00-00-00' } |
              ForEach-Object { $_.IPAddress + ',' + $_.LinkLayerAddress + ',' + $_.InterfaceAlias }
        """.trimIndent()

        val ps = WindowsPowerShell.run(runner, script, timeout = Duration.ofSeconds(3))
        if (ps.exitCode == 0 && ps.stdout.isNotBlank()) {
            val out = ArrayList<ArpEntry>()
            ps.stdout.lines().forEach { line ->
                val t = line.trim()
                if (t.isEmpty()) return@forEach
                val parts = t.split(',', limit = 3)
                if (parts.size < 2) return@forEach
                val ip = parts[0].trim()
                val mac = MacAddress.parseOrNull(parts[1].trim()) ?: return@forEach
                val netif = parts.getOrNull(2)?.trim().takeUnless { it.isNullOrEmpty() }
                if (!ip.contains('.')) return@forEach
                out.add(ArpEntry(ipv4 = ip, mac = mac, netif = netif))
            }
            return out
        }

        // Fallback: `arp -a`
        val res = runner.run("arp", "-a", timeout = Duration.ofSeconds(3))
        if (res.exitCode != 0) return emptyList()

        // Example:
        //   192.168.1.1          aa-bb-cc-dd-ee-ff     dynamic
        val lineRegex = Regex("""^(\d{1,3}(?:\.\d{1,3}){3})\s+([0-9A-Fa-f:-]{17})\s+""")
        val out = ArrayList<ArpEntry>()
        res.stdout.lines().forEach { line ->
            val m = lineRegex.find(line.trim()) ?: return@forEach
            val ip = m.groupValues[1]
            val mac = MacAddress.parseOrNull(m.groupValues[2]) ?: return@forEach
            out.add(ArpEntry(ipv4 = ip, mac = mac, netif = null))
        }
        return out
    }
}
