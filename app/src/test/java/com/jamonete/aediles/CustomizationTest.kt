package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.CustomField
import com.jamonete.aediles.core.FieldOption
import com.jamonete.aediles.core.Fields
import com.jamonete.aediles.core.Me
import com.jamonete.aediles.core.OpResult
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReplicaStore
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Campos personalizados, plantillas y espejos (docs/personalizacion.md), como en el escritorio. */
class CustomizationTest {
    private fun json(text: String): JsonObject = AppJson.parseToJsonElement(text).jsonObject

    private fun replica() = Replica(ReplicaStore.None).apply {
        setMe(Me(id = "u1", name = "Ana"))
        upsert("board", json("""{"id":"b1","workspace_id":"w1","name":"Tablero","my_role":"admin","version":1}"""), true)
        upsert("list", json("""{"id":"l1","board_id":"b1","name":"Por hacer","position":"a0","version":1}"""), true)
        upsert("list", json("""{"id":"l2","board_id":"b1","name":"Hecho","position":"a1","version":1}"""), true)
        upsert("card", json("""{"id":"c1","board_id":"b1","list_id":"l1","title":"Primera","position":"a0","version":3}"""), true)
        takeChanges()
    }

    @Test
    fun `lee y presenta los números de cada idioma`() {
        assertEquals(1234.5, Fields.parseNumber("1.234,5", ',')!!, 0.0)
        assertEquals(12.75, Fields.parseNumber("12,75", ',')!!, 0.0)
        assertEquals(1234.5, Fields.parseNumber("1,234.5", '.')!!, 0.0)
        assertNull(Fields.parseNumber("12abc", ','))
        assertNull(Fields.parseNumber("1e20", '.'))
        assertEquals("2,5", Fields.formatNumber(2.5, ','))
        assertEquals("3", Fields.formatNumber(3.0, ','))
        assertEquals(JsonPrimitive(3L), Fields.numberValue(3.0))
        val list = CustomField("f", "b1", "Prioridad", "list", listOf(FieldOption("o1", "Alta", "red")), true, "a0")
        assertEquals("Alta", Fields.formatValue(list, JsonPrimitive("o1"), ',') { it })
        assertEquals("red", Fields.optionColor(list, JsonPrimitive("o1")))
    }

    @Test
    fun `crea campos, fija valores y los borra con el campo o la opción`() {
        val r = replica()
        val field = r.createField("b1", "Prioridad", "list", listOf(FieldOption("o1", "Alta"), FieldOption("o2", "Baja")), true)
        val hours = r.createField("b1", "Horas", "number", listOf(FieldOption("x", "ignorada")), false)
        assertEquals(listOf("Prioridad", "Horas"), r.fieldsOf("b1").map { it.name })
        val batch = r.nextBatch()
        assertEquals("Baja", batch[0].data["options"]!!.jsonArray[1].jsonObject["name"]!!.jsonPrimitive.content)
        assertFalse(batch[1].data.containsKey("options"))

        r.setFieldValue("c1", field, JsonPrimitive("o1"))
        r.setFieldValue("c1", hours, Fields.numberValue(2.5))
        r.setFieldValue("c1", hours, null)
        assertEquals(1, r.cards.getValue("c1").customFields.size)
        assertEquals(JsonPrimitive("o1"), r.cards.getValue("c1").fieldValue(field))
        val op = r.nextBatch().last()
        assertEquals("card.field", op.type)
        assertEquals("c1", op.entityId)

        r.updateField(field, options = listOf(FieldOption("o2", "Baja")))
        assertTrue(r.cards.getValue("c1").customFields.isEmpty())
        r.setFieldValue("c1", field, JsonPrimitive("o2"))
        r.deleteField(field)
        assertTrue(r.cards.getValue("c1").customFields.isEmpty())
        assertTrue(r.fieldsOf("b1").none { it.id == field })
    }

