package com.dnc.ailang.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Base64
import com.dnc.ailang.BuildConfig
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

class TokenStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("ailang_auth_prefs", Context.MODE_PRIVATE)
    private val credentialVault = CredentialVault(context)
    private val sessionVersion = AtomicLong(0L)

    fun currentSessionVersion(): Long = sessionVersion.get()

    private val _sessionExpired = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val sessionExpiredEvents: SharedFlow<String> = _sessionExpired.asSharedFlow()

    fun notifySessionExpired(reason: String = "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.") {
        clear()
        _sessionExpired.tryEmit(reason)
    }

    fun isTokenValid(leewaySeconds: Long = 30L): Boolean {
        val token = getToken()
        if (token.isNullOrBlank()) return false
        val parts = token.split('.')
        if (parts.size < 2) return false
        return runCatching {
            val decoded = Base64.decode(
                parts[1],
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
            )
            val json = JsonParser.parseString(String(decoded, StandardCharsets.UTF_8)).asJsonObject
            val expSec = json.get("exp")?.asLong ?: return@runCatching false
            expSec * 1000L > System.currentTimeMillis() + leewaySeconds * 1000L
        }.getOrDefault(false)
    }

    fun saveAuth(
        token: String,
        userId: String,
        fullName: String,
        role: String,
        username: String = "",
        currentLevel: String = "A1",
        targetLevel: String = "B2",
    ) {
        sessionVersion.incrementAndGet()
        writeAuthInternal(token, userId, fullName, role, username, currentLevel, targetLevel)
    }

    /** Persist silent re-login token only if the session version has not changed (e.g., user logged out). */
    fun saveAuthIfVersionMatches(
        expectedVersion: Long,
        token: String,
        userId: String,
        fullName: String,
        role: String,
        username: String = "",
        currentLevel: String = "A1",
        targetLevel: String = "B2",
    ): Boolean {
        if (!sessionVersion.compareAndSet(expectedVersion, expectedVersion + 1L)) {
            return false
        }
        writeAuthInternal(token, userId, fullName, role, username, currentLevel, targetLevel)
        return true
    }

    private fun writeAuthInternal(
        token: String,
        userId: String,
        fullName: String,
        role: String,
        username: String,
        currentLevel: String,
        targetLevel: String,
    ) {
        val encToken = credentialVault.encryptString(token)
        val editor = prefs.edit()
            .putString(KEY_USER_ID, userId)
            .putString(KEY_USERNAME, username)
            .putString(KEY_FULL_NAME, fullName)
            .putString(KEY_ROLE, role)
            .putString(KEY_CURRENT_LEVEL, currentLevel)
            .putString(KEY_TARGET_LEVEL, targetLevel)
        if (encToken != null) {
            editor.putString(KEY_TOKEN_ENC, encToken).remove(KEY_TOKEN)
        } else {
            editor.putString(KEY_TOKEN, token).remove(KEY_TOKEN_ENC)
        }
        editor.apply()
    }

    fun updateCachedProfile(fullName: String, currentLevel: String, targetLevel: String) {
        prefs.edit()
            .putString(KEY_FULL_NAME, fullName)
            .putString(KEY_CURRENT_LEVEL, currentLevel)
            .putString(KEY_TARGET_LEVEL, targetLevel)
            .apply()
    }

    fun getToken(): String? {
        val enc = prefs.getString(KEY_TOKEN_ENC, null)
        if (!enc.isNullOrBlank()) {
            val dec = credentialVault.decryptString(enc)
            if (!dec.isNullOrBlank()) return dec
        }
        // One-time migration from legacy plaintext token
        val legacy = prefs.getString(KEY_TOKEN, null)
        if (!legacy.isNullOrBlank()) {
            val migrated = credentialVault.encryptString(legacy)
            if (migrated != null) {
                prefs.edit().putString(KEY_TOKEN_ENC, migrated).remove(KEY_TOKEN).apply()
            }
            return legacy
        }
        return null
    }
    fun getUserId(): String? = prefs.getUserIdOrNull()
    fun getUsername(): String? = prefs.getString(KEY_USERNAME, null)
    fun getFullName(): String? = prefs.getString(KEY_FULL_NAME, null)
    fun getRole(): String? = prefs.getString(KEY_ROLE, null)
    fun getCurrentLevel(): String? = prefs.getString(KEY_CURRENT_LEVEL, null)
    fun getTargetLevel(): String? = prefs.getString(KEY_TARGET_LEVEL, null)

    fun saveRememberedCredentials(username: String, password: String) =
        credentialVault.saveCredentials(username, password)

    fun clearRememberedCredentials() = credentialVault.clearCredentials()

    fun loadRememberedCredentials(): SavedCredentials = credentialVault.loadCredentials()

    fun isEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()
        val device = Build.DEVICE.lowercase()
        val product = Build.PRODUCT.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        return fingerprint.startsWith("generic") ||
            fingerprint.startsWith("unknown") ||
            fingerprint.contains("emulator") ||
            model.contains("google_sdk") ||
            model.contains("emulator") ||
            model.contains("android sdk built for x86") ||
            manufacturer.contains("genymotion") ||
            (brand.startsWith("generic") && device.startsWith("generic")) ||
            product == "google_sdk" ||
            product.contains("sdk_gphone") ||
            product.contains("vbox") ||
            hardware.contains("goldfish") ||
            hardware.contains("ranchu")
    }

    fun publicBaseUrl(): String = BuildConfig.PUBLIC_API_BASE_URL.trim()

    fun lanBaseUrl(): String = BuildConfig.LAN_API_BASE_URL.trim()

    fun defaultBaseUrl(): String {
        if (isEmulator()) return BuildConfig.API_BASE_URL
        return publicBaseUrl().ifBlank { lanBaseUrl() }
    }

    fun saveServerBaseUrl(rawInput: String): Result<String> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_SERVER_BASE_URL).apply()
            return Result.success(defaultBaseUrl())
        }
        val hasScheme = trimmed.startsWith("http://") || trimmed.startsWith("https://")
        val rawHostPart = trimmed.substringBefore("/").substringBefore(":")
        val isLocalOrIpv4 = rawHostPart.equals("localhost", ignoreCase = true) ||
            IPV4_REGEX.matches(rawHostPart)
        val withScheme = when {
            hasScheme -> trimmed
            isLocalOrIpv4 -> "http://$trimmed"
            else -> "https://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("Địa chỉ Server không hợp lệ"))

        val explicitPort = withScheme.substringAfter("://").substringBefore("/").contains(":")
        val parsedIsLocalOrIpv4 = parsed.host.equals("localhost", ignoreCase = true) ||
            IPV4_REGEX.matches(parsed.host)
        val finalUrl = if (!explicitPort && parsed.scheme == "http" && parsedIsLocalOrIpv4) {
            parsed.newBuilder().port(8000).encodedPath("/").build().toString()
        } else {
            parsed.newBuilder().encodedPath("/").build().toString()
        }
        prefs.edit().putString(KEY_SERVER_BASE_URL, finalUrl).apply()
        return Result.success(finalUrl)
    }

    fun getServerBaseUrl(): String {
        val saved = prefs.getString(KEY_SERVER_BASE_URL, null)?.takeIf { it.isNotBlank() }
            ?: return defaultBaseUrl()
        val host = saved.toHttpUrlOrNull()?.host
        if (!isEmulator() && (host == "10.0.2.2" || host == "localhost")) {
            return defaultBaseUrl()
        }
        val compiledPublic = publicBaseUrl()
        val isEphemeralTunnel = host != null && (
            host.endsWith(".loca.lt") ||
                host.endsWith(".serveousercontent.com") ||
                host.endsWith(".serveo.net") ||
                host.endsWith(".trycloudflare.com") ||
                host.endsWith(".lhr.life")
            )
        if (!isEmulator() && compiledPublic.isNotBlank() && isEphemeralTunnel && saved != compiledPublic) {
            prefs.edit().putString(KEY_SERVER_BASE_URL, compiledPublic).apply()
            return compiledPublic
        }
        return saved
    }

    fun getWsBaseUrl(): String {
        val httpBase = getServerBaseUrl()
        return when {
            httpBase.startsWith("https://") -> "wss://" + httpBase.removePrefix("https://")
            httpBase.startsWith("http://") -> "ws://" + httpBase.removePrefix("http://")
            else -> BuildConfig.WS_BASE_URL
        }
    }

    fun clear() {
        sessionVersion.incrementAndGet()
        // Preserve user-configured server URL & Keystore-remembered credentials across logout
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_TOKEN_ENC)
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(KEY_FULL_NAME)
            .remove(KEY_ROLE)
            .remove(KEY_CURRENT_LEVEL)
            .remove(KEY_TARGET_LEVEL)
            .apply()
    }

    private fun SharedPreferences.getUserIdOrNull(): String? = getString(KEY_USER_ID, null)

    companion object {
        private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        private const val KEY_TOKEN = "jwt_token"
        private const val KEY_TOKEN_ENC = "jwt_token_enc"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USERNAME = "username"
        private const val KEY_FULL_NAME = "full_name"
        private const val KEY_ROLE = "user_role"
        private const val KEY_CURRENT_LEVEL = "current_level"
        private const val KEY_TARGET_LEVEL = "target_level"
        private const val KEY_SERVER_BASE_URL = "server_base_url"
    }
}
