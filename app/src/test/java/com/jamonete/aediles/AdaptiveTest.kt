package com.jamonete.aediles

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.ui.board.edgeFactor
import com.jamonete.aediles.ui.common.CardTile
import com.jamonete.aediles.ui.common.TileContext
import com.jamonete.aediles.ui.common.WindowWidth
import com.jamonete.aediles.ui.common.windowWidth
import com.jamonete.aediles.ui.theme.AedilesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Interfaz de tableta: ancho de la ventana, tarjeta abierta en el panel y arrastre hacia los bordes. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w1480dp-h924dp-land-xhdpi")
class AdaptiveTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `una Galaxy Tab S8 Ultra en apaisado es una ventana grande`() {
        var width: Dp? = null
        compose.setContent { width = windowWidth() }
        compose.waitForIdle()
        assertTrue("ancho: $width", width!! >= WindowWidth.Large)
    }

    @Test
    fun `la tarjeta abierta en el panel se anuncia como seleccionada`() {
        val open = Card(id = "c1", title = "Open card", position = "a0")
        val other = Card(id = "c2", title = "Other card", position = "a1")
        compose.setContent {
            AedilesTheme("light") {
                Column {
                    CardTile(open, TileContext(), selected = true)
                    CardTile(other, TileContext())
                }
            }
        }
        compose.onNodeWithContentDescription("Open card").assertIsSelected()
        compose.onNodeWithContentDescription("Other card").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
    }

    @Test
    fun `cerca de un borde el tablero se desplaza tanto más cuanto más se acerca`() {
        val zone = 50f
        // Lejos de los bordes, quieto
        assertEquals(0f, edgeFactor(500f, 0f, 1000f, zone))
        // Hacia el principio, negativo; hacia el final, positivo; en el mismo borde, al máximo
        assertEquals(-0.5f, edgeFactor(25f, 0f, 1000f, zone))
        assertEquals(-1f, edgeFactor(0f, 0f, 1000f, zone))
        assertEquals(0.5f, edgeFactor(975f, 0f, 1000f, zone))
        assertEquals(1f, edgeFactor(1030f, 0f, 1000f, zone))
        // Muy fuera (otra parte de la pantalla), quieto
        assertEquals(0f, edgeFactor(-200f, 0f, 1000f, zone))
        assertEquals(0f, edgeFactor(1200f, 0f, 1000f, zone))
    }
}
