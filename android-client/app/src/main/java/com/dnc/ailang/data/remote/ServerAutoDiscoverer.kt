package com.dnc.ailang.data.remote

import com.dnc.ailang.BuildConfig
import com.dnc.ailang.data.local.TokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

/**
 * Discovers a reachable English For Everyone backend via the configured public HTTPS tunnel,
 * emulator host, or local Wi-Fi LAN without requiring manual IP configuration on physical devices.
 */
class ServerAutoDiscoverer(
    private val tokenStore: TokenStore,
) {
    private val lanProbeClient = OkHttpClient.Builder()
        .connectTimeout(900, TimeUnit.MILLISECONDS)
        .readTimeout(1800, TimeUnit.MILLISECONDS)
        .writeTimeout(1500, TimeUnit.MILLISECONDS)
        .build()

    private val publicProbeClient = OkHttpClient.Builder()
        .connectTimeout(4500, TimeUnit.MILLISECONDS)
        .readTimeout(6500, TimeUnit.MILLISECONDS)
        .writeTimeout(4000, TimeUnit.MILLISECONDS)
        .build()

    private val mutex = Mutex()

    suspend fun discoverAndSave(forceRefresh: Boolean = false): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = tokenStore.getServerBaseUrl()
            val fastCandidates = buildList {
                if (tokenStore.isEmulator()) {
                    if (!forceRefresh) add(current)
                    add("http://10.0.2.2:8000/")
                    add(tokenStore.defaultBaseUrl())
                    add("http://127.0.0.1:8000/")
                    add(tokenStore.publicBaseUrl())
                    if (forceRefresh) add(current)
                } else {
                    add(tokenStore.lanBaseUrl())
                    if (!forceRefresh) add(current)
                    add(tokenStore.publicBaseUrl())
                    add(tokenStore.defaultBaseUrl())
                    add("http://127.0.0.1:8000/")
                    if (forceRefresh) add(current)
                }
            }.map { it.trim() }.filter { it.isNotBlank() }.distinct()

            for (candidate in fastCandidates) {
                if (isBackendHealthy(candidate)) {
                    tokenStore.saveServerBaseUrl(candidate)
                    return@withLock candidate
                }
            }

            // Safe same-subnet DHCP-drift check (e.g. 192.168.1.15 -> 192.168.1.14) for Debug & Release
            val activePrefixes = getActiveLanPrefixes()
            val compiledLanHost = tokenStore.lanBaseUrl().toHttpUrlOrNull()?.host
            if (!tokenStore.isEmulator() && compiledLanHost != null && IPV4_REGEX.matches(compiledLanHost)) {
                val lanPrefix = compiledLanHost.substringBeforeLast('.') + "."
                val compiledOctet = compiledLanHost.substringAfterLast('.').toIntOrNull()
                if (compiledOctet != null && lanPrefix in activePrefixes) {
                    val alreadyProbed = fastCandidates.toSet()
                    val lo = (compiledOctet - DHCP_WINDOW_RADIUS).coerceAtLeast(1)
                    val hi = (compiledOctet + DHCP_WINDOW_RADIUS).coerceAtMost(254)
                    val neighbors = (lo..hi)
                        .map { "http://$lanPrefix$it:8000/" }
                        .filter { it !in alreadyProbed }
                    val foundNeighbor = coroutineScope {
                        neighbors.map { url ->
                            async(Dispatchers.IO) {
                                if (isBackendHealthy(url)) url else null
                            }
                        }.awaitAll().firstOrNull { it != null }
                    }
                    if (foundNeighbor != null) {
                        tokenStore.saveServerBaseUrl(foundNeighbor)
                        return@withLock foundNeighbor
                    }
                }
            }

            if (BuildConfig.DEBUG) {
                for (prefix in activePrefixes) {
                    val hosts = (1..254).map { "http://$prefix$it:8000/" }
                    for (batch in hosts.chunked(64)) {
                        val found = coroutineScope {
                            batch.map { url ->
                                async(Dispatchers.IO) {
                                    if (isBackendHealthy(url)) url else null
                                }
                            }.awaitAll().firstOrNull { it != null }
                        }
                        if (found != null) {
                            tokenStore.saveServerBaseUrl(found)
                            return@withLock found
                        }
                    }
                }
            }

            // One delayed retry against public HTTPS tunnel to ride out brief loca.lt reconnect blips
            val publicUrl = tokenStore.publicBaseUrl().trim()
            if (forceRefresh && publicUrl.isNotBlank()) {
                delay(PUBLIC_REPROBE_DELAY_MS)
                if (isBackendHealthy(publicUrl)) {
                    tokenStore.saveServerBaseUrl(publicUrl)
                    return@withLock publicUrl
                }
            }
            null
        }
    }

    private fun isBackendHealthy(baseUrl: String): Boolean {
        return runCatching {
            val healthUrl = baseUrl.trimEnd('/') + "/health"
            val req = Request.Builder()
                .url(healthUrl)
                .header("Bypass-Tunnel-Reminder", "true")
                .get()
                .build()
            val client = selectProbeClient(baseUrl)
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body?.string().orEmpty()
                body.contains("\"status\"") && body.contains("\"ok\"") && body.contains("\"mock_ai\"")
            }
        }.getOrDefault(false)
    }

    private fun selectProbeClient(baseUrl: String): OkHttpClient {
        if (baseUrl.startsWith("https://")) return publicProbeClient
        val host = baseUrl.toHttpUrlOrNull()?.host ?: return lanProbeClient
        val isLocalPrivate = runCatching {
            val addr = InetAddress.getByName(host)
            addr.isLoopbackAddress || addr.isSiteLocalAddress
        }.getOrDefault(false)
        return if (isLocalPrivate) lanProbeClient else publicProbeClient
    }

    private fun getActiveLanPrefixes(): List<String> {
        val prefixes = LinkedHashSet<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("169.254.") || ip.startsWith("10.0.2.")) continue
                        val prefix = ip.substringBeforeLast('.') + "."
                        prefixes.add(prefix)
                    }
                }
            }
        }
        return prefixes.toList()
    }

    companion object {
        private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        private const val DHCP_WINDOW_RADIUS = 12
        private const val PUBLIC_REPROBE_DELAY_MS = 1000L
    }
}
