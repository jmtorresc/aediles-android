package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.BoardFilter
import com.jamonete.aediles.core.BoardList
import com.jamonete.aediles.core.BoardStats
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.CustomField
import com.jamonete.aediles.core.DeletedCard
import com.jamonete.aediles.core.FieldValue
import com.jamonete.aediles.core.FractionalIndex
import com.jamonete.aediles.core.Label
import com.jamonete.aediles.core.ListSort
import com.jamonete.aediles.core.ListTools
import com.jamonete.aediles.core.OpResult
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReplicaStore
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tablero y listas (docs/personalizacion.md): ordenar, el filtro del tablero, la suma de campos,
 * el límite de tarjetas, la papelera y el troceo de las acciones en bloque.
 */
class ListToolsTest {
    private fun card(id: String, title: String = id, position: String = "a0", due: String? = null, created: String? = null, fields: List<FieldValue> = emptyList()) =
        Card(id = id, boardId = "b1", listId = "l1", title = title, position = position, dueAt = due, createdAt = created, customFields = fields)

    // ---- Ordenar ----

    @Test
    fun `ordena por vencimiento con las que no tienen al final`() {
        val cards = listOf(
            card("a", due = null),
            card("b", due = "2026-12-20T09:00:00Z"),
            card("c", due = "2026-12-18T09:00:00+01:00"),
            card("d", due = null),
        )
        assertEquals(listOf("c", "b", "a", "d"), ListTools.sorted(cards, ListSort.Due).map { it.id })
    }

    @Test
    fun `ordena por nombre sin tildes ni mayúsculas y por creación`() {
        val cards = listOf(card("1", "zeta"), card("2", "Ábaco"), card("3", "barco"))
        assertEquals(listOf("2", "3", "1"), ListTools.sorted(cards, ListSort.Name).map { it.id })
        val created = listOf(
            card("x", created = "2026-12-03T10:00:00Z"),
            card("y", created = null),
            card("z", created = "2026-12-01T10:00:00Z"),
        )
        assertEquals(listOf("z", "x", "y"), ListTools.sorted(created, ListSort.Created).map { it.id })
    }

    @Test
    fun `reordenar mueve solo las que hace falta y deja el orden pedido`() {
        val current = listOf(card("a", position = "a0"), card("b", position = "a1"), card("c", position = "a2"), card("d", position = "a3"))
        // Ya ordenadas: nada que mover
        assertTrue(ListTools.reorder(current).isEmpty())
        // d pasa delante: solo se mueve d
        val wanted = listOf(current[3], current[0], current[1], current[2])
        val moves = ListTools.reorder(wanted)
        assertEquals(setOf("d"), moves.keys)
        val positions = wanted.map { moves[it.id] ?: it.position }
        assertEquals(positions.sorted(), positions)
        assertEquals(positions.toSet().size, positions.size)
    }

    @Test
    fun `reordenar al revés deja todas en orden estricto`() {
        var last: String? = null
        val current = (0 until 30).map {
            last = FractionalIndex.positionBetween(last, null)
            card("c$it", position = last!!)
        }
        val wanted = current.reversed()
        val moves = ListTools.reorder(wanted)
        assertEquals(current.size - 1, moves.size)
        val positions = wanted.map { moves[it.id] ?: it.position }
        assertEquals(positions.sorted(), positions)
        assertEquals(positions.size, positions.toSet().size)
    }

    // ---- Suma de campos ----

    @Test
    fun `suma un campo de número sin espejos ni plantillas`() {
        val hours = CustomField(id = "f", boardId = "b1", name = "Horas", type = "number", sumInLists = true, unit = "h", position = "a0")
        val cards = listOf(
            card("1", fields = listOf(FieldValue("f", JsonPrimitive(0.1)))),
            card("2", fields = listOf(FieldValue("f", JsonPrimitive(0.2)))),
            card("3", fields = listOf(FieldValue("otro", JsonPrimitive(7)))),
            card("4", fields = listOf(FieldValue("f", JsonPrimitive(100)))).copy(mirrorOfId = "1"),
            card("5", fields = listOf(FieldValue("f", JsonPrimitive(50)))).copy(isTemplate = true),
            card("6", fields = listOf(FieldValue("f", JsonPrimitive("texto")))),
        )
        assertEquals(0.3, ListTools.sum(cards, hours)!!, 0.0)
        assertNull(ListTools.sum(listOf(card("x")), hours))
    }

    // ---- Filtro del tablero ----

    @Test
    fun `los atajos del filtro ponen y quitan su filtro`() {
        assertEquals("informe miembro:yo", BoardFilter.toggleMine("informe"))
        assertTrue(BoardFilter.hasMine("informe miembro:yo"))
        // Se reconoce y se quita también escrito en inglés
        assertEquals("informe", BoardFilter.toggleMine("informe member:me"))
        assertEquals("es:vencida", BoardFilter.toggleOverdue(""))
        assertTrue(BoardFilter.hasOverdue("vence:vencida"))
        assertEquals("texto", BoardFilter.toggleOverdue("texto is:overdue"))
    }

    @Test
    fun `las etiquetas se filtran por nombre, con comillas si hace falta, o por color`() {
        val named = Label(id = "l", boardId = "b1", name = "Muy urgente", color = "red", position = "a0")
        val plain = Label(id = "m", boardId = "b1", name = null, color = "green", position = "a1")
        val query = BoardFilter.toggleLabel("", named)
        assertEquals("etiqueta:\"Muy urgente\"", query)
        assertTrue(BoardFilter.hasLabel(query, named))
        assertFalse(BoardFilter.hasLabel(query, plain))
        val both = BoardFilter.toggleLabel(query, plain)
        assertEquals("etiqueta:\"Muy urgente\" etiqueta:green", both)
        assertEquals("etiqueta:green", BoardFilter.toggleLabel(both, named))
    }

