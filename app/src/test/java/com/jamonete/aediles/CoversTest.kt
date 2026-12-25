package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Board
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.CoverImages
import java.io.File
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

/** Portadas con imagen (docs/personalizacion.md#portadas-con-imagen): lectura del modelo y caché. */
class CoversTest {
    @get:Rule val folder = TemporaryFolder()

    private val cardId = "01a282f9-1ecc-75fc-8e0c-82db86d4cefb"
    private val imageId = "01a28329-b1bb-72d9-b9ff-a571d0507294"

    private fun card(cover: String): Card = AppJson.decodeFromString(
        Card.serializer(),
        """{"id":"$cardId","board_id":"b","list_id":"l","title":"T","position":"a0","cover":$cover}""",
    )

    @Test
    fun `lee la portada de imagen, su tamaño y la de color`() {
        val image = card("""{"attachment_id":"$imageId","size":"full"}""")
        assertEquals(imageId, image.coverAttachmentId)
        assertEquals("full", image.coverSize)
        assertNull(image.coverColor)

        val color = card("""{"color":"red"}""")
        assertNull(color.coverAttachmentId)
        assertEquals("red", color.coverColor)
        assertEquals("normal", color.coverSize)

        // Sin portada, con un tamaño desconocido o con un id que no es un UUID
        assertNull(card("null").coverAttachmentId)
        assertEquals("normal", card("""{"attachment_id":"$imageId","size":"huge"}""").coverSize)
        assertNull(card("""{"attachment_id":"../../etc/passwd"}""").coverAttachmentId)
    }

    @Test
    fun `lee el ajuste de portadas del tablero y por defecto las enseña`() {
        val hidden = AppJson.decodeFromString(Board.serializer(), """{"id":"b","workspace_id":"w","name":"B","settings":{"show_covers":false,"members_can_invite":true}}""")
        assertFalse(hidden.settings.showCovers)
        val plain = AppJson.decodeFromString(Board.serializer(), """{"id":"b","workspace_id":"w","name":"B"}""")
        assertTrue(plain.settings.showCovers)
    }

    @Test
    fun `descarga cada portada una vez, la guarda por adjunto y borra las que sobran`() = runBlocking {
        val dir = File(folder.root, "covers")
        var downloads = 0
        val covers = CoverImages(dir) { _, _ ->
            downloads++
            delay(20)
            byteArrayOf(1, 2, 3)
        }
        // Dos tarjetas (la original y su espejo) piden la misma portada a la vez
        val files = listOf(async { covers.file(cardId, imageId) }, async { covers.file(cardId, imageId) }).awaitAll()
        assertEquals(1, downloads)
        assertArrayEquals(byteArrayOf(1, 2, 3), files[0]!!.readBytes())
        assertEquals(files[0], files[1])
        // Lo guardado se reutiliza
        covers.file(cardId, imageId)
        assertEquals(1, downloads)

        covers.keepOnly(emptySet())
        assertFalse(files[0]!!.exists())
    }

    @Test
    fun `sin conexión o sin acceso no deja nada a medias y no acepta ids raros`() = runBlocking {
        val dir = File(folder.root, "covers")
        val covers = CoverImages(dir) { _, _ -> throw ApiException.Http(404, "not found") }
        assertNull(covers.file(cardId, imageId))
        assertNull(covers.file(cardId, "../x"))
        assertTrue(dir.listFiles().isNullOrEmpty())
    }
}
