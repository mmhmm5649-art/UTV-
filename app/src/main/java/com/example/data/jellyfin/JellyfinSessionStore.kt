package com.example.data.jellyfin

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.remote.UtvNetworkClient
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface JellyfinSessionStore {
    fun getOrCreateDeviceId(): String
    fun loadSession(): JellyfinSession?
    fun saveSession(session: JellyfinSession)
    fun clearSession()
}

/**
 * Hardware-backed Android Keystore (AES-256-GCM) encrypted storage for Jellyfin sessions.
 * - Never stores plaintext passwords or plaintext access tokens.
 * - Generates a stable per-install random deviceId for Jellyfin session tracking.
 * - Wipes encrypted payload cleanly on disconnect or session invalidation.
 */
class AndroidKeystoreJellyfinSessionStore(
    context: Context,
) : JellyfinSessionStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val adapter = UtvNetworkClient.moshi.adapter(JellyfinSession::class.java)

    override fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = "utv-${UUID.randomUUID()}"
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    override fun loadSession(): JellyfinSession? {
        val encoded = prefs.getString(KEY_SESSION_BLOB, null) ?: return null
        return runCatching {
            val raw = Base64.decode(encoded, Base64.NO_WRAP)
            if (raw.size <= GCM_IV_BYTES) return null
            val iv = raw.copyOfRange(0, GCM_IV_BYTES)
            val cipherText = raw.copyOfRange(GCM_IV_BYTES, raw.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainJson = String(cipher.doFinal(cipherText), StandardCharsets.UTF_8)
            val session = adapter.fromJson(plainJson)
            // Validate stored URL is still strict HTTPS
            if (session != null && JellyfinUrlValidator.normalizeAndValidateServerUrl(session.serverUrl).isSuccess) {
                session
            } else {
                clearSession()
                null
            }
        }.getOrElse {
            // Corrupted or key-invalidated blob: clear cleanly so user can sign in again
            clearSession()
            null
        }
    }

    override fun saveSession(session: JellyfinSession) {
        val plainJson = adapter.toJson(session)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainJson.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        prefs.edit().putString(KEY_SESSION_BLOB, encoded).apply()
    }

    override fun clearSession() {
        prefs.edit().remove(KEY_SESSION_BLOB).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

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
        private const val KEY_ALIAS = "utv_jellyfin_session_aes_gcm_key"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val PREFS_NAME = "utv_jellyfin_secure_prefs"
        private const val KEY_SESSION_BLOB = "encrypted_session_blob"
        private const val KEY_DEVICE_ID = "jellyfin_device_id"
    }
}
