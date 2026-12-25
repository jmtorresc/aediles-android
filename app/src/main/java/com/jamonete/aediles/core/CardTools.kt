package com.jamonete.aediles.core

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * Posponer el vencimiento de una tarjeta (docs/personalizacion.md#recordatorios-personales):
 * siempre conserva la hora del vencimiento (o las 9:00 si no tenía) en la zona del dispositivo.
 */
object Snooze {
    enum class Option {
        /** Mañana (desde hoy). */
        Tomorrow,

        /** El lunes que viene (si hoy es lunes, el de la semana próxima). */
        Monday,

        /** Una semana más tarde que el vencimiento, o que hoy si ya pasó. */
        Week,

        /** Un día más tarde que el vencimiento (el aviso «Posponer un día»), y como poco mañana. */
        Day,
    }

    private val DEFAULT_TIME: LocalTime = LocalTime.of(9, 0)

    fun next(option: Option, due: Instant?, now: Instant, zone: ZoneId): Instant {
        val today = now.atZone(zone).toLocalDate()
        val dueZoned = due?.atZone(zone)
        val time = dueZoned?.toLocalTime()?.withNano(0) ?: DEFAULT_TIME
        fun at(date: java.time.LocalDate): Instant = ZonedDateTime.of(date, time, zone).toInstant()
        return when (option) {
            Option.Tomorrow -> at(today.plusDays(1))
            Option.Monday -> at(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)))
            Option.Week -> at((dueZoned?.toLocalDate()?.takeIf { due.isAfter(now) } ?: today).plusDays(7))
            Option.Day -> {
                val later = dueZoned?.plusDays(1)?.toInstant()
                if (later != null && later.isAfter(now)) later else at(today.plusDays(1))
            }
        }
    }
}

/** Opciones rápidas del recordatorio personal, en la zona del dispositivo. */
object ReminderPresets {
    enum class Option { InOneHour, ThisEvening, TomorrowMorning, NextMonday }

    /** Las que tienen sentido ahora: «Esta tarde» solo antes de las 17:00. */
    fun available(now: Instant, zone: ZoneId): List<Option> =
        Option.entries.filter { it != Option.ThisEvening || now.atZone(zone).hour < 17 }

    fun at(option: Option, now: Instant, zone: ZoneId): Instant {
        val today = now.atZone(zone).toLocalDate()
        fun at(date: java.time.LocalDate, hour: Int) = ZonedDateTime.of(date, LocalTime.of(hour, 0), zone).toInstant()
        return when (option) {
            // A la hora en punto (sin segundos), como lo elegiría una persona
            Option.InOneHour -> now.plus(Duration.ofHours(1)).let { Instant.ofEpochSecond(it.epochSecond / 60 * 60) }
            Option.ThisEvening -> at(today, 18)
            Option.TomorrowMorning -> at(today.plusDays(1), 9)
            Option.NextMonday -> at(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)), 9)
        }
    }
}

/** Diferencia por líneas entre dos textos (historial de la descripción), sin dependencias. */
object LineDiff {
    enum class Kind { Same, Added, Removed }

    data class Line(val kind: Kind, val text: String)

    /** Más allá de este tamaño (líneas × líneas) no se busca la mínima: todo fuera, todo dentro. */
    private const val MAX_CELLS = 1_000_000

    /** Cómo se pasa de [old] a [new]: las líneas comunes, las quitadas y las añadidas, en orden. */
    fun diff(old: String, new: String): List<Line> {
        val a = if (old.isEmpty()) emptyList() else old.split('\n')
        val b = if (new.isEmpty()) emptyList() else new.split('\n')
        if (a.size.toLong() * b.size > MAX_CELLS) {
            return a.map { Line(Kind.Removed, it) } + b.map { Line(Kind.Added, it) }
        }
        // Subsecuencia común más larga desde el final
        val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) {
            for (j in b.indices.reversed()) {
                lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
        val out = mutableListOf<Line>()
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> { out += Line(Kind.Same, a[i]); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> { out += Line(Kind.Removed, a[i]); i++ }
                else -> { out += Line(Kind.Added, b[j]); j++ }
            }
        }
        while (i < a.size) out += Line(Kind.Removed, a[i++])
        while (j < b.size) out += Line(Kind.Added, b[j++])
        return out
    }
}

