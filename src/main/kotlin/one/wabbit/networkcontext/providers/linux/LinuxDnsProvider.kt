package one.wabbit.networkcontext.providers.linux

import one.wabbit.networkcontext.DnsProvider
import one.wabbit.networkcontext.DnsInfo
import one.wabbit.networkcontext.util.CommandRunner
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

class LinuxDnsProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(3))
) : DnsProvider {

    override fun getDnsInfo(): DnsInfo? {
        val servers = LinkedHashSet<String>()

        // Try systemd-resolved (`resolvectl`).
        val r = runner.run("resolvectl", "status", timeout = Duration.ofSeconds(2))
        if (r.exitCode == 0) {
            // Typical excerpt:
            //   DNS Servers: 192.168.1.1
            //                1.1.1.1
            var inDnsBlock = false
            r.stdout.lines().forEach { line ->
                val t = line.trimEnd()
                if (t.trimStart().startsWith("DNS Servers:")) {
                    inDnsBlock = true
                    val first = t.substringAfter("DNS Servers:").trim()
                    if (first.isNotEmpty()) servers.add(first)
                } else if (inDnsBlock) {
                    val trimmed = t.trim()
                    if (trimmed.isEmpty()) {
                        inDnsBlock = false
                    } else if (trimmed.matches(Regex("""\d{1,3}(?:\.\d{1,3}){3}"""))) {
                        servers.add(trimmed)
                    } else if (!t.startsWith(" ") && !t.startsWith("\t")) {
                        // New section.
                        inDnsBlock = false
                    }
                }
            }
        }

        // Fallback: /etc/resolv.conf
        if (servers.isEmpty()) {
            val resolv = Path.of("/etc/resolv.conf")
            if (Files.isReadable(resolv)) {
                Files.newBufferedReader(resolv).useLines { lines ->
                    lines.forEach { line ->
                        val t = line.trim()
                        if (t.startsWith("#") || t.isEmpty()) return@forEach
                        if (t.startsWith("nameserver")) {
                            val ip = t.substringAfter("nameserver").trim().split(Regex("\\s+")).firstOrNull()
                            if (ip != null && ip.isNotBlank()) servers.add(ip)
                        }
                    }
                }
            }
        }

        return if (servers.isEmpty()) null else DnsInfo(servers = servers.toList())
    }
}
