package com.jamonete.aediles.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.jamonete.aediles.core.Background
import com.jamonete.aediles.ui.common.Palette
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Preferencia del dispositivo «Teñir la interfaz con el fondo del tablero» (Ajustes). */
val LocalTintBoards = compositionLocalOf { false }

/** Preferencia del dispositivo «Pestañas de las listas» (Ajustes): solo cuenta en el móvil. */
val LocalListTabs = compositionLocalOf { true }

/**
 * Tiñe la interfaz con el fondo del tablero mientras se ve, como la ventana teñida del escritorio
 * (docs/personalizacion.md#fondos-de-tablero): un esquema de Material 3 generado a partir del color
 * del tablero (o del tono medio de su imagen), claro u oscuro como el tema de la app.
 */
@Composable
fun BoardTheme(background: Background, content: @Composable () -> Unit) {
    if (!LocalTintBoards.current) return content()
    val base = MaterialTheme.colorScheme
    val seed = Palette.backgroundColor(background)
    val dark = base.isDark
    val scheme = remember(seed, dark, base) { BoardScheme.from(seed, dark, base) }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
}

/**
 * Esquema de Material 3 a partir de un color: paletas tonales con el tono (L* de CIELAB) de las
 * guías de Material, así que los pares de colores (texto sobre fondo) tienen el contraste de
 * siempre. Los colores fuera de sRGB se acercan bajando el croma.
 */
object BoardScheme {
    fun from(seed: Color, dark: Boolean, base: ColorScheme): ColorScheme {
        val (_, seedChroma, hue) = lch(seed)
        // Un fondo casi gris (pizarra, una foto apagada) no se inventa un color vivo
        val primaryChroma = if (seedChroma < 10) seedChroma else seedChroma.coerceIn(36.0, 70.0)
        val primary = Tones(hue, primaryChroma)
        val secondary = Tones(hue, primaryChroma / 3)
        val tertiary = Tones((hue + 60) % 360, primaryChroma / 2)
        // Las superficies llevan algo más de tinte que en Material: el tablero se reconoce
        val neutral = Tones(hue, (primaryChroma * 0.25).coerceAtMost(14.0))
        val neutralVariant = Tones(hue, (primaryChroma * 0.35).coerceAtMost(18.0))
        return if (dark) {
            base.copy(
                primary = primary.tone(80), onPrimary = primary.tone(20),
                primaryContainer = primary.tone(30), onPrimaryContainer = primary.tone(90), inversePrimary = primary.tone(40),
                secondary = secondary.tone(80), onSecondary = secondary.tone(20),
                secondaryContainer = secondary.tone(30), onSecondaryContainer = secondary.tone(90),
                tertiary = tertiary.tone(80), onTertiary = tertiary.tone(20),
                tertiaryContainer = tertiary.tone(30), onTertiaryContainer = tertiary.tone(90),
                background = neutral.tone(6), onBackground = neutral.tone(90),
                surface = neutral.tone(6), onSurface = neutral.tone(90), surfaceTint = primary.tone(80),
                surfaceVariant = neutralVariant.tone(30), onSurfaceVariant = neutralVariant.tone(80),
                outline = neutralVariant.tone(60), outlineVariant = neutralVariant.tone(30),
                inverseSurface = neutral.tone(90), inverseOnSurface = neutral.tone(20),
                surfaceDim = neutral.tone(6), surfaceBright = neutral.tone(24),
                surfaceContainerLowest = neutral.tone(4), surfaceContainerLow = neutral.tone(10),
                surfaceContainer = neutral.tone(12), surfaceContainerHigh = neutral.tone(17), surfaceContainerHighest = neutral.tone(22),
            )
        } else {
            base.copy(
                primary = primary.tone(40), onPrimary = primary.tone(100),
                primaryContainer = primary.tone(90), onPrimaryContainer = primary.tone(10), inversePrimary = primary.tone(80),
                secondary = secondary.tone(40), onSecondary = secondary.tone(100),
                secondaryContainer = secondary.tone(90), onSecondaryContainer = secondary.tone(10),
                tertiary = tertiary.tone(40), onTertiary = tertiary.tone(100),
                tertiaryContainer = tertiary.tone(90), onTertiaryContainer = tertiary.tone(10),
                background = neutral.tone(98), onBackground = neutral.tone(10),
                surface = neutral.tone(98), onSurface = neutral.tone(10), surfaceTint = primary.tone(40),
                surfaceVariant = neutralVariant.tone(90), onSurfaceVariant = neutralVariant.tone(30),
                outline = neutralVariant.tone(50), outlineVariant = neutralVariant.tone(80),
                inverseSurface = neutral.tone(20), inverseOnSurface = neutral.tone(95),
                surfaceDim = neutral.tone(87), surfaceBright = neutral.tone(98),
                surfaceContainerLowest = neutral.tone(100), surfaceContainerLow = neutral.tone(96),
                surfaceContainer = neutral.tone(94), surfaceContainerHigh = neutral.tone(92), surfaceContainerHighest = neutral.tone(90),
            )
        }
    }

