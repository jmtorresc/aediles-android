package com.jamonete.aediles.core

/** Formato que se pone con un botón; si lo seleccionado ya lo tiene, se quita. */
sealed interface TextFormat {
    /** Título de nivel 1 a 6; 0 es texto normal. */
    data class Heading(val level: Int) : TextFormat
    data object Bold : TextFormat
    data object Italic : TextFormat
    /** Markdown no tiene subrayado: `<u>…</u>`, la única etiqueta que se interpreta. */
    data object Underline : TextFormat
    data object Strikethrough : TextFormat
    data object Code : TextFormat
    data object Link : TextFormat
    data object Bullets : TextFormat
    data object Numbers : TextFormat
    data object Tasks : TextFormat
    data object Quote : TextFormat
}

/** Texto ya cambiado, con lo que queda seleccionado (`start` y `end` iguales: el cursor). */
data class FormattedText(val text: String, val start: Int, val end: Int)

/**
 * Edición de Markdown con botones, para quien no lo conoce (docs/personalizacion.md#editor-de-texto):
 * pone y quita negritas, títulos, listas, citas, código y enlaces sobre el texto seleccionado.
 * Es la misma lógica que `core/src/format.rs` del escritorio, con las mismas pruebas.
 */
object TextFormatter {
    /** Aplica [format] a lo seleccionado (o a la palabra o la línea del cursor). */
    fun apply(text: String, selectionStart: Int, selectionEnd: Int, format: TextFormat): FormattedText {
        val start = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
        val end = maxOf(selectionStart, selectionEnd).coerceIn(0, text.length)
        return when (format) {
            TextFormat.Bold -> inline(text, start, end, "**", "**")
            TextFormat.Italic -> inline(text, start, end, "*", "*")
            TextFormat.Underline -> inline(text, start, end, "<u>", "</u>")
            TextFormat.Strikethrough -> inline(text, start, end, "~~", "~~")
            TextFormat.Code -> if ('\n' in text.substring(start, end)) codeBlock(text, start, end) else inline(text, start, end, "`", "`")
            TextFormat.Link -> link(text, start, end)
            TextFormat.Quote -> quote(text, start, end)
            is TextFormat.Heading, TextFormat.Bullets, TextFormat.Numbers, TextFormat.Tasks -> block(text, start, end, format)
        }
    }

    /**
     * Intro al final de un elemento de lista o de una cita: la línea nueva sigue la lista, y en un
     * elemento vacío la termina. `null` si no hay nada que continuar.
     */
    fun continueList(text: String, position: Int): FormattedText? {
        val cursor = position.coerceIn(0, text.length)
        val row = lineAt(text, cursor)
        val line = Line.parse(text.substring(row.from, row.to))
        val content = row.from + line.base + line.markerLength
        val base = text.substring(row.from, row.from + line.base)
        if (cursor < content || line.marker is Marker.Heading || (line.marker == Marker.None && '>' !in base)) return null
        if (text.substring(content, row.to).isBlank()) {
            // Con una línea en blanco: sin ella, lo siguiente seguiría siendo del último elemento
            return FormattedText(text.replaceRange(row.from, row.to, "\n"), row.from + 1, row.from + 1)
        }
        val next = when (val marker = line.marker) {
            is Marker.Number -> marker.copy(number = marker.number + 1)
            is Marker.Task -> marker.copy(done = false)
            else -> marker
        }
        val insert = "\n$base${next.text}"
        return FormattedText(text.replaceRange(cursor, cursor, insert), cursor + insert.length, cursor + insert.length)
    }

    // ---- Formato dentro de la línea ----

    private data class Span(val from: Int, val to: Int)

    /** Sustitución suelta: en [at], quitar [remove] caracteres y poner [insert]. */
    private class Op(val at: Int, val remove: Int, val insert: String)

