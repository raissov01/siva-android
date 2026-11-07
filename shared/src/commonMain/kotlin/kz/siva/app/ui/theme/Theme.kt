package kz.siva.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.siva.app.res.Res
import kz.siva.app.res.golos_text_400
import kz.siva.app.res.golos_text_500
import kz.siva.app.res.golos_text_600
import kz.siva.app.res.golos_text_700
import kz.siva.app.res.geologica_600
import kz.siva.app.res.geologica_700
import org.jetbrains.compose.resources.Font

/** The web's :root tokens (frontend/src/app/globals.css), light and dark. Flat: solid fills, 1px lines, no shadows. */
@Immutable
data class SivaColors(
    val bg: Color, val surface: Color, val surface2: Color, val tint: Color,
    val line: Color, val lineStrong: Color, val text: Color, val muted: Color,
    val primary: Color, val primaryPress: Color, val onPrimary: Color, val primarySoft: Color,
    val accent: Color, val accentSoft: Color, val danger: Color, val dangerSoft: Color, val heart: Color,
    /** pastel families: pale background + deep ink (violet, rose, mint, peach, sky) */
    val pale: List<Color>, val ink: List<Color>,
    /** category colours c0..c4 */
    val cat: List<Color>,
    /** calendar layers: class, opportunity, job, event, exam, own */
    val calClass: Color, val calOpp: Color, val calJob: Color, val calEvent: Color, val calExam: Color, val calOwn: Color,
    val isDark: Boolean,
)

val LightColors = SivaColors(
    bg = Color(0xFFFFFFFF), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFF5F3FA), tint = Color(0xFFEEE9FD),
    line = Color(0xFFE9E5F2), lineStrong = Color(0xFFD9D3E6), text = Color(0xFF1D1930), muted = Color(0xFF615B78),
    primary = Color(0xFF5B45C9), primaryPress = Color(0xFF4A35AE), onPrimary = Color.White, primarySoft = Color(0xFFEEE9FD),
    accent = Color(0xFFFCE7EF), accentSoft = Color(0xFFFDF2F6), danger = Color(0xFFB92D4E), dangerSoft = Color(0xFFFCE6EB),
    heart = Color(0xFFC2386E),
    pale = listOf(Color(0xFFEEE9FD), Color(0xFFFCE7EF), Color(0xFFDCF3E9), Color(0xFFFDEADC), Color(0xFFE1EEFB)),
    ink = listOf(Color(0xFF5A3FC0), Color(0xFFA3285A), Color(0xFF0E6B4D), Color(0xFF964212), Color(0xFF225E9B)),
    cat = listOf(Color(0xFF6A52D4), Color(0xFFC6457E), Color(0xFF1D8A66), Color(0xFFC2652A), Color(0xFF2F79BF)),
    calClass = Color(0xFF5A6385), calOpp = Color(0xFF2F57E8), calJob = Color(0xFF0B7A6E), calEvent = Color(0xFF7A45E8),
    calExam = Color(0xFFB4236B), calOwn = Color(0xFFC2410C),
    isDark = false,
)

val DarkColors = SivaColors(
    bg = Color(0xFF14111D), surface = Color(0xFF1C1828), surface2 = Color(0xFF252036), tint = Color(0xFF2B2443),
    line = Color(0xFF372F4D), lineStrong = Color(0xFF4A4163), text = Color(0xFFEDE9F7), muted = Color(0xFFABA4C2),
    primary = Color(0xFFBBA9FF), primaryPress = Color(0xFFCDBFFF), onPrimary = Color(0xFF1B1238), primarySoft = Color(0xFF2B2443),
    accent = Color(0xFF3A2231), accentSoft = Color(0xFF2A1D26), danger = Color(0xFFF3A6B8), dangerSoft = Color(0xFF3E1D27),
    heart = Color(0xFFF18DB3),
    pale = listOf(Color(0xFF2B2443), Color(0xFF3A2231), Color(0xFF17302A), Color(0xFF382819), Color(0xFF1A2A3C)),
    ink = listOf(Color(0xFFCDBFFF), Color(0xFFF6B7CF), Color(0xFF97DDBF), Color(0xFFF4C19E), Color(0xFFA8CDF2)),
    cat = listOf(Color(0xFFA996FF), Color(0xFFEE8FB6), Color(0xFF5FCB9F), Color(0xFFEDA374), Color(0xFF7FB6EC)),
    calClass = Color(0xFFA3AAC6), calOpp = Color(0xFF8EA6FF), calJob = Color(0xFF4FD1C1), calEvent = Color(0xFFB99CFF),
    calExam = Color(0xFFF48FBA), calOwn = Color(0xFFFFA36E),
    isDark = true,
)

