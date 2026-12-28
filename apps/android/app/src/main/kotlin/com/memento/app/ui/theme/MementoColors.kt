package com.memento.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Authoritative Memento v2.0.0 palette synchronized with `docs/design/DESIGN.md`
 * and `docs/design/design-tokens.json`.
 *
 * 60 / 30 / 10 strategy:
 * - 60% warm off-white canvas (#F6F5EF) / graphite dark ground (#141412)
 * - 30% soft warm-greige modules (#E4E3DB / #21211E) & charcoal structure (#191917 / #222220)
 * - 10% warm yellow accent (#F0CD26 / #F2D540)
 *
 * All core text pairings meet or exceed WCAG 2.2 AA (4.5:1+); disabled fills meet 4.55:1+.
 * Exported names `WarmPaperColors` and `QuietObsidianColors` are preserved for existing
 * instrumentation test compatibility.
 */
@Immutable
data class MementoColorPalette(
    val isDark: Boolean,
    val name: String,
    val canvas: Color,
    val module: Color,
    val moduleSoft: Color,
    val modulePressed: Color,
    val controlSubtle: Color,
    val highlightSpot: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkMetadata: Color,
    val inkQuiet: Color,
    val inkDisabled: Color,
    val disabledFill: Color,
    val inkInverse: Color,
    val chromeDark: Color,
    val chromeDarkInk: Color,
    val chromeDarkMuted: Color,
    val rule: Color,
    val ruleStrong: Color,
    val scrim: Color,
    // Controlled warm yellow accent (~10% max)
    val accent: Color,
    val accentHover: Color,
    val accentDot: Color,
    val accentOnDark: Color,
    val accentInk: Color,
    // Distinct semantic lifecycle & safety colors (always paired with icon/shape + text)
    val reviewWarning: Color,
    val reviewWarningTint: Color,
    val reviewWarningOnAccent: Color,
    val danger: Color,
    val dangerTint: Color,
    val success: Color,
    val successTint: Color,
    val protectedColor: Color,
    val pending: Color,
    val unavailable: Color,
    val previewStageBg: Color,
    val navReviewDot: Color,
) {
    // Compatibility aliases so existing helpers stay concise
    val surface: Color get() = module
    val surfaceAlt: Color get() = moduleSoft
    val inkMuted: Color get() = inkQuiet
    val inkInverseMuted: Color get() = chromeDarkMuted
    val semanticAttention: Color get() = reviewWarning
    val semanticWarning: Color get() = reviewWarning
    val semanticDanger: Color get() = danger
    val semanticSuccess: Color get() = success
    val semanticProtected: Color get() = protectedColor
    val semanticMuted: Color get() = pending
}

val WarmPaperColors = MementoColorPalette(
    isDark = false,
    name = "Warm Off-White",
    canvas = Color(0xFFF6F5EF),
    module = Color(0xFFE4E3DB),
    moduleSoft = Color(0xFFECEBE4),
    modulePressed = Color(0xFFD9D7CE),
    controlSubtle = Color(0xFFF6F5EF),
    highlightSpot = Color(0xFFFBFAF6),
    ink = Color(0xFF191917),
    inkSecondary = Color(0xFF4B4A44),
    inkMetadata = Color(0xFF53514A),
    inkQuiet = Color(0xFF5D5B53),
    inkDisabled = Color(0xFF605E56),
    disabledFill = Color(0xFFDAD8CF),
    inkInverse = Color(0xFFF6F5EF),
    chromeDark = Color(0xFF222220),
    chromeDarkInk = Color(0xFFF6F5EF),
    chromeDarkMuted = Color(0xFFBDBBB2),
    rule = Color(0x17191917),       // rgba(25, 25, 23, 0.09)
    ruleStrong = Color(0x33191917), // rgba(25, 25, 23, 0.20)
    scrim = Color(0x7A191917),      // rgba(25, 25, 23, 0.48)
    accent = Color(0xFFF0CD26),
    accentHover = Color(0xFFE4C118),
    accentDot = Color(0xFFC9A600),
    accentOnDark = Color(0xFFF2D540),
    accentInk = Color(0xFF191917),
    reviewWarning = Color(0xFFA32E1C),
    reviewWarningTint = Color(0xFFEADDD7),
    reviewWarningOnAccent = Color(0xFF7A1E10),
    danger = Color(0xFF8F2D27),
    dangerTint = Color(0xFFEBE1DE),
    success = Color(0xFF1E5B3A),
    successTint = Color(0xFFDCE4DC),
    protectedColor = Color(0xFF2B4452),
    pending = Color(0xFF494B50),
    unavailable = Color(0xFF5A5851),
    previewStageBg = Color(0xFF1B1B19),
    navReviewDot = Color(0xFFF28D7D),
)

val QuietObsidianColors = MementoColorPalette(
    isDark = true,
    name = "Graphite Dark",
    canvas = Color(0xFF141412),
    module = Color(0xFF21211E),
    moduleSoft = Color(0xFF1B1B18),
    modulePressed = Color(0xFF2C2C28),
    controlSubtle = Color(0xFF2D2D29),
    highlightSpot = Color(0xFF292925),
    ink = Color(0xFFF1F0EA),
    inkSecondary = Color(0xFFC4C2B9),
    inkMetadata = Color(0xFFABA89E),
    inkQuiet = Color(0xFF9A978D),
    inkDisabled = Color(0xFF959288),
    disabledFill = Color(0xFF2A2A26),
    inkInverse = Color(0xFF141412),
    chromeDark = Color(0xFF0D0D0C),
    chromeDarkInk = Color(0xFFF1F0EA),
    chromeDarkMuted = Color(0xFFB8B5AC),
    rule = Color(0x1AF1F0EA),       // rgba(241, 240, 234, 0.10)
    ruleStrong = Color(0x38F1F0EA), // rgba(241, 240, 234, 0.22)
    scrim = Color(0xAD000000),      // rgba(0, 0, 0, 0.68)
    accent = Color(0xFFF2D540),
    accentHover = Color(0xFFE6C934),
    accentDot = Color(0xFFF2D540),
    accentOnDark = Color(0xFFF2D540),
    accentInk = Color(0xFF191917),
    reviewWarning = Color(0xFFF28D7D),
    reviewWarningTint = Color(0xFF2E211E),
    reviewWarningOnAccent = Color(0xFF7A1E10),
    danger = Color(0xFFEA9A93),
    dangerTint = Color(0xFF2D2120),
    success = Color(0xFF88D4A8),
    successTint = Color(0xFF1B2720),
    protectedColor = Color(0xFFAEC6D4),
    pending = Color(0xFFC1C4CC),
    unavailable = Color(0xFF9E9B92),
    previewStageBg = Color(0xFF0F0F0D),
    navReviewDot = Color(0xFFF28D7D),
)
