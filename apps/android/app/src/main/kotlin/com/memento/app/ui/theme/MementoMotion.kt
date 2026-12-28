package com.memento.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

/**
 * Authoritative motion timings and cubic-bezier curves synchronized with
 * `docs/design/DESIGN.md` v2.0.0 §7 and `docs/design/motion-tokens.json` v2.0.0.
 */
object MementoMotion {
    const val TOTAL_OPENING_CHOREOGRAPHY_MS = 1760
    const val OPENING_EXIT_CURTAIN_MS = 620

    const val LOGO_PRIMARY_DELAY_MS = 0
    const val LOGO_PRIMARY_DURATION_MS = 1050
    const val LOGO_SECONDARY_DELAY_MS = 360
    const val LOGO_SECONDARY_DURATION_MS = 850
    const val LOGO_DOT_DELAY_MS = 800
    const val LOGO_DOT_DURATION_MS = 420
    const val TAGLINE_DELAY_MS = 500
    const val TAGLINE_DURATION_MS = 680
    const val WORDMARK_DELAY_MS = 640
    const val WORDMARK_DURATION_MS = 800
    const val BLOB_DELAY_MS = 0
    const val BLOB_DURATION_MS = 1300
    const val WAVE_DELAY_MS = 280
    const val WAVE_DURATION_MS = 960
    const val HAIRLINE_RULE_DELAY_MS = 920
    const val HAIRLINE_RULE_DURATION_MS = 660
    const val SUBTITLE_DELAY_MS = 1120
    const val SUBTITLE_DURATION_MS = 460
    const val ENTER_BUTTON_DELAY_MS = 1280
    const val ENTER_BUTTON_DURATION_MS = 480

    const val PRESS_MS = 140
    const val TAB_MS = 160
    const val TOGGLE_THUMB_MS = 180
    const val THEME_SWITCH_MS = 200
    const val SHEET_ENTER_MS = 240
    const val SHEET_EXIT_MS = 180
    const val DIALOG_ENTER_MS = 220

    val Editorial = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val UiStandard = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)
    val Exit = CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f)
}
