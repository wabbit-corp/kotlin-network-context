package one.wabbit.networkcontext.providers.linux

import one.wabbit.networkcontext.MacAddress
import one.wabbit.networkcontext.NdpEntry
import one.wabbit.networkcontext.NdpTableProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class LinuxNdpTableProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(3))
) : NdpTableProvider {

    // ip -6 neigh output:
    // fe80::1234:... dev wlp3s0 lladdr aa:bb:cc:dd:ee:ff REACHABLE
    private val ipNeighRegex = Regex(
        """^([^\s]+)\s+dev\s+(\S+)\s+lladdr\s+([0-9A-Fa-f:.-]{17})\b"""
    )

    override fun getNdpEntries(): List<NdpEntry> {
        val res = runner.run("ip", "-6", "neigh", timeout = Duration.ofSeconds(2))
        if (res.exitCode != 0) return emptyList()

        val out = ArrayList<NdpEntry>()
        res.stdout.lines().forEach { line ->
            val t = line.trim()
            if (t.isEmpty()) return@forEach
            val m = ipNeighRegex.find(t) ?: return@forEach
            val ipv6 = m.groupValues[1]
            val netif = m.groupValues[2]
            val mac = MacAddress.parseOrNull(m.groupValues[3]) ?: return@forEach
            out.add(NdpEntry(ipv6 = ipv6, mac = mac, netif = netif))
        }
        return out
    }
}
