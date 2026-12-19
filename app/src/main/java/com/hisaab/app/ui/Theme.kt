package com.hisaab.app.ui

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hisaab.app.data.Settings

/** A Hisaab theme preset: one accent + a tinted neutral family for light and dark. */
data class Palette(
    val id: String, val name: String,
    val accent: Color, val second: Color, val third: Color,
    val darkBg: Color, val lightBg: Color,
    val group: String = "Rich",
)

val PALETTES = listOf(
    // Calm
    Palette("EVERGREEN", "Evergreen", Color(0xFF2FB58A), Color(0xFF7FA899), Color(0xFF4FA3C7), Color(0xFF0D1412), Color(0xFFF5FAF7), "Calm"),
    Palette("SAGE", "Sage", Color(0xFF8DB386), Color(0xFFA3AD98), Color(0xFFC7B07A), Color(0xFF111410), Color(0xFFF6F8F3), "Calm"),
    Palette("SAND", "Sand", Color(0xFFD1A86A), Color(0xFFB8AA94), Color(0xFF8FB0A0), Color(0xFF14120E), Color(0xFFFBF8F2), "Calm"),
    Palette("MIST", "Mist", Color(0xFF7FAAD0), Color(0xFF9BA7B4), Color(0xFFA8C4B8), Color(0xFF0E1216), Color(0xFFF4F7FA), "Calm"),
    Palette("SLATE", "Stone", Color(0xFFB8C94A), Color(0xFF9AA0A6), Color(0xFF6FA8DC), Color(0xFF111214), Color(0xFFF6F7F8), "Calm"),
    // Rich
    Palette("OCEAN", "Ocean", Color(0xFF3D8BFD), Color(0xFF8C9BB8), Color(0xFF22C3C9), Color(0xFF0B111C), Color(0xFFF4F7FC), "Rich"),
    Palette("MIDNIGHT", "Midnight", Color(0xFF6D8BFF), Color(0xFF8F98C4), Color(0xFFB98CFF), Color(0xFF090C18), Color(0xFFF4F5FC), "Rich"),
    Palette("ROYAL", "Royal", Color(0xFF9B7BFF), Color(0xFFA59BC4), Color(0xFFF2B84B), Color(0xFF0F0B1A), Color(0xFFF8F5FE), "Rich"),
    Palette("EMERALD", "Emerald", Color(0xFF14B87D), Color(0xFF86A99A), Color(0xFFE2B34C), Color(0xFF07130E), Color(0xFFF3FAF6), "Rich"),
    Palette("TEAL", "Teal", Color(0xFF1FB5AC), Color(0xFF8AA8A6), Color(0xFFF08A5D), Color(0xFF081314), Color(0xFFF2FAF9), "Rich"),
    Palette("COPPER", "Copper", Color(0xFFDB8A4E), Color(0xFFB59C8A), Color(0xFF5FA8A0), Color(0xFF150F0B), Color(0xFFFCF6F1), "Rich"),
    // Bold
    Palette("SAFFRON", "Saffron", Color(0xFFF2A33A), Color(0xFFB49E86), Color(0xFFE5674F), Color(0xFF15110C), Color(0xFFFCF8F2), "Bold"),
    Palette("SUNSET", "Sunset", Color(0xFFFF7A50), Color(0xFFC09A8E), Color(0xFFFF5C8A), Color(0xFF170D0B), Color(0xFFFFF6F2), "Bold"),
    Palette("CRIMSON", "Crimson", Color(0xFFE5484D), Color(0xFFB79A9B), Color(0xFFF1A33C), Color(0xFF160B0C), Color(0xFFFDF5F5), "Bold"),
    Palette("ROSEWOOD", "Rosewood", Color(0xFFE5677A), Color(0xFFB59A9E), Color(0xFFE9A15B), Color(0xFF160E10), Color(0xFFFCF6F7), "Bold"),
    Palette("ORCHID", "Orchid", Color(0xFFA77BF3), Color(0xFFA197B5), Color(0xFFF07FB1), Color(0xFF110E18), Color(0xFFF9F6FD), "Bold"),
    Palette("MINT", "Mint", Color(0xFF3DDC97), Color(0xFF8DB5A5), Color(0xFF5CC8FF), Color(0xFF09140F), Color(0xFFF2FCF7), "Bold"),
)

