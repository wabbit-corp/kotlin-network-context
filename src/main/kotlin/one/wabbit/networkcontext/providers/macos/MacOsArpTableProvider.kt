package one.wabbit.networkcontext.providers.macos

import one.wabbit.networkcontext.ArpEntry
import one.wabbit.networkcontext.ArpTableProvider
import one.wabbit.networkcontext.MacAddress
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class MacOsArpTableProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(3))
) : ArpTableProvider {

    // Example:
    // ? (192.168.1.1) at aa:bb:cc:dd:ee:ff on en0 ifscope [ethernet]
    private val lineRegex = Regex("""\((\d+\.\d+\.\d+\.\d+)\)\s+at\s+([^\s]+)\s+on\s+(\S+)""")

    override fun getArpEntries(): List<ArpEntry> {
        val res = runner.run("arp", "-a", "-n", timeout = Duration.ofSeconds(2))
        if (res.exitCode != 0) return emptyList()

        val out = ArrayList<ArpEntry>()
        res.stdout.lines().forEach { line ->
            val m = lineRegex.find(line) ?: return@forEach
            val ip = m.groupValues[1]
            val macRaw = m.groupValues[2]
            val netif = m.groupValues[3]
            val mac = MacAddress.parseOrNull(macRaw) ?: return@forEach
            out.add(ArpEntry(ipv4 = ip, mac = mac, netif = netif))
        }
        return out
    }
}