    // ---- Réplica: límite, preferencias de vista y lotes ----

    private fun json(text: String): JsonObject = AppJson.parseToJsonElement(text).jsonObject

    private fun replica(store: ReplicaStore = ReplicaStore.None) = Replica(store).apply {
        upsert("board", json("""{"id":"b1","workspace_id":"w1","name":"Tablero","my_role":"admin","version":1}"""), true)
        upsert("list", json("""{"id":"l1","board_id":"b1","name":"Por hacer","position":"a0","version":1}"""), true)
        takeChanges()
    }

    @Test
    fun `el límite de tarjetas se pone y se quita con list update`() {
        val r = replica()
        r.setListLimit("l1", 3)
        assertEquals(3, r.lists.getValue("l1").cardLimit)
        r.setListLimit("l1", null)
        assertNull(r.lists.getValue("l1").cardLimit)
        val batch = r.nextBatch()
        assertEquals(listOf("list.update", "list.update"), batch.map { it.type })
        assertEquals(JsonPrimitive(3), batch[0].data["card_limit"])
        assertEquals(JsonNull, batch[1].data["card_limit"])
        // Una lista nueva puede llevar el límite (al copiar una que lo tiene)
        val copy = r.createList("b1", "Copia", "a5", 4)
        assertEquals(4, r.lists.getValue(copy).cardLimit)
        assertEquals("a5", r.lists.getValue(copy).position)
    }

    @Test
    fun `las acciones en bloque se envían en lotes que la API admite`() {
        val r = replica()
        val ids = (1..250).map { r.createCard(Replica.Place.InList("l1"), "Tarjeta $it") }
        r.nextBatch().let { batch -> r.settle(batch, batch.map { OpResult(it.opId, "applied") }) }
        ids.forEach { r.archiveCard(it, true) }
        var batches = 0
        while (true) {
            val batch = r.nextBatch()
            if (batch.isEmpty()) break
            assertTrue(batch.size <= Replica.BATCH_SIZE && Replica.BATCH_SIZE <= 200)
            r.settle(batch, batch.map { OpResult(it.opId, "applied") })
            batches++
        }
        // 200 creaciones que quedaban y 250 archivos, de 50 en 50 y en orden
        assertEquals(9, batches)
        assertEquals(0, r.pendingCount)
    }

    @Test
    fun `las preferencias de vista se guardan y se olvidan al cerrar sesión`() {
        val meta = mutableMapOf<String, String>()
        val store = object : ReplicaStore by ReplicaStore.None {
            override fun setMeta(key: String, value: String?) { if (value == null) meta.remove(key) else meta[key] = value }
            override fun clear() = meta.clear()
        }
        val r = replica(store)
        r.setViewPref("filter:b1", "miembro:yo")
        r.setViewPref("collapsed:l1", "1")
        assertEquals("miembro:yo", meta["view:filter:b1"])
        val loaded = Replica().apply { load(emptyList(), emptyList(), meta) }
        assertEquals("1", loaded.viewPref("collapsed:l1"))
        r.setViewPref("filter:b1", "")
        assertNull(meta["view:filter:b1"])
        r.reset()
        assertNull(r.viewPref("collapsed:l1"))
        assertTrue(meta.isEmpty())
    }

    @Test
    fun `la suma se crea y se cambia solo en los campos de número`() {
        val r = replica()
        val hours = r.createField("b1", "Horas", "number", emptyList(), false, Replica.FieldSum(true, " h "))
        val note = r.createField("b1", "Nota", "text", emptyList(), false, Replica.FieldSum(true, "x"))
        assertTrue(r.customFields.getValue(hours).sumInLists)
        assertEquals("h", r.customFields.getValue(hours).unit)
        assertFalse(r.customFields.getValue(note).sumInLists)
        val batch = r.nextBatch()
        assertEquals(JsonPrimitive(true), batch[0].data["sum_in_lists"])
        assertFalse("sum_in_lists" in batch[1].data)
        r.updateField(hours, sum = Replica.FieldSum(false, null))
        assertFalse(r.customFields.getValue(hours).sumInLists)
        assertNull(r.customFields.getValue(hours).unit)
    }

    // ---- Contrato ----

    @Test
    fun `lee el límite, la suma, las estadísticas y la papelera de la API`() {
        val list = AppJson.decodeFromString(BoardList.serializer(), """{"id":"l","board_id":"b","name":"N","position":"a0","card_limit":5}""")
        assertEquals(5, list.cardLimit)
        val field = AppJson.decodeFromString(CustomField.serializer(), """{"id":"f","board_id":"b","name":"H","type":"number","sum_in_lists":true,"unit":"h","position":"a0"}""")
        assertTrue(field.sumInLists)
        val stats = AppJson.decodeFromString(
            BoardStats.serializer(),
            """{"sums":[{"id":"f","name":"Horas","unit":"h","total":3.6,"lists":[{"id":"l","total":3.5}],"members":[{"id":"u","total":1}]}]}""",
        )
        assertEquals(3.6, stats.sums.single().total, 0.0)
        assertEquals(1.0, stats.sums.single().members.single().total, 0.0)
        val deleted = AppJson.decodeFromString(
            DeletedCard.serializer(),
            """{"id":"c","number":7,"title":"T","list_id":"l","list_name":"Pendientes","list_open":false,"deleted_at":"2026-12-17T10:00:00+00:00","deleted_by":{"id":"u","name":"Ana"},"purge_at":"2027-03-17T10:00:00+00:00","can_restore":true}""",
        )
        assertEquals("Ana", deleted.deletedBy?.name)
        assertFalse(deleted.listOpen)
        assertTrue(deleted.canRestore)
    }
}
