package one.wabbit.networkcontext.providers.mdns

import one.wabbit.networkcontext.MdnsProvider
import one.wabbit.networkcontext.MdnsRecord

/**
 * Simple combiner for multiple mDNS providers.
 */
class CompositeMdnsProvider(private val providers: List<MdnsProvider>) : MdnsProvider {
    override fun browse(): List<MdnsRecord> {
        val out = ArrayList<MdnsRecord>()
        for (p in providers) {
            val r = try {
                p.browse()
            } catch (_: Exception) {
                emptyList()
            }
            out.addAll(r)
        }
        // De-dup by (serviceType, instanceName, ipv4)
        return out.distinctBy { Triple(it.serviceType, it.instanceName, it.ipv4.joinToString(",")) }
    }
}
