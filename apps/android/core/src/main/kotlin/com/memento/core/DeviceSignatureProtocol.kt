package com.memento.core

import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Canonical implementation of `memento-device-signature-v1` matching
 * `packages/contracts/events/device-signature-v1.json` and `services/devices/src/protocol.ts`.
 *
 * Uses BouncyCastle lightweight Ed25519 primitives directly so there is no collision with
 * Android's stripped platform `BC` provider and behavior is identical across API 33+ and JVM tests.
 */
object DeviceSignatureProtocol {
    const val PROTOCOL_ID = "memento-device-signature-v1"
    const val REGISTRATION_DOMAIN = "memento-device-registration-v1"
    const val SEPARATOR = "\n"
    const val PUBLIC_KEY_BYTES = 32
    const val PRIVATE_KEY_SEED_BYTES = 32
    const val SIGNATURE_BYTES = 64
    const val NONCE_BYTES = 32
    const val CLOCK_SKEW_MS = 300_000L

    private val urlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val urlDecoder = Base64.getUrlDecoder()
    private val secureRandom = SecureRandom()

    data class KeyPairMaterial(
        val seed: ByteArray,
        val publicKeyBytes: ByteArray,
    ) {
        val publicKeyBase64Url: String get() = encodeBase64Url(publicKeyBytes)
    }

    data class SignedRequestHeaders(
        val deviceId: String,
        val keyId: String,
        val timestamp: String,
        val nonce: String,
        val signature: String,
    )

    fun generateKeyPair(): KeyPairMaterial {
        val seed = ByteArray(PRIVATE_KEY_SEED_BYTES)
        secureRandom.nextBytes(seed)
        return keyPairFromSeed(seed)
    }

    fun keyPairFromSeed(seed: ByteArray): KeyPairMaterial {
        require(seed.size == PRIVATE_KEY_SEED_BYTES) { "Ed25519 seed must be $PRIVATE_KEY_SEED_BYTES bytes." }
        val privateKey = Ed25519PrivateKeyParameters(seed, 0)
        val publicKey = privateKey.generatePublicKey()
        return KeyPairMaterial(
            seed = seed.copyOf(),
            publicKeyBytes = publicKey.encoded,
        )
    }

    fun generateNonce(): String {
        val bytes = ByteArray(NONCE_BYTES)
        secureRandom.nextBytes(bytes)
        return encodeBase64Url(bytes)
    }

    fun encodeBase64Url(bytes: ByteArray): String = urlEncoder.encodeToString(bytes)

    fun decodeBase64Url(encoded: String, expectedSize: Int): ByteArray {
        val decoded = urlDecoder.decode(encoded)
        require(decoded.size == expectedSize && encodeBase64Url(decoded) == encoded) {
            "Invalid unpadded base64url encoding or byte length."
        }
        return decoded
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val chars = CharArray(digest.size * 2)
        val hex = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    fun canonicalRequest(
        method: String,
        target: String,
        body: ByteArray,
        deviceId: String,
        keyId: String,
        timestamp: String,
        nonce: String,
    ): ByteArray {
        val qIndex = target.indexOf('?')
        val path = if (qIndex >= 0) target.substring(0, qIndex) else target
        val rawQuery = if (qIndex >= 0) target.substring(qIndex + 1) else ""

        require(path.startsWith('/')) { "Request target path must start with '/'." }
        require(!target.contains('#') && !target.contains('\\')) { "Invalid request target characters." }

        val pairs = mutableListOf<Pair<String, String>>()
        val seenNames = mutableSetOf<String>()
        if (rawQuery.isNotEmpty()) {
            for (part in rawQuery.split('&')) {
                val eq = part.indexOf('=')
                require(eq >= 1) { "Query parameter must contain '=' separator." }
                val name = part.substring(0, eq)
                val value = part.substring(eq + 1)
                val decodedName = URLDecoder.decode(name.replace("+", " "), StandardCharsets.UTF_8.name())
                require(seenNames.add(decodedName)) { "Duplicate query parameter name." }
                pairs.add(name to value)
            }
            pairs.sortWith(compareBy({ it.first }, { it.second }))
        }
        val sortedQuery = pairs.joinToString("&") { "${it.first}=${it.second}" }
        val upperMethod = method.uppercase()
        val bodyHash = sha256Hex(body)
        val fields = listOf(PROTOCOL_ID, upperMethod, path, sortedQuery, deviceId, keyId, timestamp, nonce, bodyHash)
        require(fields.none { it.contains('\r') || it.contains('\n') }) { "Canonical field contains newline." }
        return fields.joinToString(SEPARATOR).toByteArray(StandardCharsets.UTF_8)
    }

    fun registrationProof(
        userId: String,
        deviceId: String,
        keyId: String,
        publicKey: String,
        expiresAt: String,
        nonce: String,
    ): ByteArray = listOf(
        REGISTRATION_DOMAIN,
        userId,
        deviceId,
        keyId,
        publicKey,
        expiresAt,
        nonce,
    ).joinToString(SEPARATOR).toByteArray(StandardCharsets.UTF_8)

    fun signEd25519(seed: ByteArray, message: ByteArray): String {
        val privateKey = Ed25519PrivateKeyParameters(seed, 0)
        val signer = Ed25519Signer()
        signer.init(true, privateKey)
        signer.update(message, 0, message.size)
        return encodeBase64Url(signer.generateSignature())
    }

    fun verifyEd25519(publicKeyBase64Url: String, message: ByteArray, signatureBase64Url: String): Boolean {
        return try {
            val publicKeyBytes = decodeBase64Url(publicKeyBase64Url, PUBLIC_KEY_BYTES)
            val signatureBytes = decodeBase64Url(signatureBase64Url, SIGNATURE_BYTES)
            val verifier = Ed25519Signer()
            verifier.init(false, Ed25519PublicKeyParameters(publicKeyBytes, 0))
            verifier.update(message, 0, message.size)
            verifier.verifySignature(signatureBytes)
        } catch (_: Exception) {
            false
        }
    }

    fun signRequest(
        seed: ByteArray,
        method: String,
        target: String,
        body: ByteArray,
        deviceId: String,
        keyId: String,
        timestampMs: Long = System.currentTimeMillis(),
        nonce: String = generateNonce(),
    ): SignedRequestHeaders {
        val ts = timestampMs.toString()
        val canonical = canonicalRequest(method, target, body, deviceId, keyId, ts, nonce)
        val signature = signEd25519(seed, canonical)
        return SignedRequestHeaders(
            deviceId = deviceId,
            keyId = keyId,
            timestamp = ts,
            nonce = nonce,
            signature = signature,
        )
    }

    /**
     * Returns a short stable public-key fingerprint for display in the Devices screen.
     */
    fun shortFingerprint(publicKeyBase64Url: String): String {
        val hash = sha256Hex(publicKeyBase64Url.toByteArray(StandardCharsets.UTF_8))
        return hash.take(16).chunked(4).joinToString(":")
    }
}
