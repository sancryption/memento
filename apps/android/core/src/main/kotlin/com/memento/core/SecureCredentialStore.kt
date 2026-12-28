package com.memento.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android Keystore AES-256-GCM encrypted store for:
 * - Ed25519 device private key seed (never leaves device)
 * - Short-lived access token and rotating refresh token
 * - Device ID and Key ID
 *
 * Fails closed: corrupt/tampered ciphertext returns null rather than silently falling back to plaintext.
 */
class SecureCredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class StoredDeviceIdentity(
        val deviceId: String,
        val keyId: String,
        val seed: ByteArray,
        val publicKeyBase64Url: String,
        val fingerprint: String,
    )

    data class StoredAuthTokens(
        val accessToken: String,
        val expiresAt: String,
        val userId: String,
        val refreshToken: String?,
        val origin: String,
    )

    // All store instances (foreground and WorkManager) share a single writer lock.
    private fun profile(tokens: StoredAuthTokens?): String {
        if (tokens == null) return "offline."
        val bytes = java.security.MessageDigest.getInstance("SHA-256")
            .digest("${tokens.origin}|${tokens.userId}".toByteArray())
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE) + "."
    }

    fun libraryIdentity(): Pair<StoredAuthTokens?, StoredDeviceIdentity> = synchronized(lock) {
        val session = loadAuthTokens()?.takeIf { isDeviceRegistered() }
        session to identity(profile(session))
    }

    fun getOrCreateDeviceIdentity(): StoredDeviceIdentity = synchronized(lock) {
        identity(profile(loadAuthTokens()))
    }

    private fun identity(prefix: String): StoredDeviceIdentity {
        val existingId = getDecryptedString(prefix + KEY_DEVICE_ID)
        val existingKeyId = getDecryptedString(prefix + KEY_KEY_ID)
        val existingSeedB64 = getDecryptedString(prefix + KEY_PRIVATE_SEED)

        if (existingId != null && existingKeyId != null && existingSeedB64 != null) {
            val seed = Base64.decode(existingSeedB64, Base64.NO_WRAP)
            if (seed.size == DeviceSignatureProtocol.PRIVATE_KEY_SEED_BYTES) {
                val kp = DeviceSignatureProtocol.keyPairFromSeed(seed)
                val pub = kp.publicKeyBase64Url
                return StoredDeviceIdentity(
                    deviceId = existingId,
                    keyId = existingKeyId,
                    seed = seed,
                    publicKeyBase64Url = pub,
                    fingerprint = DeviceSignatureProtocol.shortFingerprint(pub),
                )
            }
        }

        check(listOf(prefix + KEY_DEVICE_ID, prefix + KEY_KEY_ID, prefix + KEY_PRIVATE_SEED).none(prefs::contains)) {
            "Device identity is incomplete. Recovery required."
        }
        val deviceId = UUID.randomUUID().toString().lowercase()
        val keyId = "and-${UUID.randomUUID().toString().lowercase().take(12)}"
        val kp = DeviceSignatureProtocol.generateKeyPair()
        val seedB64 = Base64.encodeToString(kp.seed, Base64.NO_WRAP)

        check(prefs.edit()
            .putString(prefix + KEY_DEVICE_ID, encrypt(deviceId))
            .putString(prefix + KEY_KEY_ID, encrypt(keyId))
            .putString(prefix + KEY_PRIVATE_SEED, encrypt(seedB64))
            .commit())
        val pub = kp.publicKeyBase64Url
        return StoredDeviceIdentity(
            deviceId = deviceId,
            keyId = keyId,
            seed = kp.seed,
            publicKeyBase64Url = pub,
            fingerprint = DeviceSignatureProtocol.shortFingerprint(pub),
        )
    }

    fun saveAuthTokens(tokens: StoredAuthTokens, expected: StoredAuthTokens? = null) = synchronized(lock) {
        check(loadAuthTokens() == expected) { "Session changed. Sign in again." }
        require(UUID.fromString(tokens.userId).toString() == tokens.userId)
        require(tokens.accessToken.isNotBlank() && !tokens.refreshToken.isNullOrBlank())
        java.time.Instant.parse(tokens.expiresAt)
        check(prefs.edit()
            .putString(KEY_ACCESS_TOKEN, encrypt(tokens.accessToken))
            .putString(KEY_ACCESS_EXPIRES, encrypt(tokens.expiresAt))
            .putString(KEY_USER_ID, encrypt(tokens.userId))
            .putString(KEY_REFRESH_TOKEN, tokens.refreshToken?.let(::encrypt))
            .putString(KEY_ORIGIN, encrypt(tokens.origin))
            .commit())
    }

    fun loadAuthTokens(): StoredAuthTokens? = synchronized(lock) {
        val access = getDecryptedString(KEY_ACCESS_TOKEN) ?: return null
        val expires = getDecryptedString(KEY_ACCESS_EXPIRES) ?: return null
        val userId = getDecryptedString(KEY_USER_ID) ?: return null
        val refresh = getDecryptedString(KEY_REFRESH_TOKEN) ?: return null
        return StoredAuthTokens(
            accessToken = access,
            expiresAt = expires,
            userId = userId,
            refreshToken = refresh,
            origin = getDecryptedString(KEY_ORIGIN) ?: return null,
        )
    }

    fun clearAuthTokens() = synchronized(lock) {
        check(prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_ACCESS_EXPIRES)
            .remove(KEY_ORIGIN)
            .remove(KEY_USER_ID)
            .remove(KEY_REFRESH_TOKEN)
            .commit())
    }

    fun invalidateRegistration(expected: StoredAuthTokens) = synchronized(lock) {
        if (loadAuthTokens() == expected) setDeviceRegistered(false)
    }

    fun setDeviceRegistered(registered: Boolean) = synchronized(lock) {
        check(prefs.edit().putBoolean(profile(loadAuthTokens()) + KEY_DEVICE_REGISTERED, registered).commit())
    }

    // Persist the challenge ID binding before sending completion. A lost response
    // can then be reconciled through the authenticated device list on next login.
    fun stageRegistration(serverDeviceId: String, session: StoredAuthTokens) = synchronized(lock) {
        check(loadAuthTokens() == session && !isDeviceRegistered())
        require(UUID.fromString(serverDeviceId).toString() == serverDeviceId)
        check(prefs.edit().putString(profile(session) + KEY_DEVICE_ID, encrypt(serverDeviceId)).commit())
    }

    fun completeRegistration(serverDeviceId: String, session: StoredAuthTokens) = synchronized(lock) {
        check(loadAuthTokens() == session)
        val prefix = profile(session)
        require(UUID.fromString(serverDeviceId).toString() == serverDeviceId)
        require(serverDeviceId.isNotBlank()) { "Server device ID must not be blank." }
        check(prefs.edit().putString(prefix + KEY_DEVICE_ID, encrypt(serverDeviceId.lowercase()))
            .putBoolean(prefix + KEY_DEVICE_REGISTERED, true).commit())
    }

    fun isDeviceRegistered(): Boolean = synchronized(lock) {
        val session = loadAuthTokens() ?: return false
        prefs.all[profile(session) + KEY_DEVICE_REGISTERED] == true
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEYSTORE_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val encoded = "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(ciphertext, Base64.NO_WRAP)}"
        return encoded
    }

    private fun getDecryptedString(prefKey: String): String? {
        val raw = prefs.all[prefKey] as? String ?: return null
        return try {
            val parts = raw.split(':')
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null // Fail closed — never return raw ciphertext or silently downgrade
        }
    }

    companion object {
        private val lock = Any()
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "memento_device_master_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "memento_secure_store_v2"

        private const val KEY_DEVICE_ID = "enc_device_id"
        private const val KEY_KEY_ID = "enc_key_id"
        private const val KEY_PRIVATE_SEED = "enc_ed25519_seed"
        private const val KEY_ORIGIN = "enc_server_origin"
        private const val KEY_ACCESS_TOKEN = "enc_access_token"
        private const val KEY_ACCESS_EXPIRES = "enc_access_expires"
        private const val KEY_USER_ID = "enc_user_id"
        private const val KEY_REFRESH_TOKEN = "enc_refresh_token"
        private const val KEY_DEVICE_REGISTERED = "device_registered"
    }
}
