package com.memento.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PreferencesModelTest {
    @Test
    fun releaseOriginRequiresHttpsAndAnOriginOnlyUrl() {
        assertEquals("https://example.test", validatedBackendOrigin("https://EXAMPLE.test:443/", false))
        for (invalid in listOf("https://example.test/path/..", "https://@example.test", "https:example.test", "http://10.0.2.2:3001", "https://user:pass@example.test",
            "https://example.test/api", "https://example.test?key=1", "https://example.test/#fragment")) {
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                validatedBackendOrigin(invalid, false)
            }
        }
        assertEquals("http://10.0.2.2:3001", validatedBackendOrigin("http://10.0.2.2:3001", true))
    }

    @Test
    fun storageIsStableAcrossRestartsAndDistinctAcrossOwners() {
        val user = "144c87eb-a87d-40cb-b1a5-32a8cb934561"
        val device = "86181237-ef4e-4f41-a42f-dc634e5aea53"
        val origin = "https://example.test"
        val file = storageFile(user, origin, device)
        assertEquals(file, storageFile(user, origin, device))
        assertFalse(file.contains(user) || file.contains(device) || file.contains("example"))
        assertEquals(4, setOf(file, storageFile(device, origin, device),
            storageFile(user, "https://other.test", device), storageFile(user, origin, user)).size)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            storageFile("", origin, device)
        }
    }

    @Test
    fun themeModeRoundTripsWireNameSafely() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromWire("SYSTEM"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromWire("LIGHT"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromWire("DARK"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromWire("UNKNOWN"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromWire(null))
    }

    @Test
    fun defaultPreferencesUseSafeEmulatorLoopback() {
        val prefs = AppPreferences()
        assertEquals(ThemeMode.SYSTEM, prefs.themeMode)
        assertFalse(prefs.reducedMotionOverride)
        assertFalse(prefs.privacyBlurThumbnails)
        assertFalse(prefs.introCompleted)
        assertEquals("http://10.0.2.2:3001", prefs.backendBaseUrl)
    }
}
