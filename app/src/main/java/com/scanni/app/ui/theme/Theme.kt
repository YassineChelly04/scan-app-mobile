package com.scanni.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.scanni.app.domain.model.ThemeMode

/**
 * Scanni 2.0: print and stationery. Green cutting mat, coloured card folders,
 * white sheets, one magenta marker. `tertiary` always means "Scanni found this"
 * and is never used for buttons or selection. Full spec: docs/design/DESIGN.md.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF0B4A3D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB9DDD0),
    onPrimaryContainer = Color(0xFF06342B),
    secondary = Color(0xFF44524C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE2DF),
    onSecondaryContainer = Color(0xFF14211D),
    tertiary = Color(0xFFB8005F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFC9E0),
    onTertiaryContainer = Color(0xFF560030),
    error = Color(0xFFA3310F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFAD7CB),
    onErrorContainer = Color(0xFF4C1404),
    background = Color(0xFFE6EAE8),
    onBackground = Color(0xFF14211D),
    surface = Color(0xFFE6EAE8),
    onSurface = Color(0xFF14211D),
    surfaceVariant = Color(0xFFC6CFCB),
    onSurfaceVariant = Color(0xFF44524C),
    surfaceDim = Color(0xFFE6EAE8),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F4F3),
    surfaceContainer = Color(0xFFDCE2DF),
    surfaceContainerHigh = Color(0xFFD2D9D6),
    surfaceContainerHighest = Color(0xFFC6CFCB),
    surfaceTint = Color(0xFFE6EAE8),
    outline = Color(0xFF66756E),
    outlineVariant = Color(0xFFBAC4BF),
    inverseSurface = Color(0xFF14211D),
    inverseOnSurface = Color(0xFFE6EAE8),
    inversePrimary = Color(0xFF8ED3BC),
    scrim = Color(0xFF060E0B),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8ED3BC),
    onPrimary = Color(0xFF05332A),
    primaryContainer = Color(0xFF1B5A4B),
    onPrimaryContainer = Color(0xFFCDEBDF),
    secondary = Color(0xFFA8B7B0),
    onSecondary = Color(0xFF0F1614),
    secondaryContainer = Color(0xFF1D2824),
    onSecondaryContainer = Color(0xFFE3EAE7),
    tertiary = Color(0xFFFF7DB6),
    onTertiary = Color(0xFF4A0028),
    tertiaryContainer = Color(0xFF7D0046),
    onTertiaryContainer = Color(0xFFFFD0E4),
    error = Color(0xFFFFB49C),
    onError = Color(0xFF5A1A05),
    errorContainer = Color(0xFF7A2A10),
    onErrorContainer = Color(0xFFFFDBCF),
    background = Color(0xFF0F1614),
    onBackground = Color(0xFFE3EAE7),
    surface = Color(0xFF0F1614),
    onSurface = Color(0xFFE3EAE7),
    surfaceVariant = Color(0xFF313F39),
    onSurfaceVariant = Color(0xFFA8B7B0),
    surfaceDim = Color(0xFF0F1614),
    surfaceBright = Color(0xFF313F39),
    surfaceContainerLowest = Color(0xFF090E0C),
    surfaceContainerLow = Color(0xFF17201D),
    surfaceContainer = Color(0xFF1D2824),
    surfaceContainerHigh = Color(0xFF26332E),
    surfaceContainerHighest = Color(0xFF313F39),
    surfaceTint = Color(0xFF0F1614),
    outline = Color(0xFF7C8D85),
    outlineVariant = Color(0xFF34423C),
    inverseSurface = Color(0xFFE3EAE7),
    inverseOnSurface = Color(0xFF0F1614),
    inversePrimary = Color(0xFF0B4A3D),
    scrim = Color(0xFF060E0B),
)

/** Colours that stay the same whatever the theme or wallpaper. */
object ScanniColors {
    val headerAll = Color(0xFF0B4A3D)
    val tabAll = Color(0xFF2C6B5C)
    val cameraInk = Color(0xFF0E1412)
    val found = Color(0xFFFF2E93)

    /** Required under [found]: on light wood magenta alone barely differs in lightness. */
    val foundCasing = Color(0x990E1412)

    private val ink = Color(0xFF14211D)
    private val chalk = Color(0xFFF4F7F5)
    private val foldersLight = listOf(0xFFF2C230, 0xFF8EC5E8, 0xFFF0A3BE, 0xFFA5CF8B, 0xFFF29A5C, 0xFFB9BFC9).map(::Color)
    private val foldersDark = listOf(0xFF6A5200, 0xFF1F506E, 0xFF74324C, 0xFF37581F, 0xFF7A3D12, 0xFF454D58).map(::Color)

    fun folder(index: Int, dark: Boolean): Color =
        (if (dark) foldersDark else foldersLight).let { it[Math.floorMod(index, it.size)] }

    fun onFolder(dark: Boolean): Color = if (dark) chalk else ink
}

val LocalDarkTheme = staticCompositionLocalOf { false }

/** 4 dp on controls, 8 dp on sheets and dialogs, square paper. */
val ScanniShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(8.dp),
)

@Composable
fun ScanniTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val own = if (dark) DarkColors else LightColors
    val scheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).keepMeaning(own)
    } else {
        own
    }
    Themed(scheme, dark, content)
}

/** The scanner and crop screens: always dark, so the photo is the brightest thing. */
@Composable
fun CameraTheme(content: @Composable () -> Unit) {
    val scheme = DarkColors.copy(background = ScanniColors.cameraInk, surface = ScanniColors.cameraInk)
    Themed(scheme, dark = true) {
        SystemBarIcons(dark = false)
        content()
    }
}

@Composable
private fun Themed(scheme: ColorScheme, dark: Boolean, content: @Composable () -> Unit) {
    // Screens draw their own background instead of a Surface, which would set the text colour.
    CompositionLocalProvider(LocalDarkTheme provides dark, LocalContentColor provides scheme.onBackground) {
        MaterialTheme(scheme, ScanniShapes, ScanniTypography, content)
    }
}

/** Wallpaper colours may restyle the surroundings, never what magenta and red mean. */
private fun ColorScheme.keepMeaning(own: ColorScheme) = copy(
    tertiary = own.tertiary,
    onTertiary = own.onTertiary,
    tertiaryContainer = own.tertiaryContainer,
    onTertiaryContainer = own.onTertiaryContainer,
    error = own.error,
    onError = own.onError,
    errorContainer = own.errorContainer,
    onErrorContainer = own.onErrorContainer,
    surfaceTint = surface,
)

/** Clock and battery colour for the header behind them; [dark] = dark icons. */
@Composable
fun SystemBarIcons(dark: Boolean, navigationDark: Boolean = dark) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = navigationDark
        }
    }
}
