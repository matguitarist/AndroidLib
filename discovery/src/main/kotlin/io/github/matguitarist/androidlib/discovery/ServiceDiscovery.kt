package io.github.matguitarist.androidlib.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import kotlin.coroutines.resume

/** Something on the local network that announces itself: a Mac's agent, a TV, a printer. */
data class FoundService(
    val name: String,
    /** As it was asked for: "_macdash._tcp". */
    val type: String,
    val address: InetAddress,
    val port: Int,
    val txt: Map<String, String> = emptyMap(),
) {
    val host: String get() = address.hostAddress.orEmpty()
}

/** Android couldn't start looking. [code] is one of NsdManager's FAILURE_ codes, or null for a refusal. */
class DiscoveryException(val code: Int?, cause: Throwable? = null) : IOException("Discovery failed (${code ?: cause?.message})", cause)

/**
 * Finds services announced on the local network (Bonjour, mDNS), with Android's own NsdManager.
 *
 * It holds the Wi-Fi multicast lock while it looks, finds addresses one at a time as older Androids need, and stops
 * everything when nobody collects. An app that targets Android 17 asks for [LocalNetworkAccess] first.
 */
class ServiceDiscovery(context: Context) {
    private val appContext = context.applicationContext

    /**
     * What's there right now, sorted by name: a new list each time something comes or goes, starting empty.
     * Throws [DiscoveryException] when Android can't look, or may not. Only IPv4 addresses unless [allowsIpv6]: a link-local
     * IPv6 one needs a scope that web addresses handle badly.
     */
    fun services(vararg types: String, allowsIpv6: Boolean = false): Flow<List<FoundService>> = callbackFlow {
        val nsd = appContext.getSystemService(NsdManager::class.java) ?: throw DiscoveryException(null)
        val lock = appContext.getSystemService(WifiManager::class.java)?.createMulticastLock("androidlib-discovery")
        runCatching { lock?.setReferenceCounted(false); lock?.acquire() }
        val found = Found()
        send(emptyList())
        val listeners = ArrayList<NsdManager.DiscoveryListener>()
        try {
            for (type in types.map(::normalizedType).distinct()) {
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onServiceFound(info: NsdServiceInfo) {
                        val name = info.serviceName ?: return
                        val sighting = found.appeared(type, name)
                        launch {
                            val service = resolve(nsd, info, name, type, allowsIpv6) ?: return@launch
                            found.resolved(service, sighting)?.let { trySend(it) }
                        }
                    }
                    override fun onServiceLost(info: NsdServiceInfo) {
                        found.left(type, info.serviceName ?: return)?.let { trySend(it) }
                    }
                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { close(DiscoveryException(errorCode)) }
                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    override fun onDiscoveryStarted(serviceType: String) = Unit
                    override fun onDiscoveryStopped(serviceType: String) = Unit
                }
                try {
                    nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                } catch (error: RuntimeException) { // a missing permission, or too many listeners
                    throw DiscoveryException(null, error)
                }
                listeners += listener
            }
            awaitClose()
        } finally {
            listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } }
            runCatching { lock?.release() }
        }
    }.conflate().flowOn(Dispatchers.IO)

    /** The first service of [type] that [matches], or null when none shows up within [timeoutMs]. */
    suspend fun first(type: String, timeoutMs: Long = 5_000, matches: (FoundService) -> Boolean = { true }): FoundService? =
        withTimeoutOrNull(timeoutMs) { services(type).mapNotNull { list -> list.firstOrNull(matches) }.firstOrNull() }

    private suspend fun resolve(nsd: NsdManager, info: NsdServiceInfo, name: String, type: String, allowsIpv6: Boolean): FoundService? {
        repeat(RESOLVE_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(300)
            // One at a time in the whole app: before Android 14, a second one fails with "already active".
            val resolved = resolving.withLock { withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { resolveOnce(nsd, info) } } ?: return@repeat
            val address = pickAddress(addresses(resolved), allowsIpv6) ?: return null
            val txt = resolved.attributes.orEmpty().mapValues { (_, value) -> value?.toString(Charsets.UTF_8).orEmpty() }
            return FoundService(name, type, address, resolved.port, txt)
        }
        return null
    }

    @Suppress("DEPRECATION") // its replacement needs Android 14
    private suspend fun resolveOnce(nsd: NsdManager, info: NsdServiceInfo): NsdServiceInfo? = suspendCancellableCoroutine { waiting ->
        nsd.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { if (waiting.isActive) waiting.resume(null) }
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) { if (waiting.isActive) waiting.resume(serviceInfo) }
            },
        )
    }

    private fun addresses(info: NsdServiceInfo): List<InetAddress> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(info.host)
        }

    internal companion object {
        private val resolving = Mutex()
        private const val RESOLVE_ATTEMPTS = 3
        private const val RESOLVE_TIMEOUT_MS = 5_000L

        /** Android wants "_http._tcp"; "_http._tcp." and "_http._tcp.local." are written too. */
        fun normalizedType(type: String): String = type.trim().trim('.').removeSuffix(".local").trimEnd('.')

        fun pickAddress(addresses: List<InetAddress>, allowsIpv6: Boolean): InetAddress? =
            addresses.firstOrNull { it is Inet4Address }
                ?: if (allowsIpv6) addresses.firstOrNull { !it.isLinkLocalAddress } ?: addresses.firstOrNull() else null
    }
}

/** Who is there. Finding an address takes a while, and a service can leave, or come back, meanwhile. */
internal class Found {
    private val sightings = HashMap<Pair<String, String>, Long>()
    private val services = HashMap<Pair<String, String>, FoundService>()
    private var count = 0L

    @Synchronized
    fun appeared(type: String, name: String): Long = (++count).also { sightings[type to name] = it }

    /** The new list, or null when the service left since [sighting]. */
    @Synchronized
    fun resolved(service: FoundService, sighting: Long): List<FoundService>? {
        val key = service.type to service.name
        if (sightings[key] != sighting) return null
        services[key] = service
        return list()
    }

    /** The new list, or null when it was never in it. */
    @Synchronized
    fun left(type: String, name: String): List<FoundService>? {
        sightings.remove(type to name)
        return if (services.remove(type to name) != null) list() else null
    }

    private fun list() = services.values.sortedWith(compareBy({ it.name.lowercase() }, { it.type }))
}
