package com.dnc.ailang.data.local

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SavedCredentials(
    val rememberMe: Boolean = false,
    val username: String = "",
    val password: String = "",
)

/**
 * Encrypts remembered login credentials using Android Keystore AES-256-GCM.
 * Passwords are never stored in plain text.
 */
class CredentialVault(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveCredentials(username: String, password: String) {
        runCatching {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val payload = "$username\n$password".toByteArray(StandardCharsets.UTF_8)
            val encrypted = cipher.doFinal(payload)
            prefs.edit()
                .putBoolean(KEY_REMEMBER, true)
                .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString(KEY_DATA, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .apply()
        }.onFailure {
            clearCredentials()
        }
    }

    fun clearCredentials() {
        prefs.edit()
            .putBoolean(KEY_REMEMBER, false)
            .remove(KEY_IV)
            .remove(KEY_DATA)
            .apply()
    }

    fun loadCredentials(): SavedCredentials {
        if (!prefs.getBoolean(KEY_REMEMBER, false)) return SavedCredentials()
        val ivB64 = prefs.getString(KEY_IV, null) ?: return SavedCredentials()
        val dataB64 = prefs.getString(KEY_DATA, null) ?: return SavedCredentials()
        return runCatching {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(TAG_LENGTH_BITS, Base64.decode(ivB64, Base64.NO_WRAP))
            cipher.init(Cipher.DECRYPT_MODE, key, spec)
            val plain = String(cipher.doFinal(Base64.decode(dataB64, Base64.NO_WRAP)), StandardCharsets.UTF_8)
            val sep = plain.indexOf('\n')
            if (sep < 0) return@runCatching SavedCredentials()
            val user = plain.substring(0, sep)
            val pass = plain.substring(sep + 1)
            SavedCredentials(rememberMe = true, username = user, password = pass)
        }.getOrElse {
            clearCredentials()
            SavedCredentials()
        }
    }

    fun encryptString(value: String): String? {
        return runCatching {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
            "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(encrypted, Base64.NO_WRAP)}"
        }.getOrNull()
    }

    fun decryptString(encoded: String?): String? {
        if (encoded.isNullOrBlank()) return null
        val sep = encoded.indexOf(':')
        if (sep <= 0) return null
        return runCatching {
            val iv = Base64.decode(encoded.substring(0, sep), Base64.NO_WRAP)
            val cipherBytes = Base64.decode(encoded.substring(sep + 1), Base64.NO_WRAP)
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "ailang_cred_vault_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_LENGTH_BITS = 128
        private const val PREFS_NAME = "ailang_cred_vault"
        private const val KEY_REMEMBER = "remember_me"
        private const val KEY_IV = "enc_iv"
        private const val KEY_DATA = "enc_data"
    }
}
