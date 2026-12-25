package com.jamonete.aediles

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import com.jamonete.aediles.ui.common.Markdown
import com.jamonete.aediles.ui.common.continueList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El Markdown no interpreta HTML y solo enlaza esquemas seguros (docs/seguridad.md). */
class MarkdownTest {
    private fun render(text: String) = Markdown.render(text, Color.Blue)

    @Test
    fun rendersTextListsAndHeadings() {
        assertEquals("Hola mundo y más", render("Hola **mundo** y *más*").text)
        assertEquals("• uno\n• dos", render("- uno\n- dos").text)
        assertEquals("1. uno\n2. dos", render("1. uno\n2. dos").text)
        assertEquals("☑ hecho\n☐ pendiente".replace("\n", "\n• ").let { "• $it" }, render("- [x] hecho\n- [ ] pendiente").text)
    }

    @Test
    fun separatesBlocksWithOneBlankLine() {
        assertEquals("Uno.\n\n• a\n• b\n\nDos.", render("Uno.\n\n- a\n- b\n\nDos.").text)
        assertEquals("Título\n\nTexto", render("# Título\n\nTexto").text)
    }

    @Test
    fun showsHtmlAsText() {
        assertEquals("<script>alert(1)</script>", render("<script>alert(1)</script>").text)
    }

    @Test
    fun linksOnlySafeSchemes() {
        val safe = render("[web](https://example.org)")
        val links = safe.getLinkAnnotations(0, safe.length)
        assertEquals("https://example.org", (links.single().item as LinkAnnotation.Url).url)
        val unsafe = render("[x](javascript:alert(1))")
        assertTrue(unsafe.getLinkAnnotations(0, unsafe.length).isEmpty())
        assertNull(Markdown.safeLink("file:///etc/passwd"))
    }

    @Test
    fun underlinesOnlyMatchingTags() {
        fun underlined(text: String) = render(text).let { out ->
            out.spanStyles.filter { it.item.textDecoration == TextDecoration.Underline }.map { out.text.substring(it.start, it.end) }
        }
        assertEquals("un texto así", render("un <u>texto</u> así").text)
        assertEquals(listOf("texto así"), underlined("un <u>texto **así**</u> y"))
        assertEquals("sin cerrar <u>a", render("sin cerrar <u>a").text)
        assertEquals("<u>a b</u>", render("**<u>a** b</u>").text)
        assertEquals("<u>a</u>", render("`<u>a</u>`").text)
    }

    /** La caja de edición pinta el texto sin cambiarlo. */
    @Test
    fun highlightsWithoutChangingTheText() {
        val source = "# Año\n\nuna **negrita** y [web](https://e.org)\n\n- [x] hecho\n2. <u>dos</u>"
        val out = Markdown.highlight(source, Color.Blue, Color.Gray)
        assertEquals(source, out.text)
        fun pieces(match: (SpanStyle) -> Boolean) = out.spanStyles.filter { match(it.item) }.map { source.substring(it.start, it.end) }
        assertEquals(listOf("# Año", "**negrita**"), pieces { it.fontWeight == FontWeight.Bold })
        assertEquals(listOf("[web](https://e.org)"), pieces { it.color == Color.Blue })
        assertEquals(listOf("dos"), pieces { it.textDecoration == TextDecoration.Underline })
        assertEquals(setOf("# ", "**", "[", "](https://e.org)", "- [x]", "2.", "<u>", "</u>"), pieces { it.color == Color.Gray }.toSet())
    }

    @Test
    fun continuesListsWhenPressingEnter() {
        fun value(text: String, cursor: Int = text.length) = TextFieldValue(text, TextRange(cursor))
        assertEquals(value("- uno\n- "), continueList(value("- uno"), value("- uno\n")))
        assertEquals(value("- uno\n\n"), continueList(value("- uno\n- "), value("- uno\n- \n")))
        // Pegar varias líneas o escribir otra cosa no se toca
        assertEquals(value("- uno\na"), continueList(value("- uno"), value("- uno\na")))
        assertEquals(value("- unoa"), continueList(value("- uno"), value("- unoa")))
    }
}
