package com.jamonete.aediles

import com.jamonete.aediles.core.FormattedText
import com.jamonete.aediles.core.TextFormat
import com.jamonete.aediles.core.TextFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Los mismos casos que `format.rs` del escritorio: las dos aplicaciones escriben el mismo Markdown. */
class TextFormatTest {
    /** Texto con la selección entre `[[` y `]]` (o el cursor en `||`). */
    private fun parse(source: String): Triple<String, Int, Int> {
        val cursor = source.indexOf("||")
        if (cursor >= 0) return Triple(source.removeRange(cursor, cursor + 2), cursor, cursor)
        val start = source.indexOf("[[")
        val end = source.indexOf("]]", start)
        return Triple(source.removeRange(end, end + 2).removeRange(start, start + 2), start, end - 2)
    }

    private fun show(result: FormattedText): String = with(result) {
        if (start == end) text.replaceRange(start, start, "||") else text.replaceRange(end, end, "]]").replaceRange(start, start, "[[")
    }

    private fun run(source: String, format: TextFormat): String =
        parse(source).let { (text, start, end) -> show(TextFormatter.apply(text, start, end, format)) }

    private fun enter(source: String): String? = parse(source).let { (text, cursor, _) -> TextFormatter.continueList(text, cursor)?.let(::show) }

    @Test
    fun `marca y desmarca lo seleccionado`() {
        assertEquals("una **[[palabra]]** más", run("una [[palabra]] más", TextFormat.Bold))
        assertEquals("una [[palabra]] más", run("una **[[palabra]]** más", TextFormat.Bold))
        assertEquals("una [[palabra]] más", run("una [[**palabra**]] más", TextFormat.Bold))
        assertEquals("**[[hola]]** mundo", run("[[hola ]]mundo", TextFormat.Bold))
        assertEquals("<u>[[año]]</u>", run("[[año]]", TextFormat.Underline))
        assertEquals("[[año]]", run("<u>[[año]]</u>", TextFormat.Underline))
        assertEquals("~~[[x]]~~", run("[[x]]", TextFormat.Strikethrough))
        assertEquals("`[[x]]`", run("[[x]]", TextFormat.Code))
        assertEquals("[[  ]]", run("[[  ]]", TextFormat.Bold))
    }

    @Test
    fun `distingue la negrita de la cursiva`() {
        assertEquals("***[[x]]***", run("**[[x]]**", TextFormat.Italic))
        assertEquals("**[[x]]**", run("***[[x]]***", TextFormat.Italic))
        assertEquals("*[[x]]*", run("***[[x]]***", TextFormat.Bold))
        assertEquals("***[[x]]***", run("*[[x]]*", TextFormat.Bold))
        assertEquals("[[x]]", run("*[[x]]*", TextFormat.Italic))
    }

    @Test
    fun `sin seleccion usa la palabra del cursor`() {
        assertEquals("una **pala||bra**", run("una pala||bra", TextFormat.Bold))
        assertEquals("una pala||bra", run("una **pala||bra**", TextFormat.Bold))
        assertEquals("*fin||*", run("fin||", TextFormat.Italic))
        assertEquals("*||fin*", run("||fin", TextFormat.Italic))
        assertEquals("a **||** b", run("a || b", TextFormat.Bold))
        assertEquals("a || b", run("a **||** b", TextFormat.Bold))
        assertEquals("<u>||</u>", run("||", TextFormat.Underline))
    }

    @Test
    fun `marca cada linea detras de su viñeta`() {
        assertEquals("- **[[uno**\n\n- **dos]]**", run("[[- uno\n\n- dos]]", TextFormat.Bold))
        assertEquals("- [[uno\n\n- dos]]", run("- **[[uno**\n\n- **dos]]**", TextFormat.Bold))
        assertEquals("[[**uno**\n**dos]]**", run("[[**uno**\ndos]]", TextFormat.Bold))
    }

    @Test
    fun `hace y deshace listas`() {
        assertEquals("- [[uno\n- dos]]", run("[[uno\ndos]]", TextFormat.Bullets))
        assertEquals("[[uno\ndos]]", run("- [[uno\n- dos]]", TextFormat.Bullets))
        assertEquals("1. [[uno\n2. dos]]", run("- [[uno\n- dos]]", TextFormat.Numbers))
        assertEquals("- [ ] [[uno\n- [ ] dos]]", run("1. [[uno\n2. dos]]", TextFormat.Tasks))
        assertEquals("- hecho||", run("- [x] hecho||", TextFormat.Bullets))
        assertEquals("1. uno\n2. dos||", run("1. uno\ndos||", TextFormat.Numbers))
        assertEquals("- ||", run("||", TextFormat.Bullets))
        assertEquals("a\n- [ ] ||", run("a\n||", TextFormat.Tasks))
        assertEquals("- [[uno\n]]dos", run("[[uno\n]]dos", TextFormat.Bullets))
        assertEquals("- [[uno\n\n- dos]]", run("[[uno\n\ndos]]", TextFormat.Bullets))
        assertEquals("> - uno||", run("> uno||", TextFormat.Bullets))
        assertEquals("  - uno||", run("  uno||", TextFormat.Bullets))
    }

    @Test
    fun `cambia titulos y citas`() {
        assertEquals("# Título||", run("Título||", TextFormat.Heading(1)))
        assertEquals("## Título||", run("# Título||", TextFormat.Heading(2)))
        assertEquals("Título||", run("## Título||", TextFormat.Heading(2)))
        assertEquals("Tít||ulo", run("### Tít||ulo", TextFormat.Heading(0)))
        assertEquals("- uno||", run("- uno||", TextFormat.Heading(0)))
        assertEquals("> [[uno\n>\n> dos]]", run("[[uno\n\ndos]]", TextFormat.Quote))
        assertEquals("[[uno\n\ndos]]", run("> [[uno\n>\n> dos]]", TextFormat.Quote))
        assertEquals("# #42||", run("#42||", TextFormat.Heading(1)))
    }

    @Test
    fun `hace enlaces y bloques de codigo`() {
        assertEquals("ver [la web]([[https://]])", run("ver [[la web]]", TextFormat.Link))
        assertEquals("[[[https://example.org/a]]](https://example.org/a)", run("[[https://example.org/a]]", TextFormat.Link))
        assertEquals("a [||](https://) b", run("a || b", TextFormat.Link))
        assertEquals("```\n[[a\nb]]\n```", run("[[a\nb]]", TextFormat.Code))
        assertEquals("x\n[[a\nb]]\ny", run("x\n```\n[[a\nb]]\n```\ny", TextFormat.Code))
    }

    @Test
    fun `continua y termina las listas con Intro`() {
        assertEquals("- uno\n- ||", enter("- uno||"))
        assertEquals("- uno\n- ||dos", enter("- uno||dos"))
        assertEquals("  9. nueve\n  10. ||", enter("  9. nueve||"))
        assertEquals("* [x] hecho\n* [ ] ||", enter("* [x] hecho||"))
        assertEquals("> cita\n> ||", enter("> cita||"))
        assertEquals("- uno\n\n||", enter("- uno\n- ||"))
        assertNull(enter("texto||"))
        assertNull(enter("# Título||"))
        assertNull(enter("||- uno"))
    }
}
