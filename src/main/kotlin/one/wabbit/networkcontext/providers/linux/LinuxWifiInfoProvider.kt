package one.wabbit.networkcontext.providers.linux

import one.wabbit.networkcontext.WifiInfo
import one.wabbit.networkcontext.WifiInfoProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

/**
 * Best-effort Wi-Fi info on Linux.
 *
 * Preference order:
 * 1) NetworkManager (`nmcli`) if available
 * 2) `iw` (wireless tools)
 */
class LinuxWifiInfoProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4))
) : WifiInfoProvider {

    override fun getWifiInfo(): WifiInfo? {
        // Try NetworkManager first.
        val nm = getViaNmcli()
        if (nm != null) return nm

        // Fallback: iw
        return getViaIw()
    }

    private fun getViaNmcli(): WifiInfo? {
        val iface = findWifiInterfaceViaNmcli() ?: return null

        // -t gives ':' separated fields, no pretty formatting.
        // Example:
        // yes:MyWifi:AA:BB:CC:DD:EE:FF:149:405 Mbit/s:70:WPA2
        // IMPORTANT: BSSID contains ':' so we must not use ':' as the terse separator.
        val res = runner.run(
            "nmcli", "-t", "--separator", "|",
            "-f", "ACTIVE,SSID,BSSID,CHAN,RATE,SIGNAL",
            "dev", "wifi",
            timeout = Duration.ofSeconds(3)
        )
        if (res.exitCode != 0) return null

        val line = res.stdout.lines().firstOrNull { it.startsWith("yes|") } ?: return null
        val parts = line.split('|')
        if (parts.size < 6) return null

        val ssid = parts.getOrNull(1)?.ifBlank { null }
        val bssid = parts.getOrNull(2)?.ifBlank { null }
        val chan = parts.getOrNull(3)?.ifBlank { null }
        val rate = parts.getOrNull(4)
        val signalPct = parts.getOrNull(5)?.toIntOrNull()

        val txRate = parseRateMbps(rate)

        // NetworkManager gives signal quality 0..100; approximate RSSI similarly to common mapping.
        val rssiDbm = signalPct?.let { (it / 2) - 100 }

        return WifiInfo(
            interfaceName = iface,
            ssid = ssid,
            bssid = bssid,
            rssiDbm = rssiDbm,
            noiseDbm = null,
            channel = chan,
            txRateMbps = txRate,
            phyMode = null
        )
    }

    private fun findWifiInterfaceViaNmcli(): String? {
        val res = runner.run("nmcli", "-t", "-f", "DEVICE,TYPE,STATE", "dev", timeout = Duration.ofSeconds(2))
        if (res.exitCode != 0) return null
        // Example: wlp3s0:wifi:connected
        val candidate = res.stdout.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split(':')
                if (parts.size < 3) null else Triple(parts[0], parts[1], parts[2])
            }
            .firstOrNull { (_, type, state) -> type == "wifi" && state == "connected" }
            ?: return null
        return candidate.first
    }

    private fun getViaIw(): WifiInfo? {
        val iface = findWifiInterfaceViaIw() ?: return null
        val res = runner.run("iw", "dev", iface, "link", timeout = Duration.ofSeconds(2))
        if (res.exitCode != 0) return null

        var ssid: String? = null
        var bssid: String? = null
        var rssi: Int? = null
        var freqMhz: Int? = null
        var txRateMbps: Int? = null
        var phyMode: String? = null

        res.stdout.lines().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("Connected to ") -> {
                    // Connected to aa:bb:... (on wlan0)
                    bssid = t.removePrefix("Connected to ").substringBefore(" ").trim().ifBlank { null }
                }
                t.startsWith("SSID:") -> ssid = t.substringAfter("SSID:").trim().ifBlank { null }
                t.startsWith("signal:") -> {
                    // signal: -56 dBm
                    rssi = t.substringAfter("signal:").trim().substringBefore(" ").toIntOrNull()
                }
                t.startsWith("freq:") -> freqMhz = t.substringAfter("freq:").trim().toIntOrNull()
                t.startsWith("tx bitrate:") -> {
                    // tx bitrate: 144.4 MBit/s VHT-MCS 15 80MHz short GI
                    val rest = t.substringAfter("tx bitrate:").trim()
                    txRateMbps = rest.substringBefore(" ").toDoubleOrNull()?.toInt()
                    val upper = rest.uppercase()
                    phyMode = when {
                        upper.contains("HE-") || upper.contains("HE ") -> "802.11ax"
                        upper.contains("VHT") -> "802.11ac"
                        upper.contains("HT") -> "802.11n"
                        else -> null
                    }
                }
            }
        }

        val channel = freqMhz?.let { freqToChannel(it) }?.toString()

        return WifiInfo(
            interfaceName = iface,
            ssid = ssid,
            bssid = bssid,
            rssiDbm = rssi,
            noiseDbm = null,
            channel = channel,
            txRateMbps = txRateMbps,
            phyMode = phyMode
        )
    }

    private fun findWifiInterfaceViaIw(): String? {
        val res = runner.run("iw", "dev", timeout = Duration.ofSeconds(2))
        if (res.exitCode != 0) return null
        // Look for the first "Interface <name>" line.
        res.stdout.lines().forEach { line ->
            val t = line.trim()
            if (t.startsWith("Interface ")) {
                val name = t.substringAfter("Interface ").trim()
                if (name.isNotEmpty()) return name
            }
        }
        return null
    }

    private fun parseRateMbps(rate: String?): Int? {
        if (rate == null) return null
        // Examples: "405 Mbit/s" or "144.4 MBit/s"
        val num = Regex("""([0-9]+(?:\.[0-9]+)?)""").find(rate)?.groupValues?.getOrNull(1)
        return num?.toDoubleOrNull()?.toInt()
    }

    private fun freqToChannel(freqMhz: Int): Int? {
        // Common mappings.
        return when {
            freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
            freqMhz == 2484 -> 14
            freqMhz in 5000..5900 -> (freqMhz - 5000) / 5
            freqMhz in 5925..7125 -> ((freqMhz - 5950) / 5) + 1 // 6GHz rough mapping
            else -> null
        }
    }
}
