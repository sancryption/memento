package com.memento.media

import com.memento.domain.MediaType
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Builds stable local identity tokens from MediaStore coordinates rather than display name or raw path.
 * Duplicate display names in the same or different folders always produce distinct identities.
 */
object MediaIdentityBuilder {
    fun buildToken(
        volumeName: String,
        mediaStoreId: Long,
        mediaType: MediaType,
        dateAddedSeconds: Long,
        providerVersion: String,
        generationAdded: Long,
    ): String {
        val canonical = "android-mediastore-v2|$volumeName|$mediaType|$mediaStoreId|$dateAddedSeconds|$generationAdded|$providerVersion"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(StandardCharsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

}