val ACCENTS = listOf(
    0xFF2FB58A, 0xFF14B87D, 0xFF3DDC97, 0xFF8DB386, 0xFF1FB5AC, 0xFF22C3C9, 0xFF7FAAD0, 0xFF3D8BFD, 0xFF6D8BFF, 0xFF5C6BC0,
    0xFF9B7BFF, 0xFFA77BF3, 0xFFF07FB1, 0xFFE5677A, 0xFFE5484D, 0xFFFF7A50, 0xFFDB8A4E, 0xFFF2A33A, 0xFFD1A86A, 0xFFB8C94A,
)

private fun mix(a: Color, b: Color, t: Float) = lerp(a, b, t)

/** WCAG contrast ratio between two opaque colours (1 to 21). */
fun contrastRatio(a: Color, b: Color): Float {
    val l1 = a.luminance(); val l2 = b.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
}

/**
 * Keeps [c] if it is already readable on [bg]; otherwise nudges it toward black (light backgrounds) or white
 * (dark backgrounds) just far enough to reach [min]. Colours that already pass are returned untouched.
 */
fun readableOn(c: Color, bg: Color, min: Float = 4.5f): Color {
    if (contrastRatio(c, bg) >= min) return c
    val target = if (bg.luminance() > 0.4f) Color.Black else Color.White
    var t = 0.04f
    while (t < 1f) { val n = lerp(c, target, t); if (contrastRatio(n, bg) >= min) return n; t += 0.04f }
    return target
}
private fun onColor(c: Color) = if (c.luminance() > 0.45f) Color(0xFF101413) else Color.White

