package com.dnc.ailang.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.dnc.ailang.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class TokenStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("ailang_auth_prefs", Context.MODE_PRIVATE)

    fun saveAuth(token: String, userId: String, fullName: String, role: String) {
        prefs.edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_USER_ID, userId)
            .putString(KEY_FULL_NAME, fullName)
            .putString(KEY_ROLE, role)
            .apply()
    }

    fun getToken(): String? = prefs.getString(KEY_TOKEN, null)
    fun getUserId(): String? = prefs.getUserIdOrNull()
    fun getFullName(): String? = prefs.getString(KEY_FULL_NAME, null)
    fun getRole(): String? = prefs.getString(KEY_ROLE, null)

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

    fun defaultBaseUrl(): String {
        return if (isEmulator()) BuildConfig.API_BASE_URL else BuildConfig.LAN_API_BASE_URL
    }

    fun saveServerBaseUrl(rawInput: String): Result<String> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_SERVER_BASE_URL).apply()
            return Result.success(defaultBaseUrl())
        }
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("Địa chỉ Server không hợp lệ"))

        val explicitPort = withScheme.substringAfter("://").substringBefore("/").contains(":")
        val finalUrl = if (!explicitPort && parsed.scheme == "http") {
            parsed.newBuilder().port(8000).encodedPath("/").build().toString()
        } else {
            parsed.newBuilder().encodedPath("/").build().toString()
        }
        prefs.edit().putString(KEY_SERVER_BASE_URL, finalUrl).apply()
        return Result.success(finalUrl)
    }

    fun getServerBaseUrl(): String {
        val saved = prefs.getString(KEY_SERVER_BASE_URL, null)?.takeIf { it.isNotBlank() }
        if (saved == null) return defaultBaseUrl()
        val host = saved.toHttpUrlOrNull()?.host
        if (!isEmulator() && (host == "10.0.2.2" || host == "localhost")) {
            return defaultBaseUrl()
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
        // Preserve user-configured server URL across logout
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_FULL_NAME)
            .remove(KEY_ROLE)
            .apply()
    }

    private fun SharedPreferences.getUserIdOrNull(): String? = getString(KEY_USER_ID, null)

    companion object {
        private const val KEY_TOKEN = "jwt_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_FULL_NAME = "full_name"
        private const val KEY_ROLE = "user_role"
        private const val KEY_SERVER_BASE_URL = "server_base_url"
    }
}
