package one.wabbit.networkcontext

interface WifiInfoProvider {
    fun getWifiInfo(): WifiInfo?
}

interface GatewayProvider {
    fun getGateway(): GatewayInfo?
}

interface DnsProvider {
    fun getDnsInfo(): DnsInfo?
}

data class ArpEntry(val ipv4: String, val mac: MacAddress, val netif: String?)

interface ArpTableProvider {
    fun getArpEntries(): List<ArpEntry>
}

data class NdpEntry(val ipv6: String, val mac: MacAddress, val netif: String?)

interface NdpTableProvider {
    fun getNdpEntries(): List<NdpEntry>
}

interface MdnsProvider {
    /**
     * Returns best-effort mDNS records discovered during a short browse window.
     */
    fun browse(): List<MdnsRecord>
}