    /** Colores de un tono y croma dados, a distintas luminosidades. */
    private class Tones(private val hue: Double, private val chroma: Double) {
        fun tone(t: Int): Color = fromLch(t.toDouble(), chroma, hue)
    }

    /** Contraste WCAG entre dos colores (1 a 21). */
    fun contrast(a: Color, b: Color): Double {
        val (light, dim) = listOf(a.luminance().toDouble(), b.luminance().toDouble()).sortedDescending()
        return (light + 0.05) / (dim + 0.05)
    }

    // ---- sRGB ⇄ CIELAB (D65) ----------------------------------------------------------------

    private const val XN = 0.95047
    private const val YN = 1.0
    private const val ZN = 1.08883

    private fun linear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun gamma(c: Double) = if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1 / 2.4) - 0.055
    private fun f(t: Double) = if (t > 216.0 / 24389) cbrt(t) else (24389.0 / 27 * t + 16) / 116
    private fun fInv(t: Double) = if (t.pow(3) > 216.0 / 24389) t.pow(3) else (116 * t - 16) / (24389.0 / 27)

    /** L*, croma y tono (grados) de un color. */
    fun lch(color: Color): Triple<Double, Double, Double> {
        val r = linear(color.red.toDouble())
        val g = linear(color.green.toDouble())
        val b = linear(color.blue.toDouble())
        val x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / XN
        val y = (0.2126 * r + 0.7152 * g + 0.0722 * b) / YN
        val z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / ZN
        val l = 116 * f(y) - 16
        val a = 500 * (f(x) - f(y))
        val bb = 200 * (f(y) - f(z))
        val hue = (Math.toDegrees(atan2(bb, a)) + 360) % 360
        return Triple(l, hypot(a, bb), hue)
    }

    /** Color con ese L*, tono y, si no cabe en sRGB, el mayor croma que quepa. */
    fun fromLch(l: Double, chroma: Double, hue: Double): Color {
        toRgb(l, chroma, hue)?.let { return it }
        var best = toRgb(l, 0.0, hue) ?: return if (l >= 50) Color.White else Color.Black
        var low = 0.0
        var high = chroma
        repeat(18) {
            val mid = (low + high) / 2
            val rgb = toRgb(l, mid, hue)
            if (rgb != null) {
                best = rgb
                low = mid
            } else {
                high = mid
            }
        }
        return best
    }

    private fun toRgb(l: Double, chroma: Double, hue: Double): Color? {
        val a = chroma * cos(Math.toRadians(hue))
        val b = chroma * sin(Math.toRadians(hue))
        val fy = (l + 16) / 116
        val x = XN * fInv(fy + a / 500)
        val y = YN * fInv(fy)
        val z = ZN * fInv(fy - b / 200)
        val r = 3.2406 * x - 1.5372 * y - 0.4986 * z
        val g = -0.9689 * x + 1.8758 * y + 0.0415 * z
        val bl = 0.0557 * x - 0.2040 * y + 1.0570 * z
        val eps = 1e-4
        if (listOf(r, g, bl).any { it < -eps || it > 1 + eps }) return null
        return Color(gamma(r.coerceIn(0.0, 1.0)).toFloat(), gamma(g.coerceIn(0.0, 1.0)).toFloat(), gamma(bl.coerceIn(0.0, 1.0)).toFloat())
    }
}
