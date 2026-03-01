package one.wabbit.networkcontext.providers.mdns

import one.wabbit.networkcontext.MdnsProvider
import one.wabbit.networkcontext.MdnsRecord
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

/**
 * Linux-oriented mDNS provider using `avahi-browse` in parsable mode.
 *
 * This is best-effort.
 * - If `avahi-browse` isn't installed, returns empty.
 * - If parsing fails on a particular distro/version, we just skip entries.
 */
class AvahiBrowseMdnsProvider(
    private val runner: CommandRunner,
    private val browseWindow: Duration = Duration.ofSeconds(3),
    private val serviceTypes: List<String> = listOf(
        "_workstation._tcp",
        "_device-info._tcp"
    ),
    private val maxRecords: Int = 50
) : MdnsProvider {

    override fun browse(): List<MdnsRecord> {
        // Quick probe.
        val probe = runner.run("avahi-browse", "--help", timeout = Duration.ofMillis(500))
        if (probe.exitCode == null) return emptyList()

        val out = ArrayList<MdnsRecord>()
        for (type in serviceTypes) {
            out.addAll(browseType(type))
            if (out.size >= maxRecords) break
        }
        return out.take(maxRecords)
    }

    private fun browseType(type: String): List<MdnsRecord> {
        // -r resolve
        // -t terminate after initial browse
        // -p parsable output (semicolon-separated)
        val res = runner.run("avahi-browse", "-rtp", type, timeout = browseWindow)
        if (res.exitCode == null) return emptyList()

        // Parsable format (common):
        // =;wlp3s0;IPv4;Instance Name;_workstation._tcp;local;hostname.local;192.168.1.42;9;"txt=..." "model=..."
        val records = ArrayList<MdnsRecord>()
        res.stdout.lines().forEach { line ->
            val t = line.trim()
            if (t.isEmpty()) return@forEach
            if (!t.startsWith("=")) return@forEach
            val parts = t.split(';')
            if (parts.size < 9) return@forEach

            val proto = parts.getOrNull(2)?.trim() ?: return@forEach
            val instance = parts.getOrNull(3)?.trim().orEmpty()
            val stype = parts.getOrNull(4)?.trim().orEmpty()
            val host = parts.getOrNull(6)?.trim()?.trimEnd('.')
            val addr = parts.getOrNull(7)?.trim().orEmpty()
            val txtField = parts.drop(9).joinToString(";").trim()

            if (instance.isBlank() || stype.isBlank() || addr.isBlank()) return@forEach
            if (proto != "IPv4") return@forEach

            val txt = parseQuotedTxtTokens(txtField)

            records.add(
                MdnsRecord(
                    serviceType = stype,
                    instanceName = instance,
                    hostname = host,
                    ipv4 = listOf(addr),
                    txt = txt
                )
            )
        }

        // Collapse duplicates by (serviceType, instanceName, ipv4)
        return records.distinctBy { Triple(it.serviceType, it.instanceName, it.ipv4.joinToString(",")) }
    }

    private fun parseQuotedTxtTokens(raw: String): Map<String, String> {
        // avahi-browse tends to print TXT parts as "k=v" "k2=v2"
        val txt = LinkedHashMap<String, String>()
        val tokenRegex = Regex("\"([^\"]+)\"")
        tokenRegex.findAll(raw).forEach { m ->
            val token = m.groupValues[1]
            val eq = token.indexOf('=')
            if (eq <= 0 || eq >= token.length - 1) return@forEach
            val k = token.substring(0, eq).trim()
            val v = token.substring(eq + 1).trim()
            if (k.isNotEmpty()) txt.putIfAbsent(k, v)
        }
        return txt
    }
}
