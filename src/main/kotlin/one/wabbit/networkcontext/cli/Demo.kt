package one.wabbit.networkcontext.cli

import one.wabbit.networkcontext.MacVendorLookup
import one.wabbit.networkcontext.NetworkContextCollector
import one.wabbit.networkcontext.OUIFileVendorLookup
import java.nio.file.Path
import kotlin.text.get

/**
 * Demo executable. Prints a human-readable snapshot.
 *
 * Usage:
 *   ./gradlew runDemo
 *
 * Optional:
 *   OUI_MANUF=/path/to/manuf ./gradlew runDemo
 */
fun main() {
    val vendorLookup: MacVendorLookup = System.getenv("OUI_MANUF")?.let { path ->
        try {
            OUIFileVendorLookup.fromManufFile(Path.of(path))
        } catch (e: Exception) {
            System.err.println("Failed to load OUI file at '$path': $e")
            MacVendorLookup.tinyBuiltin()
        }
    } ?: MacVendorLookup.tinyBuiltin()

    val collector = NetworkContextCollector.forCurrentPlatform(
        includeMdns = true,
        vendorLookup = vendorLookup
    )

    val snap = collector.collect()

    println("Captured at: ${snap.capturedAt}")
    println("Wi‑Fi: ${snap.wifi}")
    println("Gateway: ${snap.gateway}")
    println("DNS: ${snap.dns?.servers}")

    println()
    println("Devices (${snap.devices.size}):")
    for (d in snap.devices) {
        val tags = buildList {
            add(d.deviceType.name)
            if (d.isGateway) add("GATEWAY")
            if (d.possibleOwner != null) add("owner?=${d.possibleOwner}")
        }.joinToString(",")

        println("- ${d.ipv4 ?: "(no-ipv4)"}  mac=${d.mac ?: "?"}  vendor=${d.vendor ?: "?"}  [$tags]")
        if (d.hostnames.isNotEmpty()) println("  names: ${d.hostnames.joinToString()}")
        if (d.ipv6.isNotEmpty()) println("  ipv6: ${d.ipv6.joinToString()}")
        if (d.mdns.isNotEmpty()) {
            val models = d.mdns.mapNotNull { it.txt["model"] }.distinct()
            if (models.isNotEmpty()) println("  mdns model: ${models.joinToString()}")
        }
    }
}