    private fun inline(text: String, start: Int, end: Int, open: String, close: String): FormattedText {
        val collapsed = start == end
        val target = if (collapsed) wordAt(text, start) else Span(start, end)
        if (target.from == target.to) {
            // Nada que marcar: las marcas, con el cursor dentro (o fuera, si ya estaban vacías)
            marked(text, target, open, close)?.let { (outer, _) ->
                return FormattedText(text.removeRange(outer.from, outer.to), outer.from, outer.from)
            }
            val caret = target.from + open.length
            return FormattedText(text.replaceRange(target.from, target.to, open + close), caret, caret)
        }
        // Las marcas no pasan de una línea a otra: cada línea lleva las suyas, tras su viñeta o título
        val pieces = lines(text, target.from, target.to).mapNotNull { row ->
            val line = Line.parse(text.substring(row.from, row.to))
            trim(text, maxOf(target.from, row.from + line.base + line.markerLength), minOf(target.to, row.to))
        }
        val found = pieces.map { marked(text, it, open, close) }
        val ops = mutableListOf<Op>()
        if (pieces.isNotEmpty() && found.all { it != null }) {
            found.filterNotNull().forEach { (outer, inner) ->
                ops += Op(outer.from, inner.from - outer.from, "")
                ops += Op(inner.to, outer.to - inner.to, "")
            }
        } else {
            pieces.zip(found).filter { it.second == null }.forEach { (piece, _) ->
                ops += Op(piece.from, 0, open)
                ops += Op(piece.to, 0, close)
            }
        }
        if (collapsed) return build(text, ops, start, start == target.from, start, start == target.from)
        // Seleccionado lo de dentro, sin los espacios de los lados: otra pulsación lo deshace
        return build(text, ops, pieces.firstOrNull()?.from ?: start, true, pieces.lastOrNull()?.to ?: end, false)
    }

    /** Si [piece] ya lleva las marcas (dentro, justo fuera o una de cada): el trozo con ellas y sin ellas. */
    private fun marked(text: String, piece: Span, open: String, close: String): Pair<Span, Span>? {
        val (a, b) = piece
        val inside = text.substring(a, b)
        if (open[0] == '*') {
            // `*` y `**` comparten signo: cuenta cuántos hay seguidos (1 cursiva, 2 negrita, 3 las dos)
            val leading = inside.takeWhile { it == '*' }.length
            val trailing = inside.takeLastWhile { it == '*' }.length
            if (leading == b - a && a < b) return null
            val inner = Span(a + leading, b - trailing)
            val before = leading + text.substring(0, a).takeLastWhile { it == '*' }.length
            val after = trailing + text.substring(b).takeWhile { it == '*' }.length
            val count = minOf(before, after)
            val has = if (open.length == 2) count >= 2 else count == 1 || count >= 3
            return if (has) Span(inner.from - open.length, inner.to + close.length) to inner else null
        }
        val from = when {
            inside.startsWith(open) -> a + open.length
            text.substring(0, a).endsWith(open) -> a
            else -> return null
        }
        val to = when {
            inside.endsWith(close) -> b - close.length
            text.startsWith(close, b) -> b
            else -> return null
        }
        return if (from < to || a == b) Span(from - open.length, to + close.length) to Span(from, to) else null
    }

    private fun link(text: String, start: Int, end: Int): FormattedText {
        val target = if (start == end) wordAt(text, start) else trim(text, start, end) ?: Span(start, end)
        val raw = text.substring(target.from, target.to)
        if (Regex("(https?://|mailto:)\\S+", RegexOption.IGNORE_CASE).matches(raw)) {
            // Una dirección: queda de destino, y seleccionado el texto para cambiarlo
            return FormattedText(text.replaceRange(target.from, target.to, "[$raw]($raw)"), target.from + 1, target.from + 1 + raw.length)
        }
        val label = raw.replace('\n', ' ')
        val address = "https://"
        val changed = text.replaceRange(target.from, target.to, "[$label]($address)")
        if (target.from == target.to) return FormattedText(changed, target.from + 1, target.from + 1)
        val at = target.from + label.length + 3
        return FormattedText(changed, at, at + address.length)
    }

