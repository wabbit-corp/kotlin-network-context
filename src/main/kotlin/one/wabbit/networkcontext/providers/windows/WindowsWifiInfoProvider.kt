package one.wabbit.networkcontext.providers.windows

import one.wabbit.networkcontext.WifiInfo
import one.wabbit.networkcontext.WifiInfoProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class WindowsWifiInfoProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(5))
) : WifiInfoProvider {

    override fun getWifiInfo(): WifiInfo? {
        val res = runner.run("netsh", "wlan", "show", "interfaces", timeout = Duration.ofSeconds(3))
        if (res.exitCode != 0) return null

        val blocks = parseKeyValueBlocks(res.stdout)
        val connected = blocks.firstOrNull { (it["State"] ?: it["state"])?.equals("connected", ignoreCase = true) == true }
            ?: blocks.firstOrNull()
            ?: return null

        val iface = connected["Name"] ?: connected["name"]
        val ssid = connected["SSID"] ?: connected["Ssid"]
        val bssid = connected["BSSID"] ?: connected["Bssid"]
        val channel = connected["Channel"]

        val radio = connected["Radio type"] ?: connected["Radio Type"] ?: connected["radio type"]
        val txRate = (connected["Transmit rate (Mbps)"] ?: connected["Transmit rate"])
            ?.let { extractFirstNumber(it) }
            ?.toIntOrNull()

        // Windows exposes signal quality as a percentage. A common rough mapping back to RSSI is:
        // rssi(dBm) ~= quality/2 - 100
        val signalPct = (connected["Signal"] ?: connected["signal"])?.let { extractFirstNumber(it) }?.toIntOrNull()
        val rssiDbm = signalPct?.let { (it / 2) - 100 }

        return WifiInfo(
            interfaceName = iface,
            ssid = ssid,
            bssid = bssid,
            rssiDbm = rssiDbm,
            noiseDbm = null,
            channel = channel,
            txRateMbps = txRate,
            phyMode = radio
        )
    }

    private fun parseKeyValueBlocks(text: String): List<Map<String, String>> {
        val blocks = ArrayList<MutableMap<String, String>>()
        var current: MutableMap<String, String>? = null

        val kv = Regex("""^\s*([^:]+?)\s*:\s*(.*)$""")

        text.lines().forEach { line ->
            val t = line.trimEnd()
            if (t.isBlank()) {
                if (current != null && current!!.isNotEmpty()) {
                    blocks.add(current!!)
                }
                current = null
                return@forEach
            }

            val m = kv.find(line) ?: return@forEach
            val key = m.groupValues[1].trim()
            val value = m.groupValues[2].trim()

            if (key.equals("Name", ignoreCase = true)) {
                if (current != null && current!!.isNotEmpty()) blocks.add(current!!)
                current = LinkedHashMap()
            }

            if (current == null) current = LinkedHashMap()
            if (key.isNotEmpty() && value.isNotEmpty()) current!![key] = value
        }

        if (current != null && current!!.isNotEmpty()) blocks.add(current!!)
        return blocks
    }

    private fun extractFirstNumber(text: String): String {
        return Regex("""([0-9]+(?:\.[0-9]+)?)""").find(text)?.groupValues?.get(1) ?: text
    }
}
