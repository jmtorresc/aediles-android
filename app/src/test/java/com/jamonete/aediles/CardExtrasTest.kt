package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Bootstrap
import com.jamonete.aediles.core.Comment
import com.jamonete.aediles.core.CommentThreads
import com.jamonete.aediles.core.LineDiff
import com.jamonete.aediles.core.OpError
import com.jamonete.aediles.core.OpResult
import com.jamonete.aediles.core.ReminderPresets
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.Snooze
import com.jamonete.aediles.core.TextImages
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
 * Tercera tanda, «Tarjetas»: posponer, recordatorios personales, historial de la descripción
 * (diferencias), comentarios en hilo y fijados, e imágenes dentro del texto.
 */
class CardExtrasTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private fun at(iso: String) = Instant.parse(iso)
    private fun json(text: String): JsonObject = AppJson.parseToJsonElement(text).jsonObject

    // ---- Posponer ----

    @Test
    fun `posponer conserva la hora del vencimiento`() {
        // Miércoles 13 de enero de 2027, 10:00 en Madrid; vence hoy a las 17:30
        val now = at("2027-01-13T09:00:00Z")
        val due = at("2027-01-13T16:30:00Z")
        assertEquals(at("2027-01-14T16:30:00Z"), Snooze.next(Snooze.Option.Tomorrow, due, now, madrid))
        assertEquals(at("2027-01-18T16:30:00Z"), Snooze.next(Snooze.Option.Monday, due, now, madrid))
        assertEquals(at("2027-01-20T16:30:00Z"), Snooze.next(Snooze.Option.Week, due, now, madrid))
        assertEquals(at("2027-01-14T16:30:00Z"), Snooze.next(Snooze.Option.Day, due, now, madrid))
    }

    @Test
    fun `posponer una vencida cuenta desde hoy y sin vencimiento usa las nueve`() {
        val now = at("2027-01-13T09:00:00Z")
        val overdue = at("2027-01-01T07:00:00Z") // 1 de enero a las 8:00 en Madrid
        assertEquals(at("2027-01-20T07:00:00Z"), Snooze.next(Snooze.Option.Week, overdue, now, madrid))
        // Un día más tarde que el vencimiento seguiría en el pasado: mañana a su hora
        assertEquals(at("2027-01-14T07:00:00Z"), Snooze.next(Snooze.Option.Day, overdue, now, madrid))
        assertEquals(at("2027-01-14T08:00:00Z"), Snooze.next(Snooze.Option.Tomorrow, null, now, madrid))
        // Hoy es lunes: «el lunes» es el de la semana que viene
        val monday = at("2027-01-18T09:00:00Z")
        assertEquals(at("2027-01-25T08:00:00Z"), Snooze.next(Snooze.Option.Monday, null, monday, madrid))
    }

    @Test
    fun `las opciones rápidas del recordatorio`() {
        val morning = at("2027-01-13T09:20:30Z") // 10:20 en Madrid
        assertEquals(ReminderPresets.Option.entries, ReminderPresets.available(morning, madrid))
        assertEquals(at("2027-01-13T10:20:00Z"), ReminderPresets.at(ReminderPresets.Option.InOneHour, morning, madrid))
        assertEquals(at("2027-01-13T17:00:00Z"), ReminderPresets.at(ReminderPresets.Option.ThisEvening, morning, madrid))
        assertEquals(at("2027-01-14T08:00:00Z"), ReminderPresets.at(ReminderPresets.Option.TomorrowMorning, morning, madrid))
        assertEquals(at("2027-01-18T08:00:00Z"), ReminderPresets.at(ReminderPresets.Option.NextMonday, morning, madrid))
        // A las 18:00 ya no hay «esta tarde»
        assertFalse(ReminderPresets.Option.ThisEvening in ReminderPresets.available(at("2027-01-13T17:00:00Z"), madrid))
    }

    // ---- Diferencias ----

    @Test
    fun `diferencia por líneas`() {
        val diff = LineDiff.diff("uno\ndos\ntres", "uno\nDOS\ntres\ncuatro")
        assertEquals(
            listOf(
                LineDiff.Line(LineDiff.Kind.Same, "uno"),
                LineDiff.Line(LineDiff.Kind.Removed, "dos"),
                LineDiff.Line(LineDiff.Kind.Added, "DOS"),
                LineDiff.Line(LineDiff.Kind.Same, "tres"),
                LineDiff.Line(LineDiff.Kind.Added, "cuatro"),
            ),
            diff,
        )
        assertEquals(listOf(LineDiff.Line(LineDiff.Kind.Added, "nuevo")), LineDiff.diff("", "nuevo"))
        assertEquals(listOf(LineDiff.Line(LineDiff.Kind.Removed, "viejo")), LineDiff.diff("viejo", ""))
        assertTrue(LineDiff.diff("igual\nigual", "igual\nigual").all { it.kind == LineDiff.Kind.Same })
    }

    // ---- Comentarios ----

    private fun comment(id: String, at: String, parent: String? = null, pinned: String? = null) =
        Comment(id = id, cardId = "c1", body = id, createdAt = at, parentId = parent, pinnedAt = pinned)

    @Test
    fun `hilos de comentarios`() {
        val comments = listOf(
            comment("a", "2027-01-01T10:00:00Z"),
            comment("b", "2027-01-02T10:00:00Z"),
            comment("a2", "2027-01-03T10:00:00Z", parent = "a"),
            comment("a1", "2027-01-02T12:00:00Z", parent = "a"),
            // Su raíz ya no está: se muestra como hilo propio
            comment("huerfana", "2027-01-04T10:00:00Z", parent = "borrada"),
        )
        val threads = CommentThreads.group(comments)
        assertEquals(listOf("huerfana", "b", "a"), threads.map { it.root.id })
        assertEquals(listOf("a1", "a2"), threads.last().replies.map { it.id })
        assertNull(CommentThreads.pinned(comments))
        assertEquals("b", CommentThreads.pinned(comments + comment("b", "2027-01-02T10:00:00Z", pinned = "2027-01-05T00:00:00Z"))?.id)
    }

    private fun replicaWithComments(): Replica = Replica().apply {
        upsert("board", json("""{"id":"b1","workspace_id":"w1","name":"T","my_role":"member","version":1}"""), true)
        upsert("list", json("""{"id":"l1","board_id":"b1","name":"L","position":"a0","version":1}"""), true)
        upsert("card", json("""{"id":"c1","board_id":"b1","list_id":"l1","title":"T","position":"a0","version":1}"""), true)
        setComments(
            "c1",
            listOf(
                json("""{"id":"r1","card_id":"c1","body":"raíz","created_at":"2027-01-01T10:00:00Z","version":1}"""),
                json("""{"id":"h1","card_id":"c1","body":"respuesta","parent_id":"r1","created_at":"2027-01-01T11:00:00Z","version":1}"""),
                json("""{"id":"p1","card_id":"c1","body":"fijado","pinned_at":"2027-01-01T12:00:00Z","version":1}"""),
            ),
        )
        takeChanges()
    }

    @Test
    fun `responder cuelga de la raíz del hilo`() {
        val replica = replicaWithComments()
        val id = replica.createComment("c1", "otra", parentId = "h1")
        assertEquals("r1", replica.comment(id)?.parentId)
        val op = replica.nextBatch().single()
        assertEquals("comment.create", op.type)
        assertEquals("r1", op.data["parent_id"]?.jsonPrimitive?.content)
    }

    @Test
    fun `fijar un comentario suelta el anterior`() {
        val replica = replicaWithComments()
        replica.pinComment("r1", true)
        assertTrue(replica.comment("r1")?.pinnedAt != null)
        assertNull(replica.comment("p1")?.pinnedAt)
        val op = replica.nextBatch().single()
        assertEquals("comment.pin", op.type)
        assertEquals("true", op.data["pinned"]?.jsonPrimitive?.content)
        replica.pinComment("r1", false)
        assertNull(replica.comment("r1")?.pinnedAt)
    }

    // ---- Recordatorios personales en la réplica ----

    @Test
    fun `el recordatorio llega por la sincronización, se quita y se purga con su tablero`() {
        val replica = replicaWithComments()
        replica.upsert("card_reminder", json("""{"card_id":"c1","remind_at":"2027-01-07T08:00:00+00:00"}"""))
        assertEquals("2027-01-07T08:00:00+00:00", replica.reminderOf("c1"))
        assertTrue(replica.takeChanges().reminders)
        replica.remove("card_reminder", "c1")
        assertNull(replica.reminderOf("c1"))

        replica.upsert("card_reminder", json("""{"card_id":"c1","remind_at":"2027-01-07T08:00:00+00:00"}"""))
        replica.purgeBoard("b1")
        assertNull(replica.reminderOf("c1"))
    }

    @Test
    fun `el arranque trae los recordatorios`() {
        val replica = Replica()
        val data = AppJson.decodeFromString(
            Bootstrap.serializer(),
            """{"cursor":5,"me":{"id":"u1","name":"Ana"},"card_reminders":[{"card_id":"c9","remind_at":"2027-02-01T09:00:00+00:00"}]}""",
        )
        replica.applyBootstrap(data)
        assertEquals("2027-02-01T09:00:00+00:00", replica.reminderOf("c9"))
    }

    @Test
    fun `poner un recordatorio se encola y, si se rechaza, vuelve el anterior`() {
        val replica = replicaWithComments()
        replica.upsert("card_reminder", json("""{"card_id":"c1","remind_at":"2027-01-07T08:00:00Z"}"""))
        replica.setReminder("c1", "2027-01-08T08:00:00Z")
        assertEquals("2027-01-08T08:00:00Z", replica.reminderOf("c1"))
        val op = replica.nextBatch().single()
        assertEquals("card.remind", op.type)
        assertEquals("c1", op.entityId)
        assertEquals("2027-01-08T08:00:00Z", op.data["remind_at"]?.jsonPrimitive?.content)
        // La API responde con la tarjeta: el recordatorio no se toca
        replica.settle(listOf(op), listOf(OpResult(op.opId, "applied", json("""{"id":"c1","board_id":"b1","list_id":"l1","title":"T","position":"a0","version":2}"""))))
        assertEquals("2027-01-08T08:00:00Z", replica.reminderOf("c1"))

        replica.setReminder("c1", null)
        assertNull(replica.reminderOf("c1"))
        val remove = replica.nextBatch().single()
        replica.settle(listOf(remove), listOf(OpResult(remove.opId, "rejected", null, OpError("forbidden", "No"))))
        assertEquals("2027-01-08T08:00:00Z", replica.reminderOf("c1"))
    }

    // ---- Imágenes dentro del texto ----

    @Test
    fun `una línea con solo una imagen adjunta se separa del Markdown`() {
        val id = "0190a3b4-1c2d-7e8f-9a0b-1c2d3e4f5a6b"
        val parts = TextImages.split("Antes\n\n![Plano de la planta](attachment:$id)\nDespués con ![inline](attachment:$id) dentro")
        assertEquals(3, parts.size)
        assertEquals(TextImages.Part.Markdown("Antes"), parts[0])
        assertEquals(id, (parts[1] as TextImages.Part.Image).attachmentId)
        assertEquals("Plano de la planta", (parts[1] as TextImages.Part.Image).alt)
        assertTrue(parts[2] is TextImages.Part.Markdown)
        // Ni direcciones externas ni dentro de un bloque de código
        assertFalse(TextImages.hasImages("![x](https://example.org/a.png)"))
        assertFalse(TextImages.hasImages("```\n![x](attachment:$id)\n```"))
        assertNull(TextImages.reference("![x](attachment:no-es-un-id)"))
    }

    @Test
    fun `insertar una imagen va en una línea propia`() {
        val ref = TextImages.markdown("0190a3b4-1c2d-7e8f-9a0b-1c2d3e4f5a6b", "foto [1].jpg")
        assertEquals("![foto 1.jpg](attachment:0190a3b4-1c2d-7e8f-9a0b-1c2d3e4f5a6b)", ref)
        val (text, cursor) = TextImages.insert("Hola mundo", 4, ref)
        assertEquals("Hola\n$ref\n mundo", text)
        assertEquals(5 + ref.length, cursor)
        assertEquals("$ref\n" to ref.length, TextImages.insert("", 0, ref))
        assertEquals("a\n$ref\n" to 2 + ref.length, TextImages.insert("a\n", 2, ref))
    }
}
