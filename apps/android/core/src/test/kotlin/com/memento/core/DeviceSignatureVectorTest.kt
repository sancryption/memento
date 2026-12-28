package com.memento.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

/**
 * Verifies exact wire compatibility with `packages/test-fixtures/device-sync/device-signature-v1.json`.
 */
class DeviceSignatureVectorTest {
    @Test
    fun matchesSharedCrossPlatformRequestVector() {
        val body = "{ \"label\": \"café\", \"enabled\": true }\n".toByteArray(StandardCharsets.UTF_8)
        val expectedSha256 = "f42bc0e82e5f532eaad47ba559018305d9bb88e00ba3bd4c9429ad7a2cf8f9bc"
        val expectedCanonical = "memento-device-signature-v1\n" +
            "POST\n" +
            "/v1/devices/a%2Fb\n" +
            "a=one%20two&z=%C3%A9\n" +
            "10000000-0000-4000-8000-000000000001\n" +
            "vector-key-1\n" +
            "1800000000123\n" +
            "ERERERERERERERERERERERERERERERERERERERERERE\n" +
            expectedSha256
        val publicKey = "_o-Nu8_GyuLyM3Chb2EctsCHokUM_51tpPY4CN2qFto"
        val signature = "hV-Cpa63128L_b3jmeIi9Z3qFV6KVVPfxhpSCGz3SqRpndIx0e-CiZwJMO4wQmO-bMKa0vDVNOjC3JbPM6iNBg"

        assertEquals(expectedSha256, DeviceSignatureProtocol.sha256Hex(body))

        val canonical = DeviceSignatureProtocol.canonicalRequest(
            method = "post",
            target = "/v1/devices/a%2Fb?z=%C3%A9&a=one%20two",
            body = body,
            deviceId = "10000000-0000-4000-8000-000000000001",
            keyId = "vector-key-1",
            timestamp = "1800000000123",
            nonce = "ERERERERERERERERERERERERERERERERERERERERERE",
        )
        assertEquals(expectedCanonical, String(canonical, StandardCharsets.UTF_8))
        assertTrue(DeviceSignatureProtocol.verifyEd25519(publicKey, canonical, signature))

        val tampered = canonical.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertFalse(DeviceSignatureProtocol.verifyEd25519(publicKey, tampered, signature))
    }

    @Test
    fun generatesAndVerifiesFreshKeyPairAndRegistrationProof() {
        val kp = DeviceSignatureProtocol.generateKeyPair()
        val proof = DeviceSignatureProtocol.registrationProof(
            userId = "00000000-0000-4000-8000-000000000001",
            deviceId = "10000000-0000-4000-8000-000000000002",
            keyId = "and-test-key",
            publicKey = kp.publicKeyBase64Url,
            expiresAt = "2026-12-25T12:05:00.000Z",
            nonce = DeviceSignatureProtocol.generateNonce(),
        )
        val sig = DeviceSignatureProtocol.signEd25519(kp.seed, proof)
        assertTrue(DeviceSignatureProtocol.verifyEd25519(kp.publicKeyBase64Url, proof, sig))
        assertEquals(86, sig.length)
        assertEquals(43, kp.publicKeyBase64Url.length)
    }

    @Test
    fun featureFlagsRemainFailClosedInPhase7() {
        assertFalse(MementoFeatureFlags.VAULT_ENABLED)
        assertFalse(MementoFeatureFlags.REMOTE_CLEANUP_COMMANDS_ENABLED)
        assertFalse(MementoFeatureFlags.EXPERIMENTAL_HEURISTICS_ENABLED)
        assertFalse(MementoFeatureFlags.ANDROID_CLEANUP_ENABLED)
    }
}