/** Golos Text (body) and Geologica (display), bundled from composeResources (OFL; Kazakh letters verified with fontTools) */
@Composable
fun golos() = FontFamily(
    Font(Res.font.golos_text_400, FontWeight.Normal),
    Font(Res.font.golos_text_500, FontWeight.Medium),
    Font(Res.font.golos_text_600, FontWeight.SemiBold),
    Font(Res.font.golos_text_700, FontWeight.Bold),
)

@Composable
fun geologica() = FontFamily(
    Font(Res.font.geologica_600, FontWeight.SemiBold),
    Font(Res.font.geologica_700, FontWeight.Bold),
)

/** web radii: --r 14px, --r-sm 10px */
object Radii { val r = 14.dp; val sm = 10.dp; val pill = 999.dp }

val LocalSiva = staticCompositionLocalOf { LightColors }

object Siva {
    val c: SivaColors @Composable get() = LocalSiva.current
}

@Composable
private fun typography(): Typography {
    val body = TextStyle(fontFamily = golos())
    val display = TextStyle(fontFamily = geologica(), fontWeight = FontWeight.Bold, letterSpacing = (-0.01).sp)
    return Typography(
        displaySmall = display.copy(fontSize = 28.sp, lineHeight = 34.sp),
        headlineMedium = display.copy(fontSize = 24.sp, lineHeight = 30.sp),
        headlineSmall = display.copy(fontSize = 21.sp, lineHeight = 27.sp),
        titleLarge = display.copy(fontSize = 19.sp, lineHeight = 25.sp),
        titleMedium = body.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = body.copy(fontSize = 16.sp, lineHeight = 23.sp),
        bodyMedium = body.copy(fontSize = 15.sp, lineHeight = 21.sp),
        bodySmall = body.copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = body.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
        labelSmall = body.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
fun SivaTheme(theme: String = "system", content: @Composable () -> Unit) {
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val c = if (dark) DarkColors else LightColors
    val scheme = if (dark) darkColorScheme(
        primary = c.primary, onPrimary = c.onPrimary, primaryContainer = c.primarySoft, onPrimaryContainer = c.text,
        background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text, surfaceVariant = c.surface2,
        onSurfaceVariant = c.muted, outline = c.lineStrong, outlineVariant = c.line, error = c.danger, errorContainer = c.dangerSoft,
        surfaceContainer = c.surface, surfaceContainerHigh = c.surface2, surfaceContainerLow = c.surface,
        surfaceContainerHighest = c.surface2, surfaceContainerLowest = c.bg, secondaryContainer = c.primarySoft,
        onSecondaryContainer = c.text, surfaceTint = Color.Transparent,
    ) else lightColorScheme(
        primary = c.primary, onPrimary = c.onPrimary, primaryContainer = c.primarySoft, onPrimaryContainer = c.text,
        background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text, surfaceVariant = c.surface2,
        onSurfaceVariant = c.muted, outline = c.lineStrong, outlineVariant = c.line, error = c.danger, errorContainer = c.dangerSoft,
        surfaceContainer = c.surface, surfaceContainerHigh = c.surface2, surfaceContainerLow = c.surface,
        surfaceContainerHighest = c.surface2, surfaceContainerLowest = c.bg, secondaryContainer = c.primarySoft,
        onSecondaryContainer = c.text, surfaceTint = Color.Transparent,
    )
    CompositionLocalProvider(LocalSiva provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography(), content = content)
    }
}
