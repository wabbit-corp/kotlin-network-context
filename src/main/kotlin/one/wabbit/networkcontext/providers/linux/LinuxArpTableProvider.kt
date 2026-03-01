package one.wabbit.networkcontext.providers.linux

import one.wabbit.networkcontext.ArpEntry
import one.wabbit.networkcontext.ArpTableProvider
import one.wabbit.networkcontext.MacAddress
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class LinuxArpTableProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(3))
) : ArpTableProvider {

    // ip neigh output (IPv4):
    // 192.168.1.1 dev wlp3s0 lladdr aa:bb:cc:dd:ee:ff REACHABLE
    private val ipNeighRegex = Regex(
        """^(\d{1,3}(?:\.\d{1,3}){3})\s+dev\s+(\S+)\s+lladdr\s+([0-9A-Fa-f:.-]{17})\b"""
    )

    // arp -an fallback:
    // ? (192.168.1.1) at aa:bb:cc:dd:ee:ff [ether] on wlp3s0
    private val arpRegex = Regex("""\((\d+\.\d+\.\d+\.\d+)\)\s+at\s+([^\s]+)\s+.*\s+on\s+(\S+)""")

    override fun getArpEntries(): List<ArpEntry> {
        val out = ArrayList<ArpEntry>()

        val ipRes = runner.run("ip", "-4", "neigh", timeout = Duration.ofSeconds(2))
        if (ipRes.exitCode == 0) {
            ipRes.stdout.lines().forEach { line ->
                val t = line.trim()
                val m = ipNeighRegex.find(t) ?: return@forEach
                val ip = m.groupValues[1]
                val netif = m.groupValues[2]
                val mac = MacAddress.parseOrNull(m.groupValues[3]) ?: return@forEach
                out.add(ArpEntry(ipv4 = ip, mac = mac, netif = netif))
            }
            return out
        }

        val arpRes = runner.run("arp", "-an", timeout = Duration.ofSeconds(2))
        if (arpRes.exitCode != 0) return emptyList()
        arpRes.stdout.lines().forEach { line ->
            val m = arpRegex.find(line) ?: return@forEach
            val ip = m.groupValues[1]
            val mac = MacAddress.parseOrNull(m.groupValues[2]) ?: return@forEach
            val netif = m.groupValues[3]
            out.add(ArpEntry(ipv4 = ip, mac = mac, netif = netif))
        }

        return out
    }
}
