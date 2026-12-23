package com.dnc.ailang.data.remote

import com.dnc.ailang.data.local.TokenStore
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
        val firstReq = rewriteRequest(original, tokenStore.getServerBaseUrl())
        return try {
            val response = chain.proceed(firstReq)
            if (response.code !in GATEWAY_ERROR_CODES) {
                return response
            }
            val recovered = runBlocking { serverAutoDiscoverer.discoverAndSave(forceRefresh = true) }
            if (recovered != null) {
                response.close()
                chain.proceed(rewriteRequest(original, recovered))
            } else {
                response
            }
        } catch (ioe: IOException) {
            val recovered = runBlocking { serverAutoDiscoverer.discoverAndSave(forceRefresh = true) }
            if (recovered != null) {
                chain.proceed(rewriteRequest(original, recovered))
            } else {
                throw ioe
            }
        }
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
        private val GATEWAY_ERROR_CODES = setOf(502, 503, 504)
    }
}
