package com.scanni.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.scanni.app.R

/** Titles, section headings, camera status, counters. */
private val Kufam = FontFamily(Font(R.font.kufam_bold, FontWeight.Bold))

/** Everything else, including the user's own document names. */
private val Readex = FontFamily(
    Font(R.font.readex_pro_regular, FontWeight.Normal),
    Font(R.font.readex_pro_semibold, FontWeight.SemiBold),
)

private fun style(family: FontFamily, weight: FontWeight, size: Int, line: Int) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    // No tracking anywhere: it pulls joined Arabic letters apart.
    letterSpacing = 0.sp,
    // Kufam: switch off a decorative Arabic substitution, keep digits equal width.
    fontFeatureSettings = if (family === Kufam) "'calt' 0, 'tnum'" else null,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

private fun title(size: Int, line: Int) = style(Kufam, FontWeight.Bold, size, line)
private fun body(size: Int, line: Int) = style(Readex, FontWeight.Normal, size, line)
private fun label(size: Int, line: Int) = style(Readex, FontWeight.SemiBold, size, line)

val ScanniTypography = Typography(
    displayLarge = title(28, 36),
    displayMedium = title(28, 36),
    displaySmall = title(28, 36),
    headlineLarge = title(28, 36),
    headlineMedium = title(24, 32),
    headlineSmall = title(20, 28),
    titleLarge = title(18, 24),
    titleMedium = title(16, 24),
    titleSmall = title(13, 18),
    bodyLarge = body(16, 24),
    bodyMedium = body(14, 22),
    bodySmall = body(13, 18),
    labelLarge = label(16, 20),
    labelMedium = label(14, 20),
    labelSmall = label(13, 18),
)
