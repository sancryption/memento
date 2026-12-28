package com.memento.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.memento.domain.PermissionAccessLevel

data class MediaPermissionSnapshot(
    val accessLevel: PermissionAccessLevel,
    val hasImages: Boolean,
    val hasVideos: Boolean,
    val hasSelectedVisualMedia: Boolean,
    val sdkInt: Int,
) {
    val canQueryImages: Boolean get() = hasImages || hasSelectedVisualMedia
    val canQueryVideos: Boolean get() = hasVideos || hasSelectedVisualMedia
    val statusTitle: String
        get() = when (accessLevel) {
            PermissionAccessLevel.FULL_ACCESS -> "Full photo & video access"
            PermissionAccessLevel.SELECTED_MEDIA_ONLY -> "Selected media only"
            PermissionAccessLevel.DENIED -> "Media access not granted"
            PermissionAccessLevel.TEMPORARILY_UNAVAILABLE -> "Media access temporarily unavailable"
        }

    val statusDescription: String
        get() = when (accessLevel) {
            PermissionAccessLevel.FULL_ACCESS ->
                "Memento reads local metadata only. No photos or videos leave this device."
            PermissionAccessLevel.SELECTED_MEDIA_ONLY ->
                "Android 14+ selected-access mode is active. Memento can only observe items you explicitly selected."
            PermissionAccessLevel.DENIED ->
                "Grant photo and video access (or choose selected items) to discover local media. Memento stays usable without access."
            PermissionAccessLevel.TEMPORARILY_UNAVAILABLE ->
                "Storage or MediaStore access is currently unavailable. Existing local metadata is preserved."
        }
}

object MediaPermissionInspector {
    /**
     * Pure classification helper so API 33 vs API 34+ rules can be unit-tested on JVM.
     */
    fun classify(
        sdkInt: Int,
        imagesGranted: Boolean,
        videosGranted: Boolean,
        userSelectedGranted: Boolean,
        storageAvailable: Boolean = true,
    ): MediaPermissionSnapshot {
        val effectiveSelected = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && userSelectedGranted
        val level = when {
            !storageAvailable -> PermissionAccessLevel.TEMPORARILY_UNAVAILABLE
            imagesGranted && videosGranted -> PermissionAccessLevel.FULL_ACCESS
            imagesGranted || videosGranted || effectiveSelected -> PermissionAccessLevel.SELECTED_MEDIA_ONLY
            else -> PermissionAccessLevel.DENIED
        }
        return MediaPermissionSnapshot(
            accessLevel = level,
            hasImages = imagesGranted,
            hasVideos = videosGranted,
            hasSelectedVisualMedia = effectiveSelected,
            sdkInt = sdkInt,
        )
    }

    fun inspect(context: Context): MediaPermissionSnapshot {
        val sdkInt = Build.VERSION.SDK_INT
        val imagesGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_IMAGES,
        ) == PackageManager.PERMISSION_GRANTED
        val videosGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_VIDEO,
        ) == PackageManager.PERMISSION_GRANTED
        val userSelectedGranted = if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }
        return classify(
            sdkInt = sdkInt,
            imagesGranted = imagesGranted,
            videosGranted = videosGranted,
            userSelectedGranted = userSelectedGranted,
        )
    }

    /**
     * Exact runtime permission array appropriate for the running Android API level.
     * Never requests MANAGE_EXTERNAL_STORAGE.
     */
    fun requiredPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        return if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
        } else {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            )
        }
    }
}
