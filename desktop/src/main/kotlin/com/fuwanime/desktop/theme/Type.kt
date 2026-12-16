package com.fuwanime.desktop.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.plus_jakarta_sans_bold
import com.fuwanime.desktop.res.plus_jakarta_sans_extrabold
import com.fuwanime.desktop.res.plus_jakarta_sans_regular
import com.fuwanime.desktop.res.plus_jakarta_sans_semibold
import org.jetbrains.compose.resources.Font

/** Plus Jakarta Sans (OFL), matching Android v4.2. */
@Composable
fun fuwaFontFamily() = FontFamily(
    Font(Res.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(Res.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(Res.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(Res.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold),
)

@Composable
fun FuwaTheme(content: @Composable () -> Unit) {
    val family = fuwaFontFamily()
    val base = Typography()
    fun androidx.compose.ui.text.TextStyle.fuwa() = copy(fontFamily = family)
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Fuwa.ground,
            surface = Fuwa.card,
            surfaceVariant = Fuwa.nested,
            onBackground = Fuwa.text,
            onSurface = Fuwa.text,
            onSurfaceVariant = Fuwa.text2,
            primary = Fuwa.lavender,
            onPrimary = Fuwa.onLavender,
            outline = Fuwa.border,
            error = Fuwa.danger,
        ),
        typography = Typography(
            titleLarge = base.titleLarge.fuwa(), titleMedium = base.titleMedium.fuwa(), titleSmall = base.titleSmall.fuwa(),
            bodyLarge = base.bodyLarge.fuwa(), bodyMedium = base.bodyMedium.fuwa(), bodySmall = base.bodySmall.fuwa(),
            labelLarge = base.labelLarge.fuwa(), labelMedium = base.labelMedium.fuwa(), labelSmall = base.labelSmall.fuwa(),
            headlineSmall = base.headlineSmall.fuwa(), headlineMedium = base.headlineMedium.fuwa(),
        ),
        content = content,
    )
}
