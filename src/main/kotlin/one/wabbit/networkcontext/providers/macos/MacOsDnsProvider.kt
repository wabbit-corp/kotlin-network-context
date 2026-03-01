package one.wabbit.networkcontext.providers.macos

import one.wabbit.networkcontext.DnsInfo
import one.wabbit.networkcontext.DnsProvider
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

class MacOsDnsProvider(
    private val runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4))
) : DnsProvider {

    private val nsRegex = Regex("""nameserver\[[0-9]+\]\s*:\s*([^\s#]+)""")

    override fun getDnsInfo(): DnsInfo? {
        val res = runner.run("scutil", "--dns", timeout = Duration.ofSeconds(3))
        if (res.exitCode != 0) return null
        val servers = LinkedHashSet<String>()
        res.stdout.lines().forEach { line ->
            val m = nsRegex.find(line) ?: return@forEach
            servers.add(m.groupValues[1].trim())
        }
        return DnsInfo(servers = servers.toList())
    }
}