/** Comentarios agrupados en hilos (docs/personalizacion.md#comentarios). */
object CommentThreads {
    data class Thread(val root: Comment, val replies: List<Comment>)

    /**
     * Hilos del más reciente al más antiguo (por su raíz), con las respuestas en orden de
     * llegada. Una respuesta cuya raíz no está (borrada) se muestra como un hilo propio.
     */
    fun group(comments: List<Comment>): List<Thread> {
        val ids = comments.map { it.id }.toSet()
        val replies = comments.filter { it.parentId != null && it.parentId in ids }.groupBy { it.parentId!! }
        return comments.filter { it.parentId == null || it.parentId !in ids }
            .sortedWith(compareByDescending<Comment> { it.createdAt.orEmpty() }.thenByDescending { it.id })
            .map { root -> Thread(root, replies[root.id].orEmpty().sortedWith(compareBy<Comment> { it.createdAt.orEmpty() }.thenBy { it.id })) }
    }

    /** El comentario fijado de una tarjeta (el más reciente si por un momento hubiera dos). */
    fun pinned(comments: List<Comment>): Comment? = comments.filter { it.pinnedAt != null }.maxByOrNull { it.pinnedAt.orEmpty() }
}

/**
 * Imágenes adjuntas dentro del texto (docs/personalizacion.md#imágenes-en-el-texto): una línea que
 * solo tiene `![texto](attachment:<uuid>)` se muestra como la imagen, si es un adjunto de imagen
 * de esa tarjeta; lo demás es Markdown normal. Nunca se cargan direcciones externas.
 */
object TextImages {
    sealed interface Part {
        data class Markdown(val source: String) : Part
        data class Image(val attachmentId: String, val alt: String, val source: String) : Part
    }

    private val REFERENCE = Regex("""^\s{0,3}!\[([^\]\n]*)]\(attachment:([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\)\s*$""")
    private val FENCE = Regex("""^\s{0,3}(```|~~~)""")

    /** El adjunto y su texto si [line] es solo una referencia a una imagen. */
    fun reference(line: String): Pair<String, String>? =
        REFERENCE.matchEntire(line)?.let { it.groupValues[2].lowercase() to it.groupValues[1] }

    /** Trocea [source] en Markdown e imágenes (fuera de los bloques de código). */
    fun split(source: String): List<Part> {
        val parts = mutableListOf<Part>()
        val buffer = StringBuilder()
        var fenced = false
        fun flush() {
            if (buffer.isNotBlank()) parts += Part.Markdown(buffer.toString().trim('\n'))
            buffer.clear()
        }
        for (line in source.split('\n')) {
            if (FENCE.containsMatchIn(line)) fenced = !fenced
            val ref = if (fenced) null else reference(line)
            if (ref != null) {
                flush()
                parts += Part.Image(ref.first, ref.second, line.trim())
            } else {
                buffer.append(line).append('\n')
            }
        }
        flush()
        return parts
    }

    /** Si el texto tiene alguna referencia a una imagen adjunta. */
    fun hasImages(source: String): Boolean = split(source).any { it is Part.Image }

    /** Referencia a una imagen adjunta, con su nombre como texto alternativo (sin corchetes). */
    fun markdown(attachmentId: String, name: String): String =
        "![${name.replace(Regex("[\\[\\]\\n]"), "").trim()}](attachment:$attachmentId)"

    /**
     * Inserta la referencia [ref] en [text] en la posición [cursor], en una línea propia.
     * Devuelve el texto nuevo y dónde queda el cursor (al final de la referencia).
     */
    fun insert(text: String, cursor: Int, ref: String): Pair<String, Int> {
        val at = cursor.coerceIn(0, text.length)
        val before = text.substring(0, at)
        val after = text.substring(at)
        val lead = if (before.isEmpty() || before.endsWith("\n")) "" else "\n"
        val trail = if (after.startsWith("\n")) "" else "\n"
        val inserted = lead + ref + trail
        return (before + inserted + after) to (before.length + lead.length + ref.length)
    }
}
