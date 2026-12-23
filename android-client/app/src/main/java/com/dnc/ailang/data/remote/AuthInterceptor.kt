package com.dnc.ailang.data.remote

import com.dnc.ailang.data.local.TokenStore
import com.google.gson.Gson
import com.google.gson.JsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * Attaches JWT Bearer tokens to outgoing requests and automatically recovers from 401
 * via silent re-login (when Keystore-remembered credentials exist) or redirects to Login.
 */
class AuthInterceptor(private val tokenStore: TokenStore) : Interceptor {

    private val refreshLock = Any()
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val reloginClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath
        val isAuthEndpoint = path.contains("/auth/login") || path.contains("/auth/register")

        val usedToken = tokenStore.getToken()
        val request = if (!usedToken.isNullOrBlank() && !isAuthEndpoint) {
            original.newBuilder()
                .header("Authorization", "Bearer $usedToken")
                .build()
        } else {
            original
        }

        val response = chain.proceed(request)
        if (response.code != 401 || isAuthEndpoint) {
            return response
        }

        val recoveredToken = synchronized(refreshLock) {
            val latestToken = tokenStore.getToken()
            if (!latestToken.isNullOrBlank() && latestToken != usedToken && tokenStore.isTokenValid()) {
                return@synchronized latestToken
            }
            attemptSilentRelogin()
        }

        return if (!recoveredToken.isNullOrBlank()) {
            response.close()
            val retryReq = original.newBuilder()
                .header("Authorization", "Bearer $recoveredToken")
                .build()
            chain.proceed(retryReq)
        } else {
            tokenStore.notifySessionExpired()
            response
        }
    }

    private fun attemptSilentRelogin(): String? {
        val saved = tokenStore.loadRememberedCredentials()
        if (!saved.rememberMe || saved.username.isBlank() || saved.password.isBlank()) {
            return null
        }
        val baseUrl = tokenStore.getServerBaseUrl().trimEnd('/')
        val bodyJson = gson.toJson(mapOf("username" to saved.username, "password" to saved.password))
        val loginReq = Request.Builder()
            .url("$baseUrl/api/v1/auth/login")
            .header("Bypass-Tunnel-Reminder", "true")
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        return runCatching {
            reloginClient.newCall(loginReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                val root = gson.fromJson(raw, JsonObject::class.java)
                val accessToken = root.get("access_token")?.asString?.takeIf { it.isNotBlank() }
                    ?: return@use null
                val userObj = root.getAsJsonObject("user") ?: return@use null
                tokenStore.saveAuth(
                    token = accessToken,
                    userId = userObj.get("user_id")?.asString.orEmpty(),
                    fullName = userObj.get("full_name")?.asString.orEmpty(),
                    role = userObj.get("role")?.asString ?: "LEARNER",
                    username = userObj.get("username")?.asString.orEmpty(),
                    currentLevel = userObj.get("current_level")?.asString ?: "A1",
                    targetLevel = userObj.get("target_level")?.asString ?: "B2",
                )
                accessToken
            }
        }.getOrNull()
    }
}
