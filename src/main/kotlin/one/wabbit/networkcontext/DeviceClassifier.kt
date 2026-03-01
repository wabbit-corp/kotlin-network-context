package one.wabbit.networkcontext

object DeviceClassifier {
    fun classify(
        isGateway: Boolean,
        vendor: String?,
        hostnames: Set<String>,
        mdns: List<MdnsRecord>
    ): DeviceType {
        if (isGateway) return DeviceType.GATEWAY

        val names = (hostnames + mdns.map { it.instanceName }).map { it.lowercase() }

        fun anyContains(vararg needles: String): Boolean =
            names.any { n -> needles.any { needle -> n.contains(needle) } }

        // mDNS TXT "model" often exists for _device-info._tcp
        val model = mdns.firstNotNullOfOrNull { it.txt["model"] }?.lowercase()

        if (anyContains("printer", "brother", "epson", "canon", "hp")) return DeviceType.PRINTER
        if (anyContains("appletv", "apple tv", "sonos", "chromecast", "roku", "airplay", "speaker")) return DeviceType.MEDIA

        // Phones/tablets
        if (anyContains("iphone", "android", "pixel", "galaxy", "oneplus", "phone")) return DeviceType.PHONE
        if (anyContains("ipad", "tablet")) return DeviceType.TABLET

        // Computers
        if (anyContains("macbook", "imac", "mac mini", "thinkpad", "laptop", "desktop", "windows", "ubuntu", "debian", "fedora", "arch")) {
            return DeviceType.COMPUTER
        }

        // Model hints
        if (model != null) {
            if (model.contains("iphone")) return DeviceType.PHONE
            if (model.contains("ipad")) return DeviceType.TABLET
            if (model.contains("mac")) return DeviceType.COMPUTER
            if (model.contains("appletv") || model.contains("apple tv")) return DeviceType.MEDIA
        }

        // Vendor hints (weak, but better than nothing)
        val v = vendor?.lowercase() ?: ""
        if (v.contains("apple")) {
            // Apple could be anything; if no better clue, default to COMPUTER.
            return DeviceType.COMPUTER
        }
        if (v.contains("samsung") || v.contains("google")) return DeviceType.PHONE
        if (v.contains("brother") || v.contains("epson") || v.contains("canon") || v.contains("hewlett")) return DeviceType.PRINTER

        return DeviceType.UNKNOWN
    }
}

object OwnerHeuristics {
    private val ownerRegex = Regex("""^\s*([^’']+?)[’']s\s+.*$""")

    /**
     * Extract a *possible* owner name from device names like "Alice’s iPhone".
     * This is best-effort and should be treated as a hint, not a fact.
     */
    fun extractOwner(names: Collection<String>): String? {
        for (name in names) {
            val m = ownerRegex.matchEntire(name.trim()) ?: continue
            val owner = m.groupValues[1].trim()
            if (owner.length in 2..40) return owner
        }
        return null
    }
}
