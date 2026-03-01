package one.wabbit.networkcontext.providers.macos

import one.wabbit.networkcontext.MacAddress
import one.wabbit.networkcontext.NdpEntry
import one.wabbit.networkcontext.NdpTableProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class MacOsNdpTableProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(3))
) : NdpTableProvider {

    override fun getNdpEntries(): List<NdpEntry> {
        val res = runner.run("ndp", "-a", timeout = Duration.ofSeconds(2))
        if (res.exitCode != 0) return emptyList()

        val out = ArrayList<NdpEntry>()
        // Output is columnar; we keep it simple.
        res.stdout.lines().forEach { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("Neighbor")) return@forEach
            val parts = t.split(Regex("\\s+"))
            if (parts.size < 3) return@forEach
            val ipv6 = parts[0]
            val macRaw = parts[1]
            val netif = parts[2]
            val mac = MacAddress.parseOrNull(macRaw) ?: return@forEach
            out.add(NdpEntry(ipv6 = ipv6, mac = mac, netif = netif))
        }
        return out
    }
}
