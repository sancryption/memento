package com.memento.data

import okhttp3.HttpUrl.Companion.toHttpUrl

fun validatedBackendOrigin(input: String, debug: Boolean): String {
    val raw = input.trim()
    val uri = runCatching { java.net.URI(raw) }.getOrNull()
    require(uri != null && uri.rawAuthority != null && uri.rawUserInfo == null &&
        uri.rawPath in setOf("", "/") && !uri.rawAuthority.endsWith(":")) { "Invalid server origin." }
    val url = raw.toHttpUrl()
    require(url.username.isEmpty() && url.password.isEmpty() && url.encodedPath == "/" &&
        url.query == null && url.fragment == null) { "Enter a server origin without credentials, path, query or fragment." }
    require(url.isHttps || debug && url.host in setOf("10.0.2.2", "127.0.0.1", "localhost", "::1")) {
        "The server must use HTTPS."
    }
    return url.toString().removeSuffix("/")
}

enum class ThemeMode(val wireName: String, val label: String) {
    SYSTEM("SYSTEM", "System"),
    LIGHT("LIGHT", "Warm Paper"),
    DARK("DARK", "Quiet Obsidian"),
    ;

    companion object {
        fun fromWire(value: String?): ThemeMode = entries.firstOrNull { it.wireName == value } ?: SYSTEM
    }
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val reducedMotionOverride: Boolean = false,
    val privacyBlurThumbnails: Boolean = false,
    val decisionTimezone: String = java.time.ZoneId.systemDefault().id,
    val introCompleted: Boolean = false,
    // Android emulator reaches host machine loopback at 10.0.2.2; physical devices can use adb reverse + 127.0.0.1
    val backendBaseUrl: String = if (BuildConfig.DEBUG) "http://10.0.2.2:3001" else "",
)

internal fun storageFile(userId: String, origin: String, deviceId: String): String {
    for (id in listOf(userId, deviceId)) require(java.util.UUID.fromString(id).toString() == id)
    require(validatedBackendOrigin(origin, BuildConfig.DEBUG) == origin)
    val hash = java.security.MessageDigest.getInstance("SHA-256")
        .digest("$userId|$origin|$deviceId".toByteArray())
    return "memento_" + hash.joinToString("") { "%02x".format(it) } + ".db"
}