    private fun codeBlock(text: String, start: Int, end: Int): FormattedText {
        val rows = lines(text, start, end)
        val from = rows.first().from
        val to = rows.last().to
        fun fence(at: Int) = lineAt(text, at).takeIf { text.startsWith("```", it.from) }
        val previous = if (from > 0) fence(from - 1) else null
        val next = if (to < text.length) fence(to + 1) else null
        val ops = if (previous != null && next != null) {
            listOf(Op(previous.from, from - previous.from, ""), Op(to, next.to - to, ""))
        } else {
            listOf(Op(from, 0, "```\n"), Op(to, 0, "\n```"))
        }
        return build(text, ops, from, true, to, false)
    }

    // ---- Formato de líneas enteras ----

    private fun block(text: String, start: Int, end: Int, format: TextFormat): FormattedText {
        val rows = targets(text, start, end)
        val parsed = rows.map { Line.parse(text.substring(it.from, it.to)) }
        val on = format != TextFormat.Heading(0) && parsed.all { it.marker.matches(format) }
        // Una lista numerada sigue la de la línea de arriba
        var number = rows.first().takeIf { it.from > 0 }?.let { lineAt(text, it.from - 1) }
            ?.let { Line.parse(text.substring(it.from, it.to)).marker as? Marker.Number }?.let { it.number + 1 } ?: 1
        val ops = rows.zip(parsed).mapNotNull { (row, line) ->
            val marker = when {
                on -> Marker.None
                format is TextFormat.Heading -> when {
                    format.level > 0 -> Marker.Heading(format.level.coerceAtMost(6))
                    line.marker is Marker.Heading -> Marker.None
                    else -> return@mapNotNull null
                }
                format == TextFormat.Bullets -> Marker.Bullet('-')
                format == TextFormat.Tasks -> Marker.Task('-', false)
                else -> Marker.Number(number++, '.')
            }
            Op(row.from + line.base, line.markerLength, marker.text)
        }
        return build(text, ops, start, true, end, true)
    }

    private fun quote(text: String, start: Int, end: Int): FormattedText {
        val rows = lines(text, start, end)
        val marks = rows.map { row -> Regex("^( *)(> ?)").find(text.substring(row.from, row.to)) }
        val ops = if (marks.all { it != null }) {
            rows.zip(marks.filterNotNull()).map { (row, mark) -> Op(row.from + mark.groupValues[1].length, mark.groupValues[2].length, "") }
        } else {
            rows.zip(marks).filter { it.second == null }.map { (row, _) -> Op(row.from, 0, if (row.from == row.to && rows.size > 1) ">" else "> ") }
        }
        return build(text, ops, start, true, end, true)
    }

    /** Viñeta, número, casilla o título con el que empieza una línea. */
    private sealed interface Marker {
        val text: String

        data object None : Marker { override val text = "" }
        data class Heading(val level: Int) : Marker { override val text get() = "#".repeat(level) + " " }
        data class Bullet(val bullet: Char) : Marker { override val text get() = "$bullet " }
        data class Number(val number: Int, val delimiter: Char) : Marker { override val text get() = "$number$delimiter " }
        data class Task(val bullet: Char, val done: Boolean) : Marker { override val text get() = "$bullet [${if (done) 'x' else ' '}] " }

        fun matches(format: TextFormat): Boolean = when (this) {
            is Heading -> format == TextFormat.Heading(level)
            is Bullet -> format == TextFormat.Bullets
            is Number -> format == TextFormat.Numbers
            is Task -> format == TextFormat.Tasks
            None -> false
        }
    }

