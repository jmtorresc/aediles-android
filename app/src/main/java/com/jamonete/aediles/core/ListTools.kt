package com.jamonete.aediles.core

import java.time.Instant
import java.time.OffsetDateTime

/*
 * Herramientas de las listas del tablero (docs/personalizacion.md): ordenar sus tarjetas, el
 * filtro del tablero con sus atajos y la suma de los campos de número. Sin interfaz, para
 * probarlas aparte.
 */

/** Criterio para ordenar una lista. */
enum class ListSort { Due, Name, Created }

object ListTools {
    /**
     * Las tarjetas de una lista en el orden pedido: por vencimiento (las que no tienen, al final),
     * por nombre (sin distinguir mayúsculas ni tildes) o por fecha de creación (las más antiguas
     * primero). Los empates conservan el orden que ya tenían.
     */
    fun sorted(cards: List<Card>, by: ListSort): List<Card> = when (by) {
        ListSort.Due -> cards.sortedWith(compareBy<Card> { it.dueAt == null }.thenBy { it.dueAt?.let(::instant) })
        ListSort.Name -> cards.sortedBy { SearchQuery.normalize(it.title) }
        // Sin fecha (recién creada aquí) va al final; el id UUIDv7 desempata por orden de creación
        ListSort.Created -> cards.sortedWith(compareBy<Card> { it.createdAt == null }.thenBy { it.createdAt?.let(::instant) }.thenBy { it.id })
    }

    /**
     * Posiciones nuevas para [ordered], de arriba abajo: las que ya están en orden se quedan donde
     * están y solo se mueven las demás (las menos posibles), cada una entre sus vecinas.
     * Devuelve id → posición nueva, solo de las que cambian.
     */
    fun reorder(ordered: List<Card>): Map<String, String> {
        if (ordered.size < 2) return emptyMap()
        // Las que se quedan: la subsecuencia creciente más larga de las posiciones actuales
        val keep = longestIncreasing(ordered.map { it.position })
        val result = mutableMapOf<String, String>()
        var index = 0
        while (index < ordered.size) {
            if (index in keep) {
                index++
                continue
            }
            // Tramo de tarjetas que se mueven, entre dos que se quedan (o los extremos)
            val start = index
            while (index < ordered.size && index !in keep) index++
            val before = (start - 1).takeIf { it >= 0 }?.let { ordered[it].position }
            val after = ordered.getOrNull(index)?.position
            var previous = before
            for (i in start until index) {
                val position = FractionalIndex.positionBetween(previous, after)
                result[ordered[i].id] = position
                previous = position
            }
        }
        return result
    }

    /** Índices de una subsecuencia estrictamente creciente de longitud máxima (O(n log n)). */
    internal fun longestIncreasing(values: List<String>): Set<Int> {
        if (values.isEmpty()) return emptySet()
        val tails = mutableListOf<Int>()
        val parent = IntArray(values.size) { -1 }
        for (i in values.indices) {
            var low = 0
            var high = tails.size
            while (low < high) {
                val mid = (low + high) / 2
                if (values[tails[mid]] < values[i]) low = mid + 1 else high = mid
            }
            if (low > 0) parent[i] = tails[low - 1]
            if (low == tails.size) tails += i else tails[low] = i
        }
        val result = mutableSetOf<Int>()
        var at = tails.last()
        while (at >= 0) {
            result += at
            at = parent[at]
        }
        return result
    }

    /**
     * Suma de un campo de número en unas tarjetas, como la cuenta la API: sin las espejo (sus
     * valores son los de la original) ni las plantillas. `null` si ninguna tiene valor.
     */
    fun sum(cards: List<Card>, field: CustomField): Double? {
        var total = 0.0
        var any = false
        for (card in cards) {
            if (card.mirrorOfId != null || card.isTemplate) continue
            val value = Fields.asNumber(card.fieldValue(field.id)) ?: continue
            total += value
            any = true
        }
        // Sin decimales de más por la coma flotante (0,1 + 0,2 = 0,3)
        return if (any) Math.round(total * 1e6) / 1e6 else null
    }

    private fun instant(value: String): Instant? = runCatching { Instant.parse(value) }
        .recoverCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
}

/**
 * El filtro del tablero (docs/busqueda.md): la sintaxis de la búsqueda, con atajos que añaden o
 * quitan su filtro del texto. Se escriben en español, como los de la búsqueda, y se reconocen
 * escritos en cualquiera de los dos idiomas.
 */
object BoardFilter {
    private val TOKEN = Regex("""([^\s:"]+):(?:"([^"]*)"|(\S+))|"([^"]*)"|(\S+)""")

    /** «Lo mío»: `miembro:yo` o `member:me`. */
    fun hasMine(query: String): Boolean =
        SearchQuery.parse(query).members.any { SearchQuery.normalize(it) in ME }

    /** «Vencidas»: `es:vencida` o `vence:vencida` (y sus formas en inglés). */
    fun hasOverdue(query: String): Boolean = SearchQuery.parse(query).let { "overdue" in it.states || it.due == "overdue" }

    /** Si la etiqueta está en el filtro por su nombre (o por su color, si no tiene nombre). */
    fun hasLabel(query: String, label: Label): Boolean {
        val wanted = labelValue(label)
        return SearchQuery.parse(query).labels.any { SearchQuery.normalize(it) == SearchQuery.normalize(wanted) }
    }

    /** Añade `miembro:yo` o, si ya está ese filtro (en cualquier idioma), lo quita. */
    fun toggleMine(query: String): String =
        if (hasMine(query)) remove(query) { key, value -> key == "member" && SearchQuery.normalize(value) in ME } else add(query, "miembro:yo")

    fun toggleOverdue(query: String): String =
        if (hasOverdue(query)) {
            remove(query) { key, value ->
                val normal = SearchQuery.normalize(value)
                (key == "is" && SearchQuery.STATES[normal] == "overdue") || (key == "due" && SearchQuery.DUE[normal] == "overdue")
            }
        } else {
            add(query, "es:vencida")
        }

    fun toggleLabel(query: String, label: Label): String {
        val wanted = SearchQuery.normalize(labelValue(label))
        return if (hasLabel(query, label)) {
            remove(query) { k, value -> k == "label" && SearchQuery.normalize(value) == wanted }
        } else {
            val value = labelValue(label)
            add(query, if (value.any { it.isWhitespace() || it == '"' || it == ':' }) "etiqueta:\"${value.replace("\"", "")}\"" else "etiqueta:$value")
        }
    }

    /** Lo que identifica una etiqueta en el filtro: su nombre o, sin nombre, su color. */
    fun labelValue(label: Label): String = label.name?.trim()?.takeIf { it.isNotEmpty() } ?: label.color

    private fun add(query: String, token: String): String = listOf(query.trim(), token).filter { it.isNotEmpty() }.joinToString(" ")

    /** Quita las piezas `clave:valor` que cumplen [matches] (con la clave ya en su forma común). */
    private fun remove(query: String, matches: (String, String) -> Boolean): String =
        TOKEN.findAll(query).mapNotNull { match ->
            val key = match.groupValues[1]
            if (key.isNotEmpty()) {
                val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
                val common = SearchQuery.KEYS[SearchQuery.normalize(key)]
                if (common != null && matches(common, value)) null else match.value
            } else {
                match.value
            }
        }.joinToString(" ")

    private val ME = setOf("yo", "me")
}
