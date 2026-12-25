package com.jamonete.aediles.ui.common

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.jamonete.aediles.core.Background

/** Paleta común de etiquetas (docs/diseno.md#paletas-comunes), con texto oscuro (contraste AA). */
object Palette {
    val labelColors = listOf("green", "yellow", "orange", "red", "purple", "blue", "sky", "lime", "pink", "gray")

    private val labels = mapOf(
        "green" to Color(0xFF5DBB72), "yellow" to Color(0xFFE8C547), "orange" to Color(0xFFF0954F),
        "red" to Color(0xFFE5604F), "purple" to Color(0xFFA77BDB), "blue" to Color(0xFF4F8FE0),
        "sky" to Color(0xFF5BC0DE), "lime" to Color(0xFF9BC74D), "pink" to Color(0xFFE06AA9),
        "gray" to Color(0xFF97A0AF),
    )

    /** Patrón que acompaña al color con el modo daltónicos. */
    private val patterns = mapOf(
        "green" to "▲", "yellow" to "●", "orange" to "■", "red" to "◆", "purple" to "★",
        "blue" to "▼", "sky" to "◐", "lime" to "✚", "pink" to "♥", "gray" to "○",
    )

    fun label(color: String): Color = labels[color] ?: labels.getValue("gray")
    fun pattern(color: String): String = patterns[color] ?: "○"
    val onLabel = Color(0xD9000000)

    val backgrounds = listOf(
        "blue", "teal", "green", "yellow", "orange", "red", "purple", "slate",
        "gradient-dawn", "gradient-ocean", "gradient-forest", "gradient-dusk", "gradient-aurora", "gradient-ember",
    )

    private val solid = mapOf(
        "blue" to Color(0xFF1F6FB2), "teal" to Color(0xFF1B7F79), "green" to Color(0xFF3A7D44),
        "yellow" to Color(0xFFA87C12), "orange" to Color(0xFFC8601E), "red" to Color(0xFFB23A2B),
        "purple" to Color(0xFF6A4C9C), "slate" to Color(0xFF4A5568),
    )

    private val gradients = mapOf(
        "gradient-dawn" to (Color(0xFFF29A6E) to Color(0xFFC2411F)),
        "gradient-ocean" to (Color(0xFF1279D0) to Color(0xFF0B3D6B)),
        "gradient-forest" to (Color(0xFF3A7D44) to Color(0xFF1B4D3E)),
        "gradient-dusk" to (Color(0xFF6A4C9C) to Color(0xFF2D1B4E)),
        "gradient-aurora" to (Color(0xFF1B7F79) to Color(0xFF6A4C9C)),
        "gradient-ember" to (Color(0xFFD24A26) to Color(0xFF7A1F12)),
    )

    /** Fondo del tablero a partir de su clave o de un color `#rrggbb`; los desconocidos usan el azul. */
    fun background(key: String?): Brush {
        gradients[key]?.let { (a, b) -> return Brush.linearGradient(listOf(a, b)) }
        return SolidColor(backgroundColor(key))
    }

    fun backgroundColor(key: String?): Color = solid[key] ?: gradients[key]?.first ?: hex(key) ?: solid.getValue("blue")

    /**
     * Fondo del tablero. De una imagen se pinta su tono medio (mientras se descarga y donde no
     * cabe la imagen: iconos, planificador, búsqueda).
     */
    fun background(background: Background?): Brush =
        if (background?.type == "image") SolidColor(backgroundColor(background)) else background(background?.value)

    fun backgroundColor(background: Background?): Color =
        if (background?.type == "image") hex(background.color) ?: solid.getValue("blue") else backgroundColor(background?.value)

    /** Si el fondo es claro y el texto encima tiene que ser oscuro. */
    fun isLight(color: Color): Boolean = color.luminance() > 0.45f

    /** `#rrggbb` → color, o null si no tiene ese formato. */
    fun hex(value: String?): Color? =
        value?.takeIf { HEX.matches(it) }?.let { Color(0xFF000000 or it.substring(1).toLong(16)) }

    /** Color → `#rrggbb` en minúsculas (lo que guarda la API). */
    fun toHex(color: Color): String = "#%06x".format(color.toArgb() and 0xFFFFFF)

    private val HEX = Regex("#[0-9a-fA-F]{6}")

    private val avatars = listOf(
        Color(0xFFC2411F), Color(0xFF1267B3), Color(0xFF3A7D44), Color(0xFF6A4C9C),
        Color(0xFF1B7F79), Color(0xFFA87C12), Color(0xFFB23A2B), Color(0xFF4A5568),
    )

    /** Color estable para el avatar de una persona sin foto. */
    fun avatar(seed: String): Color {
        var hash = 0
        for (c in seed) hash = hash * 31 + c.code
        return avatars[Math.floorMod(hash, avatars.size)]
    }
}
