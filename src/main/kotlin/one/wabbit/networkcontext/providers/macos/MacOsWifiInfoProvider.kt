package one.wabbit.networkcontext.providers.macos

import one.wabbit.networkcontext.WifiInfo
import one.wabbit.networkcontext.WifiInfoProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class MacOsWifiInfoProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4))
) : WifiInfoProvider {

    private val airportPath = "/System/Library/PrivateFrameworks/Apple80211.framework/Versions/Current/Resources/airport"

    override fun getWifiInfo(): WifiInfo? {
        val iface = findWifiInterfaceName() ?: return null

        val ssidFromNetworksetup = runNetworksetupAirportNetwork(iface)

        val airport = runner.run(airportPath, "-I", timeout = Duration.ofSeconds(2))
        val fields = parseKeyValueLines(airport.stdout)

        val ssid = fields["SSID"] ?: ssidFromNetworksetup
        val bssid = fields["BSSID"]
        val rssi = fields["agrCtlRSSI"]?.toIntOrNull()
        val noise = fields["agrCtlNoise"]?.toIntOrNull()
        val channel = fields["channel"]
        val txRate = fields["lastTxRate"]?.toIntOrNull()
        val phy = fields["PHY Mode"] ?: fields["phy mode"]

        return WifiInfo(
            interfaceName = iface,
            ssid = ssid,
            bssid = bssid,
            rssiDbm = rssi,
            noiseDbm = noise,
            channel = channel,
            txRateMbps = txRate,
            phyMode = phy
        )
    }

    private fun findWifiInterfaceName(): String? {
        val res = runner.run("networksetup", "-listallhardwareports", timeout = Duration.ofSeconds(3))
        if (res.exitCode != 0) return null

        // Blocks are separated by blank lines.
        val blocks = res.stdout.split(Regex("\\n\\s*\\n"))
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }
            val hw = lines.firstOrNull { it.startsWith("Hardware Port:") } ?: continue
            if (!hw.contains("Wi-Fi") && !hw.contains("AirPort")) continue
            val dev = lines.firstOrNull { it.startsWith("Device:") } ?: continue
            return dev.substringAfter("Device:").trim().ifEmpty { null }
        }
        return null
    }

    private fun runNetworksetupAirportNetwork(iface: String): String? {
        val res = runner.run("networksetup", "-getairportnetwork", iface, timeout = Duration.ofSeconds(2))
        if (res.exitCode != 0) return null
        val out = res.stdout.trim()
        if (!out.contains(":")) return null
        val maybe = out.substringAfter(":").trim()
        return maybe.ifEmpty { null }
    }

    private fun parseKeyValueLines(text: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        text.lines().forEach { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) return@forEach
            val key = line.substring(0, idx).trim()
            val value = line.substring(idx + 1).trim()
            if (key.isNotEmpty() && value.isNotEmpty()) map[key] = value
        }
        return map
    }
}
