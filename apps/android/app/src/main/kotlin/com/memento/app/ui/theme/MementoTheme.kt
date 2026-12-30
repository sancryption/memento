package com.memento.app.ui.theme

import android.animation.ValueAnimator
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.memento.data.ThemeMode

val LocalMementoColors = staticCompositionLocalOf { WarmPaperColors }
val LocalReducedMotion = staticCompositionLocalOf { false }

object MementoTheme {
    // Shared palette access for Compose and native windows outside composition.
    fun palette(isDark: Boolean): MementoColorPalette =
        if (isDark) QuietObsidianColors else WarmPaperColors

    val colors: MementoColorPalette
        @Composable get() = LocalMementoColors.current

    val reducedMotion: Boolean
        @Composable get() = LocalReducedMotion.current
}

@Composable
fun MementoTheme(
    themeMode: ThemeMode,
    reducedMotionOverride: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = MementoTheme.palette(useDark)
    val systemAnimatorsEnabled = runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    val effectiveReducedMotion = reducedMotionOverride || !systemAnimatorsEnabled

    val m3Scheme = if (useDark) {
        darkColorScheme(
            primary = palette.ink,
            onPrimary = palette.inkInverse,
            secondary = palette.accent,
            onSecondary = palette.accentInk,
            background = palette.canvas,
            onBackground = palette.ink,
            surface = palette.module,
            onSurface = palette.ink,
            surfaceVariant = palette.moduleSoft,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.ruleStrong,
            outlineVariant = palette.rule,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.ink,
            onPrimary = palette.inkInverse,
            secondary = palette.accent,
            onSecondary = palette.accentInk,
            background = palette.canvas,
            onBackground = palette.ink,
            surface = palette.module,
            onSurface = palette.ink,
            surfaceVariant = palette.moduleSoft,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.ruleStrong,
            outlineVariant = palette.rule,
            error = palette.danger,
        )
    }

    val m3Typography = Typography(
        displayLarge = MementoType.screenTitle,
        headlineLarge = MementoType.screenTitle,
        headlineMedium = MementoType.sheetTitle,
        titleMedium = MementoType.sectionTitle,
        // Match sp units on interpolated Material text field labels to avoid unit-mismatch crashes.
        bodyLarge = MementoType.bodyBase.copy(letterSpacing = MementoType.bodyBase.fontSize * 0f),
        bodyMedium = MementoType.bodyBase,
        labelLarge = MementoType.button,
        labelMedium = MementoType.metadata,
        labelSmall = MementoType.metadataSmall,
    )

    CompositionLocalProvider(
        LocalMementoColors provides palette,
        LocalReducedMotion provides effectiveReducedMotion,
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = m3Typography,
            content = content,
        )
    }
}
