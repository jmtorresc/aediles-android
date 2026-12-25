package com.jamonete.aediles.core

import java.text.Normalizer

/**
 * Consulta de búsqueda con filtros (docs/busqueda.md), el mismo análisis que
 * `Api/app/Domain/SearchQuery.php`: texto libre más `clave:valor` en español o en inglés y `#42`
 * para el número de una tarjeta. Los valores con espacios van entre comillas. Una clave o un
 * valor que no se reconocen cuentan como texto («nota:algo» busca «nota algo»).
 */
data class SearchQuery(
    val words: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
    val members: List<String> = emptyList(),
    val lists: List<String> = emptyList(),
    val boards: List<String> = emptyList(),
    /** `today`, `tomorrow`, `week`, `month`, `overdue` o `none`. */
    val due: String? = null,
    /** `overdue`, `completed`, `open`, `archived`, `template` o `blocked`. */
    val states: List<String> = emptyList(),
    val numbers: List<Int> = emptyList(),
) {
    /** El texto libre (sin las claves que se han reconocido). */
    val text: String get() = words.joinToString(" ").trim()

    val hasFilters: Boolean
        get() = labels.isNotEmpty() || members.isNotEmpty() || lists.isNotEmpty() || boards.isNotEmpty() ||
            due != null || states.isNotEmpty() || numbers.isNotEmpty()

    val isEmpty: Boolean get() = text.isEmpty() && !hasFilters

    companion object {
        /** Valores como mucho por clave, y números. */
        const val MAX_VALUES = 5

        val KEYS = mapOf(
            "etiqueta" to "label", "label" to "label",
            "miembro" to "member", "member" to "member",
            "lista" to "list", "list" to "list",
            "tablero" to "board", "board" to "board",
            "vence" to "due", "due" to "due",
            "es" to "is", "is" to "is",
        )

        val DUE = mapOf(
            "hoy" to "today", "today" to "today",
            "manana" to "tomorrow", "tomorrow" to "tomorrow",
            "semana" to "week", "week" to "week",
            "mes" to "month", "month" to "month",
            "vencida" to "overdue", "vencidas" to "overdue", "overdue" to "overdue",
            "sin" to "none", "ninguna" to "none", "none" to "none",
        )

        val STATES = mapOf(
            "vencida" to "overdue", "overdue" to "overdue",
            "completada" to "completed", "hecha" to "completed", "complete" to "completed", "completed" to "completed", "done" to "completed",
            "pendiente" to "open", "abierta" to "open", "open" to "open", "incomplete" to "open",
            "archivada" to "archived", "archived" to "archived",
            "plantilla" to "template", "template" to "template",
            "bloqueada" to "blocked", "blocked" to "blocked",
        )

        /** Colores de etiqueta por su nombre en español (en inglés valen las claves). */
        val COLORS = mapOf(
            "verde" to "green", "amarillo" to "yellow", "naranja" to "orange", "rojo" to "red", "morado" to "purple",
            "azul" to "blue", "celeste" to "sky", "lima" to "lime", "rosa" to "pink", "gris" to "gray",
            "green" to "green", "yellow" to "yellow", "orange" to "orange", "red" to "red", "purple" to "purple",
            "blue" to "blue", "sky" to "sky", "lime" to "lime", "pink" to "pink", "gray" to "gray",
        )

        private val TOKEN = Regex("""([^\s:"]+):(?:"([^"]*)"|(\S+))|"([^"]*)"|(\S+)""")
        private val NUMBER = Regex("""#(\d{1,9})""")
        private val MARKS = Regex("\\p{Mn}+")

        /** Minúsculas y sin tildes, para comparar claves y valores (como `Str::ascii`). */
        fun normalize(value: String): String =
            Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD).replace(MARKS, "")

        fun parse(query: String): SearchQuery {
            val words = mutableListOf<String>()
            val labels = mutableListOf<String>()
            val members = mutableListOf<String>()
            val lists = mutableListOf<String>()
            val boards = mutableListOf<String>()
            val states = mutableListOf<String>()
            val numbers = mutableListOf<Int>()
            var due: String? = null

            fun MutableList<String>.add(value: String): Boolean {
                if (size < MAX_VALUES) add(value.take(120))
                return true
            }

            fun filter(key: String, value: String): Boolean {
                val type = KEYS[key] ?: return false
                if (value.isEmpty()) return false
                val normal = normalize(value)
                return when (type) {
                    "due" -> DUE[normal]?.let { due = it; true } ?: false
                    "is" -> STATES[normal]?.let { if (it !in states) states += it; true } ?: false
                    "label" -> labels.add(value)
                    "member" -> members.add(value)
                    "list" -> lists.add(value)
                    else -> boards.add(value)
                }
            }

            for (match in TOKEN.findAll(query.take(200))) {
                val groups = match.groupValues
                val key = groups[1]
                if (key.isNotEmpty()) {
                    val value = (groups[2].ifEmpty { groups[3] }).trim()
                    if (!filter(normalize(key), value)) words += "$key $value"
                    continue
                }
                val word = groups[4].ifEmpty { groups[5] }
                val number = NUMBER.matchEntire(word)
                when {
                    number != null -> if (numbers.size < MAX_VALUES) numbers += number.groupValues[1].toInt()
                    word.isNotEmpty() -> words += word
                }
            }
            return SearchQuery(words, labels, members, lists, boards, due, states, numbers)
        }
    }
}
