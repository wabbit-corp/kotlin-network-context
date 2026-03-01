package one.wabbit.networkcontext

import one.wabbit.networkcontext.providers.mdns.AvahiBrowseMdnsProvider
import one.wabbit.networkcontext.providers.mdns.CompositeMdnsProvider
import one.wabbit.networkcontext.providers.mdns.DnsSdMdnsProvider
import one.wabbit.networkcontext.providers.linux.LinuxArpTableProvider
import one.wabbit.networkcontext.providers.linux.LinuxDnsProvider
import one.wabbit.networkcontext.providers.linux.LinuxGatewayProvider
import one.wabbit.networkcontext.providers.linux.LinuxNdpTableProvider
import one.wabbit.networkcontext.providers.linux.LinuxWifiInfoProvider
import one.wabbit.networkcontext.providers.macos.MacOsArpTableProvider
import one.wabbit.networkcontext.providers.macos.MacOsDnsProvider
import one.wabbit.networkcontext.providers.macos.MacOsGatewayProvider
import one.wabbit.networkcontext.providers.macos.MacOsNdpTableProvider
import one.wabbit.networkcontext.providers.macos.MacOsWifiInfoProvider
import one.wabbit.networkcontext.providers.windows.WindowsArpTableProvider
import one.wabbit.networkcontext.providers.windows.WindowsDnsProvider
import one.wabbit.networkcontext.providers.windows.WindowsGatewayProvider
import one.wabbit.networkcontext.providers.windows.WindowsNdpTableProvider
import one.wabbit.networkcontext.providers.windows.WindowsWifiInfoProvider
import one.wabbit.networkcontext.util.OsFamily
import one.wabbit.networkcontext.util.Platform
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration
import java.time.Instant
import kotlin.collections.iterator

