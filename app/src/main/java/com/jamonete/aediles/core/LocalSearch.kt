package com.jamonete.aediles.core

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * La búsqueda de `docs/busqueda.md` sobre la réplica, también sin conexión: los mismos filtros
 * que la API ([SearchQuery]). Sin índice de texto completo, el texto se busca como subcadena sin
 * tildes en el título y la descripción, palabra por palabra.
 */
object LocalSearch {
    const val BOARD_LIMIT = 10
    const val CARD_LIMIT = 50

    data class Result(val boards: List<Board>, val cards: List<Card>) {
        val isEmpty: Boolean get() = boards.isEmpty() && cards.isEmpty()
    }

    fun run(replica: Replica, query: String, zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): Result {
        val parsed = SearchQuery.parse(query)
        if (parsed.isEmpty) return Result(emptyList(), emptyList())
        val terms = parsed.text.split(Regex("\\s+")).map(SearchQuery::normalize).filter { it.isNotEmpty() }

        val boards = if (terms.isNotEmpty() && !parsed.hasFilters) {
            val text = SearchQuery.normalize(parsed.text)
            replica.boards.values.filter { it.closedAt == null && text in SearchQuery.normalize(it.name) }
                .sortedBy { it.name.lowercase() }.take(BOARD_LIMIT)
        } else {
            emptyList()
        }

        val includeArchived = "archived" in parsed.states
        val cards = replica.cards.values.asSequence()
            .filter { it.inbox || (it.boardId != null && replica.boards[it.boardId] != null) }
            .filter { includeArchived || it.archivedAt == null }
            .filter { card ->
                val haystack = SearchQuery.normalize(card.title + " " + card.description.orEmpty())
                terms.all { it in haystack }
            }
            .filter { matches(replica, it, parsed, zone, now) }
            .toList()
        val sorted = if (terms.isNotEmpty()) {
            cards.sortedWith(compareBy({ it.isCompleted }, { it.title.lowercase() }))
        } else {
            cards.sortedWith(compareBy({ it.dueAt == null }, { it.dueAt?.let(::instant) }, { it.title.lowercase() }))
        }
        return Result(boards, sorted.take(CARD_LIMIT))
    }

    /**
     * Las [cards] que cumplen la consulta, sin límite y en su orden (la vista de tabla filtra así
     * lo que muestra). Una consulta vacía las deja todas; las archivadas solo con `es:archivada`.
     */
    fun filter(replica: Replica, cards: List<Card>, query: String, zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): List<Card> {
        val parsed = SearchQuery.parse(query)
        if (parsed.isEmpty) return cards
        val terms = parsed.text.split(Regex("\\s+")).map(SearchQuery::normalize).filter { it.isNotEmpty() }
        val includeArchived = "archived" in parsed.states
        return cards.filter { card ->
            (includeArchived || card.archivedAt == null) &&
                SearchQuery.normalize(card.title + " " + card.description.orEmpty()).let { haystack -> terms.all { it in haystack } } &&
                matches(replica, card, parsed, zone, now)
        }
    }

    private fun matches(replica: Replica, card: Card, q: SearchQuery, zone: ZoneId, now: Instant): Boolean {
        for (label in q.labels) {
            val name = SearchQuery.normalize(label)
            val color = SearchQuery.COLORS[name]
            val found = card.labelIds.mapNotNull { replica.labels[it] }.any {
                SearchQuery.normalize(it.name.orEmpty()).startsWith(name) && name.isNotEmpty() || it.color == color
            }
            if (!found) return false
        }
        for (member in q.members) {
            val normal = SearchQuery.normalize(member)
            val found = if (normal == "yo" || normal == "me") {
                replica.me?.id in card.memberIds
            } else {
                val name = SearchQuery.normalize(member.trimStart('@'))
                card.memberIds.mapNotNull { replica.userById(it) }.any {
                    it.username.lowercase().startsWith(name) || SearchQuery.normalize(it.name).startsWith(name)
                }
            }
            if (!found) return false
        }
        for (list in q.lists) {
            val name = card.listId?.let { replica.lists[it]?.name } ?: return false
            if (!SearchQuery.normalize(name).startsWith(SearchQuery.normalize(list))) return false
        }
        for (board in q.boards) {
            val name = card.boardId?.let { replica.boards[it]?.name } ?: return false
            if (!SearchQuery.normalize(name).startsWith(SearchQuery.normalize(board))) return false
        }
        if (q.numbers.isNotEmpty() && card.number !in q.numbers) return false

        val due = card.dueAt?.let(::instant)
        val today = now.atZone(zone).toLocalDate()
        val ok = when (q.due) {
            "today" -> due != null && due.atZone(zone).toLocalDate() == today
            "tomorrow" -> due != null && due.atZone(zone).toLocalDate() == today.plusDays(1)
            "week" -> due != null && !due.isBefore(now) && !due.isAfter(now.plus(7, ChronoUnit.DAYS))
            "month" -> due != null && !due.isBefore(now) && !due.isAfter(now.plus(30, ChronoUnit.DAYS))
            "overdue" -> due != null && due.isBefore(now) && !card.isCompleted
            "none" -> card.dueAt == null
            else -> true
        }
        if (!ok) return false
        for (state in q.states) {
            val holds = when (state) {
                "overdue" -> due != null && due.isBefore(now) && !card.isCompleted
                "completed" -> card.isCompleted
                "open" -> !card.isCompleted
                "archived" -> card.archivedAt != null
                "template" -> card.isTemplate
                "blocked" -> replica.isBlocked(card)
                else -> true
            }
            if (!holds) return false
        }
        return true
    }

    private fun instant(value: String): Instant? = runCatching { Instant.parse(value) }
        .recoverCatching { java.time.OffsetDateTime.parse(value).toInstant() }.getOrNull()
}
