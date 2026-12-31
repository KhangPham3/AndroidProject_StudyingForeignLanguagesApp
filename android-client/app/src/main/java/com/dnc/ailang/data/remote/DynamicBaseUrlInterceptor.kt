package com.dnc.ailang.data.remote

import com.dnc.ailang.data.local.TokenStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Rewrites outgoing Retrofit HTTP requests dynamically using the Server IP/URL
 * configured in TokenStore and automatically fails over on 502/503/504 or I/O errors.
 */
class DynamicBaseUrlInterceptor(
    private val tokenStore: TokenStore,
    private val serverAutoDiscoverer: ServerAutoDiscoverer,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val canRetryBody = original.body?.isOneShot() != true
        var lastTargetUrl = tokenStore.getServerBaseUrl()
        var lastResponse: Response? = null
        var lastError: IOException? = null

        val maxAttempts = if (canRetryBody) 1 + MAX_RECOVERY_RETRIES else 1
        for (attempt in 0 until maxAttempts) {
            if (attempt > 0) {
                lastResponse?.close()
                lastResponse = null
                val recovered = runBlocking {
                    if (attempt > 1) {
                        delay(SECOND_RETRY_DELAY_MS)
                    }
                    serverAutoDiscoverer.discoverAndSave(forceRefresh = true)
                }
                lastTargetUrl = recovered ?: tokenStore.getServerBaseUrl()
            }

            try {
                val resp = chain.proceed(rewriteRequest(original, lastTargetUrl))
                if (resp.code !in GATEWAY_ERROR_CODES || attempt == maxAttempts - 1) {
                    return resp
                }
                lastResponse = resp
                lastError = null
            } catch (ioe: IOException) {
                lastError = ioe
                if (attempt == maxAttempts - 1) {
                    throw ioe
                }
            }
        }

        lastResponse?.let { return it }
        throw (lastError ?: IOException("Không thể kết nối tới máy chủ."))
    }

    private fun rewriteRequest(original: Request, baseUrl: String): Request {
        val builder = original.newBuilder().header("Bypass-Tunnel-Reminder", "true")
        val targetBase = baseUrl.toHttpUrlOrNull()
        if (targetBase != null) {
            val newUrl = original.url.newBuilder()
                .scheme(targetBase.scheme)
                .host(targetBase.host)
                .port(targetBase.port)
                .build()
            builder.url(newUrl)
        }
        return builder.build()
    }

    companion object {
        private const val MAX_RECOVERY_RETRIES = 2
        private const val SECOND_RETRY_DELAY_MS = 1200L
        private val GATEWAY_ERROR_CODES = setOf(502, 503, 504)
    }
}
