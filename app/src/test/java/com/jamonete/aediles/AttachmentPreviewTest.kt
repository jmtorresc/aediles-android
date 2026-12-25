package com.jamonete.aediles

import com.jamonete.aediles.data.safeFileName
import com.jamonete.aediles.ui.card.PreviewKind
import com.jamonete.aediles.ui.card.previewKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentPreviewTest {
    @Test
    fun `previsualiza imagenes, PDF y textos cortos`() {
        assertEquals(PreviewKind.Image, previewKind("image/webp", 10))
        assertEquals(PreviewKind.Pdf, previewKind("application/pdf", 10))
        assertEquals(PreviewKind.Text, previewKind("text/csv", 10))
        assertEquals(PreviewKind.None, previewKind("text/plain", 1024 * 1024 + 1))
        assertEquals(PreviewKind.None, previewKind("application/zip", 10))
        assertEquals(PreviewKind.None, previewKind(null, null))
    }

    @Test
    fun `el nombre del fichero no puede salir de su carpeta`() {
        assertEquals("Informe final.pdf", safeFileName("Informe final.pdf"))
        assertEquals("_.._.bashrc", safeFileName("../../.bashrc"))
        assertEquals("oculto", safeFileName(".oculto"))
        assertEquals("a_b_c.txt", safeFileName("a\nb/c.txt"))
        assertEquals("attachment", safeFileName("..."))
        val long = safeFileName("ñ".repeat(300) + ".pdf")
        assertTrue(long.toByteArray().size <= 200 && long.endsWith("ñ.pdf"))
    }
}
