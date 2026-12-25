package com.jamonete.aediles

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.theme.BoardScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Interfaz teñida con el fondo del tablero: el esquema conserva el contraste en claro y oscuro. */
class BoardSchemeTest {
    private val seeds = listOf("blue", "teal", "green", "yellow", "orange", "red", "purple", "slate", "#ffff00", "#f5f5f5", "#101010", "#3a7bd5")
        .map { Palette.backgroundColor(it) }

    @Test
    fun keepsTextContrast() {
        for (dark in listOf(false, true)) {
            for (seed in seeds) {
                val s = BoardScheme.from(seed, dark, if (dark) darkColorScheme() else lightColorScheme())
                val pairs = listOf(
                    s.onPrimary to s.primary, s.onPrimaryContainer to s.primaryContainer,
                    s.onSecondaryContainer to s.secondaryContainer, s.onTertiaryContainer to s.tertiaryContainer,
                    s.onSurface to s.surface, s.onSurface to s.surfaceContainerHigh, s.onSurfaceVariant to s.surfaceContainerHigh,
                )
                for ((fg, bg) in pairs) {
                    val ratio = BoardScheme.contrast(fg, bg)
                    assertTrue("$seed dark=$dark: $ratio", ratio >= 4.5)
                }
            }
        }
    }

    @Test
    fun followsTheBoardHue() {
        val (_, _, seedHue) = BoardScheme.lch(Palette.backgroundColor("red"))
        val (_, chroma, hue) = BoardScheme.lch(BoardScheme.from(Palette.backgroundColor("red"), false, lightColorScheme()).primary)
        assertTrue(chroma > 30)
        assertEquals(seedHue, hue, 6.0)
        // Un gris no se inventa un color
        val (_, grey, _) = BoardScheme.lch(BoardScheme.from(Color(0xFF808080), false, lightColorScheme()).primary)
        assertTrue(grey < 10)
    }
}