    @Test
    fun `copia tarjetas con lo que se pide conservar`() {
        val r = replica()
        r.upsert(
            "card",
            json(
                """{"id":"t1","board_id":"b1","list_id":"l1","title":"Plantilla","position":"a1","is_template":true,
                "description":"Pasos","due_at":"2026-12-20T10:00:00Z","label_ids":["lb1"],"member_ids":["u1"],
                "completed_at":"2026-12-01T00:00:00Z","cover":{"attachment_id":"x"},
                "custom_fields":[{"field_id":"f1","value":"hola"}],"version":1}""",
            ),
            true,
        )
        val id = r.copyCard("t1", Replica.Place.InList("l2"), "Alta de Ana", Replica.CopyKeep(members = false))!!
        val copy: Card = r.cards.getValue(id)
        assertEquals("Alta de Ana", copy.title)
        assertEquals("l2", copy.listId)
        assertFalse(copy.isTemplate)
        assertEquals("Pasos", copy.description)
        assertNull(copy.completedAt)
        assertNull(copy.cover)
        assertEquals(listOf("lb1"), copy.labelIds)
        assertTrue(copy.memberIds.isEmpty())
        assertEquals(1, copy.customFields.size)
        val op = r.nextBatch().last()
        assertEquals("card.copy", op.type)
        assertEquals(listOf("checklists", "labels", "custom_fields"), op.data["keep"]!!.jsonArray.map { it.jsonPrimitive.content })

        // A la bandeja no va nada del tablero; si el servidor la rechaza, desaparece
        val inbox = r.copyCard("t1", Replica.Place.Inbox, "Mía")!!
        assertTrue(r.cards.getValue(inbox).inbox && r.cards.getValue(inbox).labelIds.isEmpty())
        val sent = r.nextBatch()
        r.settle(sent, sent.map { OpResult(it.opId, "rejected") })
        assertFalse(inbox in r.cards || id in r.cards)
    }

    @Test
    fun `las espejo apuntan a la original y se van con ella`() {
        val r = replica()
        val mirror = r.mirrorCard("c1", "l2")!!
        assertEquals("c1", r.cards.getValue(mirror).mirrorOfId)
        assertEquals("Primera", r.mirrorOriginal(r.cards.getValue(mirror))?.title)
        val again = r.mirrorCard(mirror, "l1")!!
        assertEquals("c1", r.cards.getValue(again).mirrorOfId)
        r.archiveCard("c1", true)
        assertNull(r.mirrorOriginal(r.cards.getValue(mirror)))
        r.archiveCard("c1", false)
        r.deleteCard("c1")
        assertFalse(mirror in r.cards || again in r.cards)
    }

    @Test
    fun `las plantillas de tablero y los campos llegan con el tablero`() {
        val r = replica()
        r.upsert("board", json("""{"id":"b3","workspace_id":"w1","name":"Alta","is_template":true,"version":1}"""), true)
        r.upsert("board", json("""{"id":"b4","workspace_id":"w1","name":"Cerrada","is_template":true,"closed_at":"2026-12-01T00:00:00Z","version":1}"""), true)
        assertEquals(listOf("b3"), r.boardTemplates().map { it.id })
        r.upsert("custom_field", json("""{"id":"f-old","board_id":"b1","name":"Vieja","type":"text","position":"a0","version":1}"""), true)
        r.applyBoard(
            AppJson.decodeFromString(
                com.jamonete.aediles.core.BoardBootstrap.serializer(),
                """{"board":{"id":"b1","workspace_id":"w1","name":"Tablero","version":2},
                "custom_fields":[{"id":"f1","board_id":"b1","name":"Nueva","type":"checkbox","position":"a0","version":1}]}""",
            ),
        )
        assertEquals(listOf("Nueva"), r.fieldsOf("b1").map { it.name })
        r.purgeBoard("b1")
        assertTrue(r.customFields.isEmpty())
    }
}
