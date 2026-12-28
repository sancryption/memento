package com.memento.app.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.memento.app.R

/**
 * Approved Memento v2.0.0 typography (100% locally bundled SIL OFL-1.1 resources; zero CDN requests).
 * - Heading / Display: Figtree (500, 600, 700)
 * - Body / Metadata: Atkinson Hyperlegible Next (400, 500, 600, 700) with tabular numerals
 * - Technical Mono: system monospace strictly for Ed25519 fingerprints, IDs, or raw UTC strings
 * License notices live under `assets/licenses/fonts/`.
 */
object MementoFonts {
    val Heading = FontFamily(
        Font(R.font.figtree_medium, FontWeight.Medium),
        Font(R.font.figtree_semibold, FontWeight.SemiBold),
        Font(R.font.figtree_bold, FontWeight.Bold),
    )

    val Body = FontFamily(
        Font(R.font.atkinson_hyperlegible_next_regular, FontWeight.Normal),
        Font(R.font.atkinson_hyperlegible_next_medium, FontWeight.Medium),
        Font(R.font.atkinson_hyperlegible_next_semibold, FontWeight.SemiBold),
        Font(R.font.atkinson_hyperlegible_next_bold, FontWeight.Bold),
    )

    val TechnicalMono = FontFamily.Monospace
}

object MementoType {
    val openingWordmark = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.025).em,
    )

    val openingTagline = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.Medium,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
    )

    val brandWordmark = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.02).em,
    )

    val screenTitle = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.016).em,
    )

    val stateTitle = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 25.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.016).em,
    )

    val sheetTitle = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.016).em,
    )

    val heroCount = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = "tnum",
    )

    val calendarMonth = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 17.5.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.015).em,
    )

    val sectionTitle = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.5.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.015).em,
    )

    val moduleLabel = TextStyle(
        fontFamily = MementoFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.01).em,
    )

    val rowTitle = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.005).em,
        fontFeatureSettings = "tnum",
    )

    val bodyBase = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.5.sp,
        fontFeatureSettings = "tnum",
    )

    val bodySecondary = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        fontFeatureSettings = "tnum",
    )

    val button = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 17.sp,
        letterSpacing = (-0.005).em,
        fontFeatureSettings = "tnum",
    )

    val metadata = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontFeatureSettings = "tnum",
    )

    val metadataStrong = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontFeatureSettings = "tnum",
    )

    val metadataSmall = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    )

    val technicalMono = TextStyle(
        fontFamily = MementoFonts.TechnicalMono,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    )

    val navLabel = TextStyle(
        fontFamily = MementoFonts.Body,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 12.sp,
    )
}
