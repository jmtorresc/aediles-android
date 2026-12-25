package com.jamonete.aediles.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.jamonete.aediles.data.Session
import java.net.URI
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser

/**
 * Markdown de descripciones y comentarios a texto de Compose, sin WebView ni HTML
 * (docs/seguridad.md): el HTML se muestra como texto, salvo `<u>…</u>` exacto, porque Markdown no
 * tiene subrayado, y solo se enlazan `http`, `https` y `mailto`. Las imágenes se muestran como enlace con su texto alternativo.
 */
object Markdown {
    private val parser = Parser.builder()
        .extensions(listOf(StrikethroughExtension.create(), TaskListItemsExtension.create()))
        .build()

    /** Con la posición de cada elemento en el texto (para `highlight`). */
    private val sourceParser = Parser.builder()
        .extensions(listOf(StrikethroughExtension.create(), TaskListItemsExtension.create()))
        .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
        .build()

    fun safeLink(url: String): String? = runCatching {
        val uri = URI(url.trim())
        if (uri.scheme?.lowercase() in setOf("http", "https", "mailto")) uri.toString() else null
    }.getOrNull()

    /** `#42`: el número de una tarjeta (docs/personalizacion.md#números-de-tarjeta), no dentro de palabras ni direcciones. */
    private val CARD_NUMBER = Regex("""(?<![\p{L}\p{N}_&#/])#(\d{1,9})(?![\p{L}\p{N}_])""")