fun buildScheme(p: Palette, dark: Boolean, accentOverride: Color?, pureBlack: Boolean): ColorScheme {
    val a = accentOverride ?: p.accent
    return if (dark) {
        val bg = if (pureBlack) Color.Black else p.darkBg
        val ink = Color(0xFFE6EAE8)
        darkColorScheme(
            primary = mix(a, Color.White, 0.12f), onPrimary = onColor(mix(a, Color.White, 0.12f)),
            primaryContainer = mix(bg, a, 0.30f), onPrimaryContainer = mix(a, Color.White, 0.75f),
            secondary = p.second, onSecondary = onColor(p.second),
            secondaryContainer = mix(bg, p.second, 0.22f), onSecondaryContainer = mix(p.second, Color.White, 0.75f),
            tertiary = p.third, onTertiary = onColor(p.third),
            tertiaryContainer = mix(bg, p.third, 0.25f), onTertiaryContainer = mix(p.third, Color.White, 0.75f),
            background = bg, onBackground = ink, surface = bg, onSurface = ink,
            surfaceVariant = mix(bg, Color.White, 0.10f), onSurfaceVariant = Color(0xFFA9B1AE),
            surfaceContainerLowest = if (pureBlack) Color.Black else mix(bg, Color.Black, 0.3f),
            surfaceContainerLow = mix(bg, mix(Color.White, a, 0.15f), 0.05f),
            surfaceContainer = mix(bg, mix(Color.White, a, 0.15f), 0.075f),
            surfaceContainerHigh = mix(bg, mix(Color.White, a, 0.15f), 0.11f),
            surfaceContainerHighest = mix(bg, mix(Color.White, a, 0.15f), 0.15f),
            outline = Color(0xFF6E7673), outlineVariant = mix(bg, Color.White, 0.16f),
            error = Color(0xFFFF6B6B), onError = Color(0xFF3B0A0A),
            errorContainer = mix(bg, Color(0xFFFF6B6B), 0.22f), onErrorContainer = Color(0xFFFFD9D6),
        )
    } else {
        val bg = p.lightBg
        val ink = Color(0xFF151A18)
        val deepRaw = mix(a, Color.Black, 0.18f)
        // The darkest surface the accent text sits on is the top of the screen gradient, so test against that
        val top = deepRaw.copy(alpha = 0.16f).compositeOver(bg)
        val deep = readableOn(deepRaw, top, 4.9f)
        val second2 = readableOn(mix(p.second, Color.Black, 0.25f), top, 4.9f)
        val third2 = readableOn(mix(p.third, Color.Black, 0.2f), top, 4.9f)
        lightColorScheme(
            primary = deep, onPrimary = onColor(deep),
            primaryContainer = mix(Color.White, a, 0.22f), onPrimaryContainer = mix(a, Color.Black, 0.65f),
            secondary = second2, onSecondary = Color.White,
            secondaryContainer = mix(Color.White, p.second, 0.25f), onSecondaryContainer = mix(p.second, Color.Black, 0.7f),
            tertiary = third2, onTertiary = Color.White,
            tertiaryContainer = mix(Color.White, p.third, 0.22f), onTertiaryContainer = mix(p.third, Color.Black, 0.7f),
            background = bg, onBackground = ink, surface = bg, onSurface = ink,
            surfaceVariant = mix(bg, Color.Black, 0.06f), onSurfaceVariant = Color(0xFF59625E),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = mix(Color.White, a, 0.035f),
            surfaceContainer = mix(Color.White, a, 0.06f),
            surfaceContainerHigh = mix(Color.White, a, 0.085f),
            surfaceContainerHighest = mix(Color.White, a, 0.11f),
            outline = Color(0xFF79817D), outlineVariant = mix(bg, Color.Black, 0.12f),
            error = readableOn(Color(0xFFD93F3F), top, 4.9f), errorContainer = Color(0xFFFFE1DE), onErrorContainer = Color(0xFF5C0F0F),
        )
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun jakarta(w: Int) = androidx.compose.ui.text.font.Font(
    com.hisaab.app.R.font.jakarta, FontWeight(w),
    variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(w)),
)

val Jakarta = androidx.compose.ui.text.font.FontFamily(
    jakarta(300), jakarta(400), jakarta(500), jakarta(600), jakarta(700), jakarta(800),
)

private val base = Typography()
private fun androidx.compose.ui.text.TextStyle.j(w: Int, ls: Double = 0.0) =
    copy(fontFamily = Jakarta, fontWeight = FontWeight(w), letterSpacing = ls.sp)

internal val HisaabType = Typography(
    displayLarge = base.displayLarge.j(800, -1.5),
    displayMedium = base.displayMedium.j(800, -1.2),
    displaySmall = base.displaySmall.j(800, -1.0),
    headlineLarge = base.headlineLarge.j(800, -0.8),
    headlineMedium = base.headlineMedium.j(800, -0.6),
    headlineSmall = base.headlineSmall.j(700, -0.4),
    titleLarge = base.titleLarge.j(700, -0.3),
    titleMedium = base.titleMedium.j(700, -0.1),
    titleSmall = base.titleSmall.j(600),
    bodyLarge = base.bodyLarge.j(400),
    bodyMedium = base.bodyMedium.j(400),
    bodySmall = base.bodySmall.j(300, 0.1),
    labelLarge = base.labelLarge.j(600),
    labelMedium = base.labelMedium.j(500, 0.2),
    labelSmall = base.labelSmall.j(500, 0.3),
)

internal val HisaabShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun isDark(): Boolean = when (Settings.themeMode) {
    "LIGHT" -> false
    "DARK" -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun currentScheme(paletteId: String = Settings.palette, dark: Boolean = isDark()): ColorScheme {
    val ctx = LocalContext.current
    val accent = Settings.accent.takeIf { it != 0L }?.let { Color(it) }
    if (paletteId == "DYNAMIC" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val d = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        return if (dark && Settings.pureBlack) d.copy(background = Color.Black, surface = Color.Black) else d
    }
    val p = PALETTES.firstOrNull { it.id == paletteId } ?: PALETTES.first()
    return buildScheme(p, dark, accent, Settings.pureBlack)
}

@Composable
fun HisaabTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = currentScheme(), typography = HisaabType, shapes = HisaabShapes, content = content)
}

/** Warning text (amber): the bright amber that works on dark is too pale on light backgrounds. */
@Composable
fun warnColor(): Color = if (isDark()) Color(0xFFE0A800) else Color(0xFF8F5B00)

/** Money-in green for text: darker on light backgrounds so small amounts stay readable. */
@Composable
fun incomeText(): Color = if (isDark()) IncomeColor else Color(0xFF17703F)

/** Search boxes and filter buttons: a white field with a soft border on light screens (they used to melt into the background). */
@Composable
fun fieldContainer(): Color = if (isDark()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLowest

@Composable
fun Modifier.fieldBorder(shape: androidx.compose.ui.graphics.Shape): Modifier =
    if (isDark()) this else this.border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), shape)
