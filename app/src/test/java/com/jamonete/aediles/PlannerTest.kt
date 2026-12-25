package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Me
import com.jamonete.aediles.core.PlannerCard
import com.jamonete.aediles.core.PlannerFilter
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReplicaStore
import com.jamonete.aediles.core.agenda
import com.jamonete.aediles.core.monthGrid
import com.jamonete.aediles.core.planner
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Planificador con la réplica: las mismas situaciones que las pruebas de la API y del escritorio. */
class PlannerTest {
    private val madrid = ZoneOffset.ofHours(1)
    private val all = PlannerFilter(mine = false, completed = true)

    private fun json(text: String): JsonObject = AppJson.parseToJsonElement(text).jsonObject

    private fun card(id: String, extra: String = ""): JsonObject =
        json("""{"id":"$id","board_id":"b1","list_id":"l1","title":"$id","position":"a0","version":1${if (extra.isEmpty()) "" else ",$extra"}}""")

    private fun replica() = Replica(ReplicaStore.None).apply {
        setMe(Me(id = "u1", name = "Ana"))
        upsert("board", json("""{"id":"b1","workspace_id":"w1","name":"Tablero","version":1}"""), true)
        upsert("board", json("""{"id":"b2","workspace_id":"w1","name":"Cerrado","closed_at":"2026-12-01T00:00:00Z","version":1}"""), true)
        upsert("list", json("""{"id":"l1","board_id":"b1","name":"Por hacer","position":"a0","version":1}"""), true)
        upsert("list", json("""{"id":"l2","board_id":"b1","name":"Vieja","position":"a1","archived_at":"2026-12-01T00:00:00Z","version":1}"""), true)
        upsert("list", json("""{"id":"l3","board_id":"b2","name":"Otra","position":"a0","version":1}"""), true)
    }

    private fun titles(cards: List<PlannerCard>) = cards.map { it.card.title }

    @Test
    fun `cada tarjeta cuenta en su vencimiento o, si no tiene, en su inicio`() {
        val r = replica().apply {
            upsert("card", card("vence", """"due_at":"2026-12-20T10:00:00Z","start_at":"2026-12-01T10:00:00Z""""), true)
            upsert("card", card("empieza", """"start_at":"2026-12-05T08:00:00Z""""), true)
            upsert("card", card("sin fecha"), true)
            // 23:30 del día 11 en Madrid
            upsert("card", card("noche", """"due_at":"2026-12-11T22:30:00.000000Z""""), true)
        }
        val cards = r.planner(all, madrid)
        assertEquals(listOf("empieza", "noche", "vence"), titles(cards))
        assertEquals(LocalDate.of(2026, 12, 11), cards[1].date)
        assertTrue(cards[0].startsOnly)
    }

    @Test
    fun `deja fuera lo mismo que la API`() {
        val due = """"due_at":"2026-12-12T10:00:00Z""""
        val r = replica().apply {
            upsert("card", card("visible", due), true)
            upsert("card", card("archivada", """$due,"archived_at":"2026-12-02T00:00:00Z""""), true)
            upsert("card", card("plantilla", """$due,"is_template":true"""), true)
            upsert("card", card("lista archivada", """$due,"list_id":"l2""""), true)
            upsert("card", card("tablero cerrado", """$due,"board_id":"b2","list_id":"l3""""), true)
            upsert("card", card("bandeja", """$due,"board_id":null,"list_id":null,"inbox":true"""), true)
        }
        assertEquals(listOf("bandeja", "visible"), titles(r.planner(all, madrid)).sorted())
    }

    @Test
    fun `filtra las mías y las completadas`() {
        val r = replica().apply {
            upsert("card", card("mía", """"due_at":"2026-12-12T10:00:00Z","member_ids":["u1"]"""), true)
            upsert("card", card("ajena", """"due_at":"2026-12-12T11:00:00Z","member_ids":["u2"]"""), true)
            upsert("card", card("hecha", """"due_at":"2026-12-12T12:00:00Z","member_ids":["u1"],"completed_at":"2026-12-12T12:00:00Z""""), true)
            upsert("card", card("bandeja", """"due_at":"2026-12-12T13:00:00Z","board_id":null,"list_id":null,"inbox":true"""), true)
        }
        assertEquals(listOf("mía", "bandeja"), titles(r.planner(PlannerFilter(mine = true, completed = false), madrid)))
        assertEquals(listOf("mía", "hecha", "bandeja"), titles(r.planner(PlannerFilter(mine = true, completed = true), madrid)))
        assertEquals(3, r.planner(PlannerFilter(mine = false, completed = false), madrid).size)
    }

    @Test
    fun `la agenda agrupa por días con las atrasadas primero`() {
        val r = replica().apply {
            upsert("card", card("atrasada", """"due_at":"2026-12-02T10:00:00Z""""), true)
            upsert("card", card("solo empezó", """"start_at":"2026-12-01T10:00:00Z""""), true)
            upsert("card", card("hoy", """"due_at":"2026-12-05T10:00:00Z""""), true)
            upsert("card", card("hoy también", """"due_at":"2026-12-05T18:00:00Z""""), true)
            upsert("card", card("lejos", """"due_at":"2026-12-30T10:00:00Z""""), true)
        }
        val cards = r.planner(all, madrid)
        val today = LocalDate.of(2026, 12, 5)
        val now = agenda(cards, today, 14, today)
        assertEquals(listOf("atrasada"), titles(now.overdue))
        assertEquals(listOf(today), now.days.map { it.first })
        assertEquals(listOf("hoy", "hoy también"), titles(now.days.single().second))
        // Dos semanas más adelante ya no hay atrasadas
        val later = agenda(cards, LocalDate.of(2026, 12, 19), 14, today)
        assertTrue(later.overdue.isEmpty())
        assertEquals(listOf("lejos"), titles(later.days.single().second))
    }

    @Test
    fun `la cuadrícula del mes tiene semanas completas`() {
        // Diciembre de 2026 empieza en martes y acaba en jueves
        val monday = monthGrid(2026, 12, DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2026, 11, 30), monday.first())
        assertEquals(LocalDate.of(2027, 1, 3), monday.last())
        assertEquals(35, monday.size)
        val sunday = monthGrid(2026, 12, DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 11, 29), sunday.first())
        assertEquals(LocalDate.of(2027, 1, 2), sunday.last())
        // Febrero de 2027 empieza en lunes y acaba en domingo: cuatro semanas justas
        assertEquals(28, monthGrid(2027, 2, DayOfWeek.MONDAY).size)
    }
}