    /** Los `#n` que resuelve [numberLinks] se enlazan a su tarjeta (sin salir de la aplicación). */
    fun render(source: String, linkColor: Color, numberLinks: CardNumberLinks? = null): AnnotatedString = buildAnnotatedString {
        val links = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
        var inLink = false
        fun appendText(text: String) {
            if (numberLinks == null || inLink) {
                append(text)
                return
            }
            var last = 0
            for (match in CARD_NUMBER.findAll(text)) {
                val open = numberLinks(match.groupValues[1].toInt()) ?: continue
                append(text.substring(last, match.range.first))
                val start = pushLink(LinkAnnotation.Clickable("card", links) { open() })
                append(match.value)
                pop(start)
                last = match.range.last + 1
            }
            append(text.substring(last))
        }
        // El constructor no devuelve su texto con toString(): se mira el texto acumulado
        fun endsWith(suffix: String) = toAnnotatedString().text.endsWith(suffix)
        fun blockBreak() {
            if (length > 0 && !endsWith("\n\n")) append(if (endsWith("\n")) "\n" else "\n\n")
        }
        val underlines = ArrayDeque<Pair<Node, Int>>()
        fun walk(node: Node, listDepth: Int, ordered: IntArray?) {
            var child = node.firstChild
            var number = (node as? OrderedList)?.markerStartNumber ?: 1
            while (child != null) {
                when (child) {
                    is Paragraph -> {
                        if (listDepth == 0) blockBreak()
                        walk(child, listDepth, null)
                    }
                    is Heading -> {
                        blockBreak()
                        val size = when (child.level) { 1 -> 22.sp; 2 -> 19.sp; else -> 16.sp }
                        val start = pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = size))
                        walk(child, listDepth, null)
                        pop(start)
                        append("\n")
                    }
                    is BulletList, is OrderedList -> {
                        if (listDepth == 0) blockBreak()
                        walk(child, listDepth + 1, null)
                        if (listDepth == 0 && !endsWith("\n")) append("\n")
                    }
                    is ListItem -> {
                        if (length > 0 && !endsWith("\n")) append("\n")
                        append("    ".repeat((listDepth - 1).coerceAtLeast(0)))
                        append(if (node is OrderedList) "${number++}. " else "• ")
                        walk(child, listDepth, null)
                    }
                    is TaskListItemMarker -> append(if (child.isChecked) "☑ " else "☐ ")
                    is BlockQuote -> {
                        blockBreak()
                        val start = pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        walk(child, listDepth, null)
                        pop(start)
                    }
                    is FencedCodeBlock, is IndentedCodeBlock -> {
                        blockBreak()
                        val literal = (child as? FencedCodeBlock)?.literal ?: (child as IndentedCodeBlock).literal
                        val start = pushStyle(SpanStyle(fontFamily = FontFamily.Monospace))
                        append(literal.trimEnd())
                        pop(start)
                        append("\n")
                    }
                    is ThematicBreak -> { blockBreak(); append("―――\n") }
                    is Text -> appendText(child.literal)
                    is Code -> {
                        val start = pushStyle(SpanStyle(fontFamily = FontFamily.Monospace))
                        append(child.literal)
                        pop(start)
                    }
                    is Emphasis -> {
                        val start = pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        walk(child, listDepth, null)
                        pop(start)
                    }
                    is StrongEmphasis -> {
                        val start = pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        walk(child, listDepth, null)
                        pop(start)
                    }
                    is Strikethrough -> {
                        val start = pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                        walk(child, listDepth, null)
                        pop(start)
                    }
                    is Link, is Image -> {
                        val destination = (child as? Link)?.destination ?: (child as Image).destination
                        val href = safeLink(destination)
                        if (href != null) {
                            val start = pushLink(LinkAnnotation.Url(href, links))
                            inLink = true
                            walk(child, listDepth, null)
                            inLink = false
                            pop(start)
                        } else {
                            walk(child, listDepth, null)
                        }
                    }
                    // Sin HTML: se muestra tal cual
                    is HtmlInline -> {
                        val close = underlineEnd(child)
                        if (close != null) {
                            underlines.addLast(close to pushStyle(SpanStyle(textDecoration = TextDecoration.Underline)))
                        } else if (underlines.lastOrNull()?.first === child) {
                            pop(underlines.removeLast().second)
                        } else {
                            append(child.literal)
                        }
                    }
                    is HtmlBlock -> { blockBreak(); append(child.literal.trimEnd()) }
                    is SoftLineBreak -> append(" ")
                    is HardLineBreak -> append("\n")
                    else -> walk(child, listDepth, ordered)
                }
                child = child.next
            }
        }
        walk(parser.parse(source), 0, null)
    }.trimEnd()

    /** El `</u>` que cierra este `<u>` dentro del mismo elemento; `null` si no lo es o está suelto. */
    private fun underlineEnd(node: HtmlInline): HtmlInline? {
        if (node.literal != "<u>") return null
        var next = node.next
        while (next != null) {
            if (next is HtmlInline && next.literal == "<u>") return null
            if (next is HtmlInline && next.literal == "</u>") return next
            next = next.next
        }
        return null
    }

    /**
     * El texto tal cual, pintado con su formato para la caja de edición: negrita en negrita, títulos
     * más grandes… y las marcas de Markdown con [markColor] (docs/personalizacion.md#editor-de-texto).
     */
    fun highlight(source: String, linkColor: Color, markColor: Color): AnnotatedString = buildAnnotatedString {
        append(source)
        val marks = mutableListOf<IntRange>()
        fun style(from: Int, to: Int, style: SpanStyle) {
            if (from < to) addStyle(style, from, to.coerceAtMost(source.length))
        }
        fun mark(from: Int, to: Int) {
            if (from < to) marks += from until to
        }
        fun Node.from(): Int? = sourceSpans.firstOrNull()?.inputIndex
        fun Node.to(): Int? = sourceSpans.lastOrNull()?.let { it.inputIndex + it.length }
        fun walk(node: Node) {
            val from = node.from()
            val to = node.to()
            if (from != null && to != null) {
                val inline = when (node) {
                    is Heading -> SpanStyle(fontWeight = FontWeight.Bold, fontSize = when (node.level) { 1 -> 21.sp; 2 -> 19.sp; else -> 17.sp })
                    is StrongEmphasis -> SpanStyle(fontWeight = FontWeight.Bold)
                    is Emphasis -> SpanStyle(fontStyle = FontStyle.Italic)
                    is Strikethrough -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    is Link, is Image -> SpanStyle(color = linkColor)
                    else -> null
                }
                if (inline != null) {
                    style(from, to, inline)
                    // Lo que el elemento tiene antes y después de su contenido son sus marcas
                    val first = node.firstChild?.from()
                    val last = node.lastChild?.to()
                    if (first != null && last != null) {
                        mark(from, first)
                        mark(last, to)
                    }
                }
                when (node) {
                    is Code -> {
                        val ticks = source.substring(from).takeWhile { it == '`' }.length
                        style(from, to, SpanStyle(fontFamily = FontFamily.Monospace))
                        mark(from, from + ticks)
                        mark(to - ticks, to)
                    }
                    is FencedCodeBlock, is IndentedCodeBlock -> style(from, to, SpanStyle(fontFamily = FontFamily.Monospace))
                    is BlockQuote -> {
                        style(from, to, SpanStyle(fontStyle = FontStyle.Italic))
                        node.sourceSpans.forEach { span ->
                            mark(span.inputIndex, span.inputIndex + source.substring(span.inputIndex).takeWhile { it == '>' || it == ' ' }.length)
                        }
                    }
                    // La viñeta o el número y, si la tiene, la casilla
                    is ListItem -> LIST_MARK.matchAt(source, from)?.let { mark(from, it.range.last + 1) }
                    is ThematicBreak -> mark(from, to)
                    is HtmlInline -> underlineEnd(node)?.let { close ->
                        val end = close.from() ?: return@let
                        style(to, end, SpanStyle(textDecoration = TextDecoration.Underline))
                        mark(from, to)
                        mark(end, close.to() ?: end)
                    }
                }
            }
            var child = node.firstChild
            while (child != null) {
                walk(child)
                child = child.next
            }
        }
        walk(sourceParser.parse(source))
        // Las últimas, para que manden sobre el color de los enlaces
        marks.forEach { style(it.first, it.last + 1, SpanStyle(color = markColor, fontWeight = FontWeight.Normal)) }
    }

    private val LIST_MARK = Regex("(?:[-*+]|\\d{1,9}[.)])(?: \\[[ xX]])?(?= )")

    private fun AnnotatedString.trimEnd(): AnnotatedString {
        var end = length
        while (end > 0 && this[end - 1].isWhitespace()) end--
        return subSequence(0, end)
    }
}

/** Resuelve el número de una tarjeta (`#42`) a la acción de abrirla, o null si no hay ninguna. */
typealias CardNumberLinks = (Int) -> (() -> Unit)?

/** Los números de las tarjetas de [boardId] en la réplica (también sin conexión). */
fun cardNumberLinks(session: Session, boardId: String?, open: (String) -> Unit): CardNumberLinks = { number ->
    boardId?.let { board -> session.replica.cards.values.firstOrNull { it.boardId == board && it.number == number }?.id }
        ?.let { id -> { open(id) } }
}

