package com.jamonete.aediles.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Planificador: las tarjetas con fecha de la réplica, con las mismas reglas que
 * GET /api/v1/planner y que el escritorio (docs/planificador.md). Como la réplica tiene todos
 * los tableros, funciona sin conexión y se actualiza con cada cambio.
 */

/** Qué tarjetas mostrar. */
data class PlannerFilter(
    /** Solo las de las que el usuario es miembro y las de su bandeja. */
    val mine: Boolean = true,
    /** También las completadas. */
    val completed: Boolean = false,
)

/** Una tarjeta en el planificador, con el día (local) en el que cuenta. */
data class PlannerCard(val card: Card, val at: Instant, val date: LocalDate) {
    /** Solo tiene fecha de inicio. */
    val startsOnly: Boolean get() = card.dueAt == null

    /** Sin completar y con el vencimiento antes del día [day]. */
    fun isOverdue(day: LocalDate): Boolean = !card.isCompleted && card.dueAt != null && date < day
}

/** La agenda: las atrasadas y los días que tienen tarjetas. */
data class Agenda(val overdue: List<PlannerCard>, val days: List<Pair<LocalDate, List<PlannerCard>>>) {
    val isEmpty: Boolean get() = overdue.isEmpty() && days.isEmpty()
}

private fun parse(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

/** Tarjetas con fecha que el usuario puede ver, ordenadas por fecha y posición. */
fun Replica.planner(filter: PlannerFilter, zone: ZoneId): List<PlannerCard> {
    val me = me?.id
    return cards.values
        .filter { inPlanner(it, filter, me) }
        .mapNotNull { card ->
            val at = parse(card.dueAt) ?: parse(card.startAt) ?: return@mapNotNull null
            PlannerCard(card, at, at.atZone(zone).toLocalDate())
        }
        .sortedWith(compareBy<PlannerCard> { it.at }.thenBy { it.card.position }.thenBy { it.card.id })
}

private fun Replica.inPlanner(card: Card, filter: PlannerFilter, me: String?): Boolean {
    if (card.archivedAt != null || card.isTemplate || (!filter.completed && card.isCompleted)) return false
    // La réplica solo tiene la bandeja propia; las demás tarjetas, de tableros abiertos y de
    // listas sin archivar
    if (!card.inbox) {
        val board = card.boardId?.let { boards[it] } ?: return false
        if (board.closedAt != null) return false
        val listId = card.listId
        if (listId != null && lists[listId].let { it == null || it.archivedAt != null }) return false
    }
    return !filter.mine || card.inbox || (me != null && me in card.memberIds)
}

/** Agenda de [days] días desde [from]. Si [from] no es posterior a [today], añade las atrasadas. */
fun agenda(cards: List<PlannerCard>, from: LocalDate, days: Int, today: LocalDate): Agenda {
    val to = from.plusDays(days.toLong())
    val overdue = if (from <= today) cards.filter { it.isOverdue(from) } else emptyList()
    val grouped = cards.filter { it.date >= from && it.date < to }.groupBy { it.date }.toList()
    return Agenda(overdue, grouped)
}

/** Días de la cuadrícula de un mes: semanas completas que empiezan en [firstDay]. */
fun monthGrid(year: Int, month: Int, firstDay: DayOfWeek): List<LocalDate> {
    val first = LocalDate.of(year, month, 1)
    val last = first.withDayOfMonth(first.lengthOfMonth())
    val back = Math.floorMod(first.dayOfWeek.value - firstDay.value, 7)
    val forward = Math.floorMod(firstDay.value + 6 - last.dayOfWeek.value, 7)
    val start = first.minusDays(back.toLong())
    val end = last.plusDays(forward.toLong())
    return generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.toList()
}
