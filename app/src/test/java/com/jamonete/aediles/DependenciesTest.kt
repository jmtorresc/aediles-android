package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.BlockerRef
import com.jamonete.aediles.core.BoardStats
import com.jamonete.aediles.core.LocalSearch
import com.jamonete.aediles.core.Me
import com.jamonete.aediles.core.OpError
import com.jamonete.aediles.core.OpResult
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.SearchQuery
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dependencias entre tarjetas (docs/personalizacion.md#dependencias) en la réplica, también sin
 * conexión, el filtro `es:bloqueada`, el filtro de la vista de tabla y la lectura de las
 * estadísticas del tablero.
 */
class DependenciesTest {
    private fun json(text: String): JsonObject = AppJson.parseToJsonElement(text).jsonObject

    private fun replica() = Replica().apply {
        setMe(Me(id = "u1", name = "Ana Pérez", username = "ana"))
        upsert("board", json("""{"id":"b1","workspace_id":"w1","name":"Lanzamiento","my_role":"member","version":1}"""), true)
        upsert("list", json("""{"id":"l1","board_id":"b1","name":"Pendientes","position":"a0","version":1}"""), true)
        upsert("card", json("""{"id":"a","board_id":"b1","number":1,"list_id":"l1","title":"Diseño","position":"a0","version":1}"""), true)
        upsert("card", json("""{"id":"b","board_id":"b1","number":2,"list_id":"l1","title":"Maquetación","position":"a1","version":1}"""), true)
        upsert("card", json("""{"id":"c","board_id":"b1","number":3,"list_id":"l1","title":"Publicar","position":"a2","version":1}"""), true)
        takeChanges()
    }

    @Test
    fun blocksBothSidesAndQueuesTheOperation() {
        val r = replica()
        assertNull(r.setBlocker("b", "a", true))
        assertEquals(listOf(BlockerRef("a", false)), r.cards.getValue("b").blockedBy)
        assertEquals(listOf("b"), r.cards.getValue("a").blocks)
        assertTrue(r.isBlocked(r.cards.getValue("b")))
        val op = r.nextBatch().single()
        assertEquals("card.block", op.type)
        assertEquals("b", op.entityId)
        assertEquals("a", op.data["blocked_by_id"]?.jsonPrimitive?.content)

        // Completar la que bloquea la deja sin bloquear al momento, sin esperar al servidor
        r.completeCard("a", true)
        assertFalse(r.isBlocked(r.cards.getValue("b")))
    }

    @Test
    fun offersCandidatesFromEveryBoardOrFromOne() {
        val r = replica().apply {
            upsert("board", json("""{"id":"b2","workspace_id":"w1","name":"Obra","my_role":"member","version":1}"""), true)
            upsert("board", json("""{"id":"b3","workspace_id":"w1","name":"Cerrado","my_role":"member","closed_at":"2026-12-01T00:00:00Z","version":1}"""), true)
            upsert("card", json("""{"id":"x","board_id":"b2","number":2,"list_id":"l2","title":"Ácido","position":"a0","version":1}"""), true)
            upsert("card", json("""{"id":"y","board_id":"b3","number":1,"list_id":"l3","title":"Ácido","position":"a0","version":1}"""), true)
        }
        fun ids(query: String, boardId: String? = null) = r.blockerCandidates(r.cards.getValue("a"), query, boardId).map { it.id }
        assertEquals(listOf("b", "c", "x"), ids(""))
        assertEquals(listOf("b", "c"), ids("", "b1"))
        assertEquals(listOf("x"), ids("acido", "b2"))
        // El número es el del tablero elegido o, sin elegir, el de la tarjeta
        assertEquals(listOf("b"), ids("#2"))
        assertEquals(listOf("x"), ids("#2", "b2"))
        assertEquals(listOf("b1", "b2"), r.openBoards().map { it.id })
    }

    @Test
    fun refusesCyclesSelfAndDuplicatesWithoutQueueing() {
        val r = replica()
        r.setBlocker("b", "a", true)
        r.setBlocker("c", "b", true)
        val queued = r.nextBatch().size
        assertEquals(Replica.BlockProblem.Cycle, r.setBlocker("a", "c", true))
        assertEquals(Replica.BlockProblem.Cycle, r.setBlocker("a", "b", true))
        assertEquals(Replica.BlockProblem.Invalid, r.setBlocker("a", "a", true))
        assertEquals(Replica.BlockProblem.Already, r.setBlocker("b", "a", true))
        assertEquals(queued, r.nextBatch().size)
    }

    @Test
    fun undoesBothSidesWhenTheServerRejects() {
        val r = replica()
        r.setBlocker("b", "a", true)
        val batch = r.nextBatch()
        r.settle(batch, listOf(OpResult(batch[0].opId, "rejected", null, OpError("invalid", "Se formaría un ciclo"))))
        assertTrue(r.cards.getValue("b").blockedBy.isEmpty())
        assertTrue(r.cards.getValue("a").blocks.isEmpty())
    }

    @Test
    fun removesABlocker() {
        val r = replica()
        r.setBlocker("b", "a", true)
        r.setBlocker("b", "a", false)
        assertTrue(r.cards.getValue("b").blockedBy.isEmpty())
        assertTrue(r.cards.getValue("a").blocks.isEmpty())
        assertEquals(listOf(true, false), r.nextBatch().map { it.data["blocked"]?.jsonPrimitive?.content?.toBoolean() })
    }

    @Test
    fun blockersOutsideTheReplicaUseWhatTheServerSaid() {
        val r = replica()
        r.upsert("card", json("""{"id":"d","board_id":"b1","list_id":"l1","title":"Otra","position":"a3","blocked_by":[{"id":"x","done":false}],"version":2}"""), true)
        assertTrue(r.isBlocked(r.cards.getValue("d")))
        r.upsert("card", json("""{"id":"d","board_id":"b1","list_id":"l1","title":"Otra","position":"a3","blocked_by":[{"id":"x","done":true}],"version":3}"""), true)
        assertFalse(r.isBlocked(r.cards.getValue("d")))
    }

    @Test
    fun searchesBlockedCards() {
        assertEquals(listOf("blocked"), SearchQuery.parse("es:bloqueada").states)
        assertEquals(listOf("blocked"), SearchQuery.parse("is:blocked").states)
        val r = replica()
        r.setBlocker("b", "a", true)
        val zone = ZoneId.of("Europe/Madrid")
        assertEquals(listOf("Maquetación"), LocalSearch.run(r, "es:bloqueada", zone, Instant.now()).cards.map { it.title })
    }

    @Test
    fun filtersTheTableWithTheSearchSyntax() {
        val r = replica()
        val cards = r.cardsOfList("l1")
        assertEquals(3, LocalSearch.filter(r, cards, "").size)
        assertEquals(listOf("Publicar"), LocalSearch.filter(r, cards, "#3").map { it.title })
        assertEquals(listOf("Diseño"), LocalSearch.filter(r, cards, "dise").map { it.title })
        r.setBlocker("c", "b", true)
        assertEquals(listOf("Publicar"), LocalSearch.filter(r, r.cardsOfList("l1"), "es:bloqueada").map { it.title })
    }

    @Test
    fun readsBoardStatistics() {
        val stats = AppJson.decodeFromJsonElement(
            BoardStats.serializer(),
            json(
                """{"generated_at":"2026-12-16T10:00:00+01:00","totals":{"open":2,"completed":1,"archived":1,"overdue":1,"due_week":1,"no_due":0,"blocked":1},
                "lists":[{"id":"l1","name":"Pendientes","open":2,"completed":0,"overdue":1,"avg_days_in_list":4.5},{"id":"l2","name":"Hecho","open":0,"completed":1,"overdue":0,"avg_days_in_list":null}],
                "labels":[{"id":"x","name":null,"color":"red","count":1}],"members":[{"id":"u1","name":"Ana","count":1}],
                "weekly":[{"week":"2026-12-14","created":3,"completed":1}]}""",
            ),
        )
        assertEquals(1, stats.totals.dueWeek)
        assertEquals(4.5, stats.lists[0].avgDaysInList!!, 0.0)
        assertNull(stats.lists[1].avgDaysInList)
        assertNull(stats.labels[0].name)
        assertEquals(3, stats.weekly.single().created)
    }
}