    /** Principio de una línea: sangría y citas ([base]), y su marca con el espacio que la sigue. */
    private class Line(val base: Int, val marker: Marker, val markerLength: Int) {
        companion object {
            private val HEADING = Regex("^(#{1,6}) ")
            private val TASK = Regex("^([-*+]) \\[([ xX])] ")
            private val BULLET = Regex("^([-*+]) ")
            private val NUMBER = Regex("^(\\d{1,9})([.)]) ")

            fun parse(line: String): Line {
                val base = line.takeWhile { it == ' ' || it == '>' }.length
                val rest = line.substring(base)
                HEADING.find(rest)?.let { return Line(base, Marker.Heading(it.groupValues[1].length), it.value.length) }
                TASK.find(rest)?.let { return Line(base, Marker.Task(it.groupValues[1][0], it.groupValues[2] != " "), it.value.length) }
                BULLET.find(rest)?.let { return Line(base, Marker.Bullet(it.groupValues[1][0]), it.value.length) }
                NUMBER.find(rest)?.let { return Line(base, Marker.Number(it.groupValues[1].toInt(), it.groupValues[2][0]), it.value.length) }
                return Line(base, Marker.None, 0)
            }
        }
    }

    // ---- Utilidades ----

    /** Línea (sin su salto) en la que está una posición. */
    private fun lineAt(text: String, at: Int): Span =
        Span(text.lastIndexOf('\n', at - 1) + 1, text.indexOf('\n', at).let { if (it < 0) text.length else it })

    /** Líneas que toca una selección. Si acaba justo al empezar una línea, esa no cuenta. */
    private fun lines(text: String, start: Int, end: Int): List<Span> {
        val last = if (end > start && text[end - 1] == '\n') end - 1 else end
        val out = mutableListOf(lineAt(text, start))
        while (out.last().to < last) out += lineAt(text, out.last().to + 1)
        return out
    }

    /** Las líneas con texto de la selección; si no hay ninguna, la primera (para empezar una lista). */
    private fun targets(text: String, start: Int, end: Int): List<Span> {
        val rows = lines(text, start, end)
        return rows.filter { text.substring(it.from, it.to).isNotBlank() }.ifEmpty { rows.take(1) }
    }

    /** La palabra en la que está el cursor (vacía si no toca ninguna). */
    private fun wordAt(text: String, at: Int): Span {
        fun word(c: Char) = c.isLetterOrDigit() || c == '_' || c.isSurrogate()
        return Span(at - text.substring(0, at).takeLastWhile(::word).length, at + text.substring(at).takeWhile(::word).length)
    }

    /** Sin los espacios de los lados; `null` si no queda nada. */
    private fun trim(text: String, start: Int, end: Int): Span? {
        if (start >= end) return null
        val piece = text.substring(start, end)
        val first = piece.indexOfFirst { !it.isWhitespace() }
        return if (first < 0) null else Span(start + first, start + piece.indexOfLast { !it.isWhitespace() } + 1)
    }

    /**
     * Hace las sustituciones (ordenadas y sin solaparse) y recoloca la selección. Donde se inserta
     * justo en una posición, [startAfter] y [endAfter] dicen si queda detrás de lo insertado.
     */
    private fun build(text: String, ops: List<Op>, start: Int, startAfter: Boolean, end: Int, endAfter: Boolean): FormattedText {
        fun place(at: Int, after: Boolean): Int = ops.fold(at) { moved, op ->
            when {
                at >= op.at + op.remove && (at > op.at || after) -> moved + op.insert.length - op.remove
                at > op.at || (at == op.at && after) -> moved + op.insert.length - (at - op.at)
                else -> moved
            }
        }
        val out = StringBuilder()
        var from = 0
        for (op in ops) {
            out.append(text, from, op.at).append(op.insert)
            from = op.at + op.remove
        }
        out.append(text, from, text.length)
        val (a, b) = place(start, startAfter) to place(end, endAfter)
        return FormattedText(out.toString(), minOf(a, b), maxOf(a, b))
    }
}
