package com.jamonete.aediles

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Background
import com.jamonete.aediles.core.Board
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.BackgroundImages
import com.jamonete.aediles.data.gzip
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.isColorBackground
import com.jamonete.aediles.ui.common.normalizeHex
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Fondos de tablero (docs/personalizacion.md#fondos-de-tablero): paleta, color libre, imagen e importación comprimida. */
class BackgroundsTest {
    @get:Rule val folder = TemporaryFolder()

    private val blue = Color(0xFF1F6FB2)
    private val name = "0123456789abcdef0123456789abcdef"

    @Test
    fun `pinta colores libres, imágenes por su tono medio y lo desconocido en azul`() {
        assertEquals(Color(0xFF3A7BD5), Palette.backgroundColor("#3a7bd5"))
        assertEquals(Color(0xFF3A7BD5), Palette.backgroundColor("#3A7BD5"))
        assertEquals(SolidColor(Color(0xFF3A7BD5)), Palette.background("#3a7bd5"))
        assertEquals(blue, Palette.backgroundColor("blue"))
        assertEquals(Color(0xFFF29A6E), Palette.backgroundColor("gradient-dawn"))
        // Lo que no se entiende (de una versión más nueva, o mal formado) es azul
        for (odd in listOf("magenta", "#3a7bd", "#3a7bd5ff", "3a7bd5", "", null)) assertEquals(odd, blue, Palette.backgroundColor(odd))

        val image = Background(type = "image", value = name, color = "#3c3e40")
        assertEquals(Color(0xFF3C3E40), Palette.backgroundColor(image))
        assertEquals(SolidColor(Color(0xFF3C3E40)), Palette.background(image))
        assertEquals(blue, Palette.backgroundColor(image.copy(color = null)))
        assertEquals(Color(0xFFF29A6E), Palette.backgroundColor(Background(type = "gradient", value = "gradient-dawn")))
    }

    @Test
    fun `convierte colores a hexadecimal y sabe si son claros`() {
        assertEquals("#3a7bd5", Palette.toHex(Color(0xFF3A7BD5)))
        assertEquals("#000000", Palette.toHex(Color.Black))
        assertEquals("#3a7bd5", normalizeHex(" 3A7BD5 "))
        assertEquals("#3a7bd5", normalizeHex("#3a7bd5"))
        assertTrue(Palette.isLight(Color(0xFFFFEB3B)))
        assertFalse(Palette.isLight(blue))
        assertTrue(isColorBackground("teal") && isColorBackground("#ff66aa"))
        assertFalse(isColorBackground(name) || isColorBackground("image"))
    }

    @Test
    fun `lee el fondo de imagen del tablero y solo acepta nombres del servidor`() {
        val board = AppJson.decodeFromString(
            Board.serializer(),
            """{"id":"b1","workspace_id":"w1","name":"T","background":{"type":"image","value":"$name","color":"#3c3e40"}}""",
        )
        assertEquals(name, board.background.image)
        assertEquals("#3c3e40", board.background.color)
        assertNull(Background(type = "image", value = "../../secreto").image)
        assertNull(Background(type = "color", value = name).image)
        // Los tableros de antes, sin color
        assertNull(AppJson.decodeFromString(Board.serializer(), """{"id":"b1","workspace_id":"w1","name":"T","background":{"type":"color","value":"teal"}}""").background.color)
    }

    @Test
    fun `descarga cada imagen una vez y la guarda por su nombre`() = runBlocking {
        var downloads = 0
        val images = BackgroundImages(folder.root.resolve("fondos")) { boardId, image, thumbnail ->
            downloads++
            delay(20)
            "$boardId/$image/$thumbnail".toByteArray()
        }
        // A la vez desde varias pantallas: una sola descarga
        val files = (1..4).map { async { images.file("b1", name, thumbnail = true) } }.awaitAll()
        assertEquals(1, downloads)
        assertTrue(files.all { it != null && it == files.first() })
        assertArrayEquals("b1/$name/true".toByteArray(), files.first()!!.readBytes())
        images.file("b1", name, thumbnail = true)
        assertEquals(1, downloads)
        images.file("b1", name, thumbnail = false)
        assertEquals(2, downloads)

        // Un nombre que no es del servidor no llega a pedirse
        assertNull(images.file("b1", "../$name", thumbnail = false))
        assertEquals(2, downloads)

        // Se quedan solo las imágenes que siguen en uso
        images.keepOnly(emptySet())
        assertTrue(folder.root.resolve("fondos").listFiles()!!.isEmpty())
        images.file("b1", name, thumbnail = false)
        images.clear()
        assertFalse(folder.root.resolve("fondos").exists())
    }

    @Test
    fun `si la descarga falla no guarda nada y lo vuelve a intentar`() = runBlocking {
        var fail = true
        val images = BackgroundImages(folder.root) { _, _, _ ->
            if (fail) throw ApiException.Http(404, "Not Found") else byteArrayOf(7)
        }
        assertNull(images.file("b1", name, thumbnail = false))
        assertTrue(folder.root.listFiles()!!.isEmpty())
        fail = false
        assertArrayEquals(byteArrayOf(7), images.file("b1", name, thumbnail = false)!!.readBytes())
    }

    @Test
    fun `comprime la exportación de Trello con gzip`() {
        val json = """{"name":"Web","cards":[${(1..2000).joinToString(",") { """{"name":"Tarjeta $it"}""" }}]}""".toByteArray()
        val compressed = gzip(json)
        assertTrue(compressed.size * 5 < json.size)
        assertArrayEquals(json, GZIPInputStream(compressed.inputStream()).use { it.readBytes() })
    }
}
