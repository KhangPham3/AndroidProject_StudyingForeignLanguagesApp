package com.dnc.ailang.data.remote

import com.dnc.ailang.data.local.TokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

/**
 * Discovers a reachable English For Everyone backend on the emulator host or local Wi-Fi LAN
 * without requiring manual IP configuration on physical Android devices.
 */
class ServerAutoDiscoverer(
    private val tokenStore: TokenStore,
) {
    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(450, TimeUnit.MILLISECONDS)
        .readTimeout(900, TimeUnit.MILLISECONDS)
        .writeTimeout(900, TimeUnit.MILLISECONDS)
        .build()

    private val mutex = Mutex()

    suspend fun discoverAndSave(): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val fastCandidates = buildList {
                add(tokenStore.getServerBaseUrl())
                add(tokenStore.defaultBaseUrl())
                add("http://127.0.0.1:8000/")
                if (tokenStore.isEmulator()) {
                    add("http://10.0.2.2:8000/")
                }
            }.distinct()

            for (candidate in fastCandidates) {
                if (isBackendHealthy(candidate)) {
                    tokenStore.saveServerBaseUrl(candidate)
                    return@withLock candidate
                }
            }

            val prefixes = getActiveLanPrefixes()
            for (prefix in prefixes) {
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
            null
        }
    }

    private fun isBackendHealthy(baseUrl: String): Boolean {
        return runCatching {
            val healthUrl = baseUrl.trimEnd('/') + "/health"
            val req = Request.Builder().url(healthUrl).get().build()
            probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body?.string().orEmpty()
                body.contains("\"status\"") && body.contains("\"ok\"") && body.contains("\"mock_ai\"")
            }
        }.getOrDefault(false)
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
}
