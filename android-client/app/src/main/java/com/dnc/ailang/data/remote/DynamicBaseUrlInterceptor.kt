package com.dnc.ailang.data.remote

import com.dnc.ailang.data.local.TokenStore
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Rewrites outgoing Retrofit HTTP requests dynamically using the Server IP/URL
 * configured in TokenStore (so real devices on Wi-Fi LAN never depend on hardcoded localhost).
 */
class DynamicBaseUrlInterceptor(private val tokenStore: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val targetBase = tokenStore.getServerBaseUrl().toHttpUrlOrNull()
        if (targetBase != null) {
            val newUrl = original.url.newBuilder()
                .scheme(targetBase.scheme)
                .host(targetBase.host)
                .port(targetBase.port)
                .build()
            return chain.proceed(original.newBuilder().url(newUrl).build())
        }
        return chain.proceed(original)
    }
}
