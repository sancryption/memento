package com.memento.media

import com.memento.domain.MediaCandidate
import com.memento.domain.MediaType
import com.memento.domain.PermissionAccessLevel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLayerTests {
    @Test
    fun failClosedTrashAdapterAlwaysRefusesDeletion() = runTest {
        val adapter = FailClosedTrashAdapter()
        val result = adapter.requestTrash(listOf(MediaCandidate("tok-1", "test.png", 1024L)))
        assertFalse(result.succeeded)
        assertEquals("MEDIASTORE_TRASH_DISABLED_PHASE_7", result.failureCode)
    }

    @Test
    fun permissionClassifierHandlesApi33AndApi34SelectedAccess() {
        // API 33: both granted -> full access; none granted -> denied
        val api33Full = MediaPermissionInspector.classify(33, true, true, false)
        assertEquals(PermissionAccessLevel.FULL_ACCESS, api33Full.accessLevel)
        val api33Denied = MediaPermissionInspector.classify(33, false, false, false)
        assertEquals(PermissionAccessLevel.DENIED, api33Denied.accessLevel)

        // API 34+: user selected only -> selected media only
        val api34Selected = MediaPermissionInspector.classify(34, false, false, true)
        assertEquals(PermissionAccessLevel.SELECTED_MEDIA_ONLY, api34Selected.accessLevel)
        assertTrue(api34Selected.canQueryImages)
        assertTrue(api34Selected.canQueryVideos)

        // Storage unavailable takes precedence
        val unavailable = MediaPermissionInspector.classify(34, true, true, false, storageAvailable = false)
        assertEquals(PermissionAccessLevel.TEMPORARILY_UNAVAILABLE, unavailable.accessLevel)
    }

    @Test
    fun requiredPermissionsNeverIncludeManageExternalStorage() {
        val p33 = MediaPermissionInspector.requiredPermissions(33).toList()
        val p34 = MediaPermissionInspector.requiredPermissions(34).toList()
        assertFalse(p33.any { it.contains("MANAGE_EXTERNAL_STORAGE") })
        assertFalse(p34.any { it.contains("MANAGE_EXTERNAL_STORAGE") })
        assertEquals(2, p33.size)
        assertEquals(3, p34.size)
    }

    @Test
    fun mediaIdentityIsStableAndIndependentOfDisplayName() {
        val tok1 = MediaIdentityBuilder.buildToken("external_primary", 42L, MediaType.IMAGE, 1700000000L, "original", 9)
        val tok1Repeat = MediaIdentityBuilder.buildToken("external_primary", 42L, MediaType.IMAGE, 1700000000L, "original", 9)
        val tok2 = MediaIdentityBuilder.buildToken("external_primary", 43L, MediaType.IMAGE, 1700000000L, "original", 9)
        val tokOtherVol = MediaIdentityBuilder.buildToken("card_1234", 42L, MediaType.IMAGE, 1700000000L, "original", 9)

        assertEquals(tok1, tok1Repeat)
        assertNotEquals(tok1, tok2)
        assertNotEquals(tok1, tokOtherVol)
        assertNotEquals(tok1, MediaIdentityBuilder.buildToken("external_primary", 42L, MediaType.IMAGE, 1700000000L, "reset", 9))
        assertNotEquals(MediaIdentityBuilder.buildToken("external_primary", 42L, MediaType.IMAGE, 1700000000L, "same", 8), MediaIdentityBuilder.buildToken("external_primary", 42L, MediaType.IMAGE, 1700000000L, "same", 9))
    }
}