class NetworkContextCollector private constructor(
    private val wifiProvider: WifiInfoProvider?,
    private val gatewayProvider: GatewayProvider?,
    private val dnsProvider: DnsProvider?,
    private val arpProvider: ArpTableProvider?,
    private val ndpProvider: NdpTableProvider?,
    private val mdnsProvider: MdnsProvider?,
    private val vendorLookup: MacVendorLookup
) {

    fun collect(): NetworkSnapshot {
        val capturedAt = Instant.now()

        val wifi = wifiProvider?.getWifiInfo()
        val gateway = gatewayProvider?.getGateway()
        val dns = dnsProvider?.getDnsInfo()

        val arp = arpProvider?.getArpEntries().orEmpty()
        val ndp = ndpProvider?.getNdpEntries().orEmpty()
        val mdns = mdnsProvider?.browse().orEmpty()

        val gatewayIp = gateway?.ipv4Gateway

        // Merge into device map keyed primarily by IPv4, then by MAC.
        val byIpv4 = LinkedHashMap<String, MutableDeviceBuilder>()

        fun builderForIpv4(ip: String): MutableDeviceBuilder =
            byIpv4.getOrPut(ip) { MutableDeviceBuilder(ipv4 = ip) }

        // ARP gives us IPv4->MAC.
        for (e in arp) {
            val b = builderForIpv4(e.ipv4)
            b.mac = b.mac ?: e.mac
            b.netifs.add(e.netif ?: "")
        }

        // NDP gives IPv6->MAC; we try to attach to an existing builder with same MAC, else we create MAC-only device.
        val macOnly = LinkedHashMap<String, MutableDeviceBuilder>() // key: mac normalized
        fun builderForMac(mac: MacAddress): MutableDeviceBuilder =
            macOnly.getOrPut(mac.normalized) { MutableDeviceBuilder(ipv4 = null).also { it.mac = mac } }

        for (e in ndp) {
            val b = arp.firstOrNull { it.mac == e.mac }?.let { builderForIpv4(it.ipv4) } ?: builderForMac(e.mac)
            b.ipv6.add(e.ipv6)
            b.netifs.add(e.netif ?: "")
        }

        // mDNS records: attach by IPv4 when possible.
        for (rec in mdns) {
            val targets = rec.ipv4
            if (targets.isEmpty()) continue
            for (ip in targets) {
                val b = builderForIpv4(ip)
                b.hostnames.addAll(listOfNotNull(rec.hostname, rec.instanceName))
                b.mdns.add(rec)
            }
        }

        // Create final records.
        val allBuilders = ArrayList<MutableDeviceBuilder>()
        allBuilders.addAll(byIpv4.values)

        // Add MAC-only builders that didn't get pulled in by IPv4 map.
        for ((mac, b) in macOnly) {
            val exists = allBuilders.any { it.mac?.normalized == mac && it.ipv4 != null }
            if (!exists) allBuilders.add(b)
        }

        val devices = allBuilders.map { b ->
            val mac = b.mac
            val vendor = if (mac != null && !mac.isLocallyAdministered) vendorLookup.vendorFor(mac) else null
            val isGateway = b.ipv4 != null && b.ipv4 == gatewayIp

            val hostnames = b.hostnames.filter { it.isNotBlank() }.toSet()
            val possibleOwner = OwnerHeuristics.extractOwner(hostnames + b.mdns.map { it.instanceName })

            val type = DeviceClassifier.classify(
                isGateway = isGateway,
                vendor = vendor,
                hostnames = hostnames,
                mdns = b.mdns
            )

            DeviceRecord(
                ipv4 = b.ipv4,
                ipv6 = b.ipv6.toSet(),
                mac = mac,
                vendor = vendor,
                hostnames = hostnames,
                mdns = b.mdns.toList(),
                isGateway = isGateway,
                deviceType = type,
                possibleOwner = possibleOwner
            )
        }.sortedWith(compareBy<DeviceRecord> { it.isGateway.not() }.thenBy { it.ipv4 ?: "zzzz" })

        return NetworkSnapshot(
            capturedAt = capturedAt,
            wifi = wifi,
            gateway = gateway,
            dns = dns,
            devices = devices
        )
    }

    private data class MutableDeviceBuilder(
        val ipv4: String?
    ) {
        var mac: MacAddress? = null
        val ipv6: MutableSet<String> = LinkedHashSet()
        val hostnames: MutableSet<String> = LinkedHashSet()
        val mdns: MutableList<MdnsRecord> = ArrayList()
        val netifs: MutableSet<String> = LinkedHashSet()
    }

    companion object {
        fun forCurrentPlatform(
            runner: CommandRunner = CommandRunner(defaultTimeout = Duration.ofSeconds(4)),
            includeMdns: Boolean = true,
            vendorLookup: MacVendorLookup = MacVendorLookup.tinyBuiltin()
        ): NetworkContextCollector {
            return when (Platform.osFamily) {
                OsFamily.MAC -> NetworkContextCollector(
                    wifiProvider = MacOsWifiInfoProvider(runner),
                    gatewayProvider = MacOsGatewayProvider(runner),
                    dnsProvider = MacOsDnsProvider(runner),
                    arpProvider = MacOsArpTableProvider(runner),
                    ndpProvider = MacOsNdpTableProvider(runner),
                    mdnsProvider = if (includeMdns) DnsSdMdnsProvider(runner) else null,
                    vendorLookup = vendorLookup
                )
                OsFamily.LINUX -> NetworkContextCollector(
                    wifiProvider = LinuxWifiInfoProvider(runner),
                    gatewayProvider = LinuxGatewayProvider(runner),
                    dnsProvider = LinuxDnsProvider(runner),
                    arpProvider = LinuxArpTableProvider(runner),
                    ndpProvider = LinuxNdpTableProvider(runner),
                    mdnsProvider = if (includeMdns) CompositeMdnsProvider(
                        listOf(
                            DnsSdMdnsProvider(runner),
                            AvahiBrowseMdnsProvider(runner)
                        )
                    ) else null,
                    vendorLookup = vendorLookup
                )
                OsFamily.WINDOWS -> NetworkContextCollector(
                    wifiProvider = WindowsWifiInfoProvider(runner),
                    gatewayProvider = WindowsGatewayProvider(runner),
                    dnsProvider = WindowsDnsProvider(runner),
                    arpProvider = WindowsArpTableProvider(runner),
                    ndpProvider = WindowsNdpTableProvider(runner),
                    mdnsProvider = if (includeMdns) DnsSdMdnsProvider(runner) else null,
                    vendorLookup = vendorLookup
                )
                else -> NetworkContextCollector(
                    wifiProvider = null,
                    gatewayProvider = null,
                    dnsProvider = null,
                    arpProvider = null,
                    ndpProvider = null,
                    mdnsProvider = null,
                    vendorLookup = vendorLookup
                )
            }
        }
    }
}
