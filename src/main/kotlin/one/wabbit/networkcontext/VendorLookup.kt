package one.wabbit.networkcontext

import java.nio.file.Files
import java.nio.file.Path

interface MacVendorLookup {
    fun vendorFor(mac: MacAddress): String?

    companion object {
        /**
         * Tiny built-in map so the library works out of the box.
         * For real coverage, load a proper OUI/manuf file via [OUIFileVendorLookup.fromManufFile].
         */
        fun tinyBuiltin(): MacVendorLookup = TinyBuiltinMacVendorLookup
    }
}

private object TinyBuiltinMacVendorLookup : MacVendorLookup {
    // This is intentionally small. People can bring their own OUI database.
    private val prefixes = mapOf(
        "ac:de:48" to "Apple, Inc.",
        "f4:5c:89" to "Apple, Inc.",
        "3c:5a:b4" to "Google, Inc.",
        "dc:a6:32" to "Samsung Electronics",
        "b8:27:eb" to "Raspberry Pi Foundation",
        "00:1a:11" to "Google (Nest)",
        "ec:fa:bc" to "Ubiquiti Networks"
    )

    override fun vendorFor(mac: MacAddress): String? {
        val p = mac.normalized.substring(0, 8)
        return prefixes[p]
    }
}

class OUIFileVendorLookup(private val prefixes: Map<String, String>) : MacVendorLookup {
    override fun vendorFor(mac: MacAddress): String? {
        val p = mac.normalized.substring(0, 8)
        return prefixes[p]
    }

    companion object {
        /**
         * Loads a "manuf" style file (Wireshark-compatible) or any file where each useful line begins with
         * an OUI prefix (e.g. "aa:bb:cc") and then whitespace and a vendor name.
         *
         * Example lines:
         *   00:11:22   Some Vendor
         *   00:11:22:33:44:55   Specific Device (ignored; we keep the OUI)
         *
         * Lines starting with '#' are ignored.
         */
        fun fromManufFile(path: Path): OUIFileVendorLookup {
            val map = HashMap<String, String>(50_000)
            Files.newBufferedReader(path).useLines { lines ->
                lines.forEach { line ->
                    val t = line.trim()
                    if (t.isEmpty() || t.startsWith("#")) return@forEach
                    val parts = t.split(Regex("\\s+"), limit = 2)
                    if (parts.size < 2) return@forEach
                    val keyRaw = parts[0].lowercase()
                    // Keep the first 3 bytes as OUI.
                    val oui = keyRaw.split(":").take(3).joinToString(":")
                    if (oui.count { it == ':' } != 2) return@forEach
                    val vendor = parts[1].trim()
                    if (vendor.isNotEmpty()) map.putIfAbsent(oui, vendor)
                }
            }
            val normalized = map.mapKeys { (k, _) -> k.padEnd(8, '0').substring(0, 8) } // "aa:bb:cc" -> "aa:bb:cc"
            // The pad/substr above is a no-op for correct keys; kept to be defensive.
            return OUIFileVendorLookup(normalized)
        }
    }
}
