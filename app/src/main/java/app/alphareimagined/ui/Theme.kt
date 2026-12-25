package app.alphareimagined.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.alphareimagined.R
import app.alphareimagined.data.ThemeMode

/**
 * Grises neutros de verdad (R≈G≈B), como un fondo de estudio: no tiñen las fotos.
 * El único color es el naranja del aro de la montura.
 */
class Tones(
    val dark: Boolean, val bg: Color, val glow: Color, val surface: Color, val raised: Color,
    val ink: Color, val soft: Color, val line: Color,
) {
    val accent = Color(0xFFF0531C)
    val onAccent = Color(0xFF170600)
    /** Naranja con contraste suficiente para texto sobre el fondo. */
    val accentInk = if (dark) Color(0xFFFF7A45) else Color(0xFFB2340A)
}

private val Light = Tones(false, Color(0xFFD9DADB), Color(0xFFF2F2F3), Color(0xFFE6E7E8), Color(0xFFF3F3F4), Color(0xFF131314), Color(0xFF55575A), Color(0xFFC3C5C7))
private val Dark = Tones(true, Color(0xFF131415), Color(0xFF3A3C3F), Color(0xFF1E1F21), Color(0xFF2A2C2E), Color(0xFFF1F1F2), Color(0xFFA2A5A9), Color(0xFF35373A))

val LocalTones = staticCompositionLocalOf { Light }
val tones: Tones @Composable get() = LocalTones.current

private val text = FontFamily(Font(R.font.archivo_regular, FontWeight.Normal), Font(R.font.archivo_medium, FontWeight.Medium), Font(R.font.archivo_semibold, FontWeight.SemiBold))
private val wide = FontFamily(Font(R.font.archivo_wide_semibold, FontWeight.SemiBold), Font(R.font.archivo_wide_bold, FontWeight.Bold))

object Type {
    val huge = TextStyle(fontFamily = wide, fontWeight = FontWeight.Bold, fontSize = 60.sp, lineHeight = 60.sp, letterSpacing = (-.035).em, fontFeatureSettings = "tnum")
    val title = TextStyle(fontFamily = wide, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 31.sp, letterSpacing = (-.02).em)
    val head = TextStyle(fontFamily = wide, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp, letterSpacing = (-.012).em)
    val body = TextStyle(fontFamily = text, fontSize = 16.sp, lineHeight = 22.sp)
    val label = TextStyle(fontFamily = text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp)
    val chip = TextStyle(fontFamily = text, fontWeight = FontWeight.Medium, fontSize = 14.5.sp, lineHeight = 18.sp)
    val small = TextStyle(fontFamily = text, fontSize = 14.sp, lineHeight = 19.sp)
    val num = TextStyle(fontFamily = text, fontWeight = FontWeight.Medium, fontSize = 14.5.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum")
}

@Composable
fun isDark(mode: ThemeMode) = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }

@Composable
fun AlphaTheme(dark: Boolean, content: @Composable () -> Unit) {
    val t = if (dark) Dark else Light
    val scheme = if (dark) darkColorScheme(primary = t.accent, onPrimary = t.onAccent, background = t.bg, surface = t.surface, onSurface = t.ink, onBackground = t.ink, surfaceContainerLow = t.surface)
    else lightColorScheme(primary = t.accent, onPrimary = t.onAccent, background = t.bg, surface = t.surface, onSurface = t.ink, onBackground = t.ink, surfaceContainerLow = t.surface)
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalTones provides t, LocalContentColor provides t.ink,
            LocalTextSelectionColors provides TextSelectionColors(t.accent, t.accent.copy(alpha = .3f)), content = content,
        )
    }
}
