package com.fuwanime.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import android.app.ActivityManager
import android.content.Context
import com.fuwanime.ui.components.LocalBlurEnabled
import com.fuwanime.ui.components.blurEnabled
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.fuwanime.data.local.AppSettings
import com.fuwanime.data.local.ThemeMode

/**
 * FuwaStream's design tokens. Colours are the fixed M3 Expressive blue scheme from the design
 * specification — every surface and accent is referenced through its Material role, never hard-coded
 * in screens. Dynamic colour remains an opt-in setting; the fixed scheme is the default.
 */
internal val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF5A5C7C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE2F9),
    onSecondaryContainer = Color(0xFF131C2B),
    tertiary = Color(0xFF8E4A65),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD8EE),
    onTertiaryContainer = Color(0xFF2E1125),
    background = Color(0xFFFAF9FD),
    onBackground = Color(0xFF1B1B1F),
    surface = Color(0xFFFAF9FD),
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFE3E2E6),
    onSurfaceVariant = Color(0xFF44474E),
    surfaceTint = Color(0xFF0B57D0),
    inverseSurface = Color(0xFF303034),
    inverseOnSurface = Color(0xFFF2F0F4),
    inversePrimary = Color(0xFFA8C7FA),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFAF9FD),
    surfaceDim = Color(0xFFDAD9E0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F3FA),
    surfaceContainer = Color(0xFFEEEDF3),
    surfaceContainerHigh = Color(0xFFE9E8EF),
    surfaceContainerHighest = Color(0xFFE3E2E6),
)

/** Murasaki: plum surfaces that step up in lightness, so panels separate without borders, with eggshell as the accent. */
internal val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFE2BE9F),
    onPrimary = Color(0xFF2B1420),
    primaryContainer = Color(0xFF763568),
    onPrimaryContainer = Color(0xFFFBE3F3),
    secondary = Color(0xFFD9BFCB),
    onSecondary = Color(0xFF3A2832),
    secondaryContainer = Color(0xFF5A3F52),
    onSecondaryContainer = Color(0xFFF6DEEA),
    tertiary = Color(0xFFDFA3CF),
    onTertiary = Color(0xFF33142C),
    tertiaryContainer = Color(0xFF5E2F54),
    onTertiaryContainer = Color(0xFFFFD9F0),
    background = Color(0xFF1A1217),
    onBackground = Color(0xFFF8EEE8),
    surface = Color(0xFF1A1217),
    onSurface = Color(0xFFF8EEE8),
    surfaceVariant = Color(0xFF55424E),
    onSurfaceVariant = Color(0xFFC4ADB8),
    surfaceTint = Color(0xFFE2BE9F),
    inverseSurface = Color(0xFFF8EEE8),
    inverseOnSurface = Color(0xFF382A34),
    inversePrimary = Color(0xFF7A5238),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF97808C),
    outlineVariant = Color(0xFF4E3B48),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF5A4554),
    surfaceDim = Color(0xFF1A1217),
    surfaceContainerLowest = Color(0xFF130C10),
    surfaceContainerLow = Color(0xFF2B2028),
    surfaceContainer = Color(0xFF312530),
    surfaceContainerHigh = Color(0xFF382A34),
    surfaceContainerHighest = Color(0xFF4A3845),
)

/** The flat colour block behind the Home shelf: the accent container, sunk towards the page. */
internal fun ColorScheme.shelfStage(): Color = lerp(primaryContainer, background, 0.42f)

internal fun ColorScheme.toAmoled() = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF101014),
    surfaceContainer = Color(0xFF17171B),
    surfaceContainerHigh = Color(0xFF202024),
    surfaceContainerHighest = Color(0xFF2A2A2F),
)

/**
 * Roboto is the platform UI face. Headlines, titles, button labels and tabs are intentionally
 * heavier than the stock scale: Material 3 Expressive's emphasized type.
 */
private val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
        displayMedium = displayMedium.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
        displaySmall = displaySmall.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, letterSpacing = (-0.01).em),
        headlineLarge = headlineLarge.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.copy(fontFamily = FontFamily.Default),
        bodyMedium = bodyMedium.copy(fontFamily = FontFamily.Default),
        bodySmall = bodySmall.copy(fontFamily = FontFamily.Default),
        labelLarge = labelLarge.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        labelSmall = labelSmall.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
    )
}

/** Expressive shape scale: 8dp badges, 12dp inner media, 16dp cards, 24dp hero/sheets, 28dp dialogs. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Feature panels and grouped lists on the Home screens, one step softer than the shape scale. */
val PanelShape = RoundedCornerShape(32.dp)

/** Whether the app is currently in dark mode, so content-seeded subtrees (anime colour) can match. */
val LocalFuwaDark = compositionLocalOf { true }

/** Whether pure-black AMOLED surfaces are active, so [AnimeTheme] preserves pure black on detail/player. */
val LocalAmoledBlack = compositionLocalOf { false }

/**
 * Material 3 Expressive motion, straight from the design system: spatial transitions use its light
 * spring bounce, colour/opacity effects its short easing curves. Supplied app-wide through the
 * theme so every Material component shares the same motion.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FuwaTheme(settings: AppSettings = AppSettings(), content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val context = LocalContext.current
    val base = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkScheme
        else -> LightScheme
    }
    val scheme = if (dark && settings.amoledBlack) base.toAmoled() else base

    val lowRam = remember(context) { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice }
    val blur = blurEnabled(settings.reduceTransparency, lowRam, Build.VERSION.SDK_INT)

    CompositionLocalProvider(
        LocalFuwaDark provides dark,
        LocalAmoledBlack provides (dark && settings.amoledBlack),
        LocalBlurEnabled provides blur,
    ) {
        // MaterialExpressiveTheme defaults to MotionScheme.expressive(), which gives every
        // component the expressive spring, emphasized type and expressive component metrics.
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
