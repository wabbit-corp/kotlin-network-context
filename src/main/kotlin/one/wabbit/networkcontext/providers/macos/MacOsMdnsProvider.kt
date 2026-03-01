package one.wabbit.networkcontext.providers.macos

import one.wabbit.networkcontext.MdnsProvider
import one.wabbit.networkcontext.MdnsRecord
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration
import kotlin.collections.get

class MacOsMdnsProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4)),
    private val browseWindow: Duration = Duration.ofSeconds(2),
    private val resolveTimeout: Duration = Duration.ofSeconds(2),
    private val serviceTypes: List<String> = listOf(
        "_workstation._tcp",
        "_device-info._tcp"
    ),
    private val maxInstancesPerType: Int = 25
) : MdnsProvider {

    override fun browse(): List<MdnsRecord> {
        val out = ArrayList<MdnsRecord>()
        for (type in serviceTypes) {
            val instances = browseType(type).take(maxInstancesPerType)
            for (instance in instances) {
                val rec = resolve(type, instance) ?: continue
                out.add(rec)
            }
        }
        return out
    }

    private fun browseType(type: String): List<String> {
        val res = runner.run("dns-sd", "-B", type, "local.", timeout = browseWindow)
        val found = LinkedHashSet<String>()

        // Heuristic: lines that contain "Add", the type, and "local"
        // Example format is usually:
        //   DATE TIME Add 2 3 InstanceName _workstation._tcp local.
        val regex = Regex("""\bAdd\b\s+\d+\s+\d+\s+(.+?)\s+${Regex.escape(type)}\s+local\.?""")

        res.stdout.lines().forEach { line ->
            if (!line.contains("Add") || !line.contains(type)) return@forEach
            val m = regex.find(line)
            if (m != null) {
                found.add(m.groupValues[1].trim())
            } else {
                // Fallback: last token before type
                val parts = line.trim().split(Regex("\\s+"))
                val idx = parts.indexOfFirst { it.contains(type) }
                if (idx > 0) {
                    val instance = parts[idx - 1]
                    if (instance.isNotBlank()) found.add(instance.trim())
                }
            }
        }
        return found.toList()
    }

    private fun resolve(type: String, instance: String): MdnsRecord? {
        // dns-sd can be picky about fancy quotes. We pass the instance verbatim.
        val res = runner.run("dns-sd", "-L", instance, type, "local.", timeout = resolveTimeout)
        if (res.stdout.isBlank()) return null

        val ipv4Regex = Regex("""\b(\d{1,3}(?:\.\d{1,3}){3})\b""")
        val txtTokenRegex = Regex("\"([^\"]+)\"")
        val hostRegex = Regex("""can be reached at\s+([^\s:]+)\.?:(\d+)""")

        var hostname: String? = null
        val ips = LinkedHashSet<String>()
        val txt = LinkedHashMap<String, String>()

        res.stdout.lines().forEach { line ->
            val mHost = hostRegex.find(line)
            if (mHost != null && hostname == null) {
                hostname = mHost.groupValues[1].trim().trimEnd('.')
            }
            ipv4Regex.findAll(line).forEach { ips.add(it.groupValues[1]) }

            // TXT is usually printed on a "text =" line, but we just parse quoted tokens anywhere.
            txtTokenRegex.findAll(line).forEach { tokenMatch ->
                val token = tokenMatch.groupValues[1]
                val eq = token.indexOf('=')
                if (eq > 0 && eq < token.length - 1) {
                    val k = token.substring(0, eq).trim()
                    val v = token.substring(eq + 1).trim()
                    if (k.isNotEmpty()) txt.putIfAbsent(k, v)
                }
            }
        }

        return MdnsRecord(
            serviceType = type,
            instanceName = instance,
            hostname = hostname,
            ipv4 = ips.toList(),
            txt = txt
        )
    }
}
