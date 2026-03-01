package one.wabbit.networkcontext

import java.time.Instant

data class MdnsRecord(
    val serviceType: String,
    val instanceName: String,
    val hostname: String?,
    val ipv4: List<String>,
    val txt: Map<String, String>
)

/**
 * Minimal MAC address utility.
 *
 * Note: Modern phones/laptops often use randomized / locally-administered MACs per SSID.
 * If [isLocallyAdministered] is true, vendor lookup via OUI is usually meaningless.
 */
data class MacAddress private constructor(val normalized: String, val bytes: ByteArray) {
    val isLocallyAdministered: Boolean get() = (bytes[0].toInt() and 0x02) != 0
    val isMulticast: Boolean get() = (bytes[0].toInt() and 0x01) != 0

    override fun toString(): String = normalized

    companion object {
        // Accept both ':' and '-' separators (Windows often uses '-')
        private val macRegex = Regex("""(?i)\b([0-9a-f]{2}([:-][0-9a-f]{2}){5})\b""")

        fun parseOrNull(input: String?): MacAddress? {
            if (input == null) return null
            val m = macRegex.find(input.trim()) ?: return null
            val raw = m.groupValues[1].lowercase()
            val parts = raw.split(":", "-")
            if (parts.size != 6) return null
            val bytes = ByteArray(6)
            for (i in 0 until 6) {
                bytes[i] = parts[i].toInt(16).toByte()
            }
            val normalized = parts.joinToString(":")
            return MacAddress(normalized, bytes)
        }
    }
}

enum class DeviceType {
    GATEWAY,
    COMPUTER,
    PHONE,
    TABLET,
    PRINTER,
    MEDIA,
    IOT,
    UNKNOWN
}

data class DeviceRecord(
    val ipv4: String?,
    val ipv6: Set<String>,
    val mac: MacAddress?,
    val vendor: String?,
    val hostnames: Set<String>,
    val mdns: List<MdnsRecord>,
    val isGateway: Boolean,
    val deviceType: DeviceType,
    val possibleOwner: String?
)

data class GatewayInfo(
    val ipv4Gateway: String?,
    val interfaceName: String?
)

data class DnsInfo(
    val servers: List<String>
)

data class NetworkSnapshot(
    val capturedAt: Instant,
    val wifi: WifiInfo?,
    val gateway: GatewayInfo?,
    val dns: DnsInfo?,
    val devices: List<DeviceRecord>
)

data class WifiInfo(
    val interfaceName: String?,
    val ssid: String?,
    val bssid: String?,
    val rssiDbm: Int?,
    val noiseDbm: Int?,
    val channel: String?,
    val txRateMbps: Int?,
    val phyMode: String?
)
