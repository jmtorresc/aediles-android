package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.BoardBootstrap
import com.jamonete.aediles.core.ChangeItem
import com.jamonete.aediles.core.OpError
import com.jamonete.aediles.core.OpResult
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReplicaStore
import com.jamonete.aediles.core.Scope
import com.jamonete.aediles.core.WireOp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La réplica y su cola (mismas situaciones que las pruebas de la web y del escritorio). */
class ReplicaTest {
    private fun json(text: String): JsonObject = AppJson.parseToJsonElement(text).jsonObject

    private fun board(id: String, version: Int) =
        json("""{"id":"$id","workspace_id":"w1","name":"Tablero","my_role":"admin","starred":true,"version":$version}""")

    private fun card(id: String, list: String, title: String, version: Int) =
        json("""{"id":"$id","board_id":"b1","list_id":"$list","title":"$title","position":"a0","version":$version}""")

    private fun replica(store: ReplicaStore = ReplicaStore.None) = Replica(store).apply {
        upsert("board", board("b1", 1), true)
        upsert("list", json("""{"id":"l1","board_id":"b1","name":"Por hacer","position":"a0","version":1}"""), true)
        upsert("list", json("""{"id":"l2","board_id":"b1","name":"Hecho","position":"a1","version":1}"""), true)
        upsert("card", card("c1", "l1", "Primera", 3), true)
        takeChanges()
    }

    private fun applied(op: WireOp, entity: JsonObject?) = OpResult(op.opId, "applied", entity)
    private fun rejected(op: WireOp, entity: JsonObject?) = OpResult(op.opId, "rejected", entity, OpError("forbidden", "No puedes"))
    private fun change(entity: String, id: String, data: JsonObject?, op: String = "upsert", scope: Scope = Scope("board", "b1")) =
        ChangeItem(1, scope, entity, id, op, data)

    @Test
    fun appliesOptimisticallyAndConfirms() {
        val r = replica()
        r.updateCard("c1", mapOf("title" to JsonPrimitive("Nuevo")))
        assertEquals("Nuevo", r.cards.getValue("c1").title)
        val changes = r.takeChanges()
        assertTrue(changes.queue && "b1" in changes.boards && "c1" in changes.cards)
        val batch = r.nextBatch()
        assertEquals("card.update", batch.single().type)
        assertTrue(r.settle(batch, listOf(applied(batch[0], card("c1", "l1", "Nuevo", 4)))).isEmpty())
        assertEquals(4L, r.cards.getValue("c1").version)
        assertEquals(0, r.pendingCount)
    }

    @Test
    fun revertsWhenRejected() {
        val r = replica()
        r.updateCard("c1", mapOf("title" to JsonPrimitive("Nuevo")))
        val batch = r.nextBatch()
        assertEquals(listOf(Replica.Notice.Rejected("No puedes")), r.settle(batch, listOf(rejected(batch[0], null))))
        assertEquals("Primera", r.cards.getValue("c1").title)
    }

    @Test
    fun undoesARejectedCreation() {
        val r = replica()
        val id = r.createCard(Replica.Place.InList("l1"), "Nueva")
        assertEquals(id, r.cardsOfList("l1").last().id)
        val batch = r.nextBatch()
        r.settle(batch, listOf(rejected(batch[0], null)))
        assertFalse(id in r.cards)
    }

    @Test
    fun retriesErrorsAndGivesUpAfterTheLimit() {
        val r = replica()
        r.completeCard("c1", true)
        assertTrue(r.cards.getValue("c1").isCompleted)
        var rounds = 0
        while (r.pendingCount > 0) {
            rounds++
            val batch = r.nextBatch()
            r.settle(batch, listOf(OpResult(batch[0].opId, "error")))
        }
        assertEquals(Replica.MAX_ATTEMPTS, rounds)
        assertFalse(r.cards.getValue("c1").isCompleted)
    }

    @Test
    fun defersEchoesWhilePendingAndAppliesTheNewestLater() {
        val r = replica()
        r.updateCard("c1", mapOf("title" to JsonPrimitive("Local")))
        r.applyChange(change("card", "c1", card("c1", "l1", "Remoto", 9)))
        assertEquals("Local", r.cards.getValue("c1").title)
        val batch = r.nextBatch()
        r.settle(batch, listOf(applied(batch[0], card("c1", "l1", "Local", 8))))
        assertEquals("Remoto", r.cards.getValue("c1").title)
    }

    @Test
    fun ignoresOlderVersionsAndKeepsViewerFields() {
        val r = replica()
        r.applyChange(change("card", "c1", card("c1", "l1", "Viejo", 2)))
        assertEquals("Primera", r.cards.getValue("c1").title)
        r.applyChange(change("board", "b1", json("""{"id":"b1","workspace_id":"w1","name":"Otro","starred":null,"version":2}""")))
        assertEquals("Otro", r.boards.getValue("b1").name)
        assertEquals("admin", r.boards.getValue("b1").myRole)
        assertTrue(r.boards.getValue("b1").starred)
    }

    @Test
    fun asksForASyncOrABoardDownload() {
        val r = replica()
        assertEquals(listOf(Replica.Followup.Sync), r.applyChange(change("card", "c1", null)))
        assertEquals(
            listOf(Replica.Followup.LoadBoard("b2")),
            r.applyChange(change("board", "b2", board("b2", 1), scope = Scope("user", "u1"))),
        )
    }

    @Test
    fun movesCardsBetweenListsAndToTheInbox() {
        val r = replica()
        r.moveCard("c1", Replica.Place.InList("l2"), "a5")
        assertTrue(r.cardsOfList("l1").isEmpty())
        r.moveCard("c1", Replica.Place.Inbox, "a0")
        val card = r.cards.getValue("c1")
        assertTrue(card.inbox)
        assertNull(card.boardId)
        assertEquals(json("""{"position":"a0","inbox":true}"""), r.nextBatch()[1].data)
    }

    @Test
    fun purgesABoardWithItsPendingOperations() {
        val r = replica()
        r.createCard(Replica.Place.InList("l1"), "Sin enviar")
        r.createCard(Replica.Place.Inbox, "De la bandeja")
        r.applyChange(change("board", "b1", null, op = "purge"))
        assertTrue(r.boards.isEmpty() && r.lists.isEmpty())
        assertEquals(1, r.cards.size)
        assertEquals(1, r.pendingCount)
        assertTrue("b1" in r.takeChanges().purged)
    }

    @Test
    fun replacesBoardContentButKeepsPendingCreations() {
        val r = replica()
        val offline = r.createCard(Replica.Place.InList("l1"), "Sin conexión")
        val snapshot = AppJson.decodeFromString(
            BoardBootstrap.serializer(),
            """{"board":${board("b1", 5)},"members":[{"id":"u1","name":"Ana","username":"ana","role":"admin"}],
               "lists":[{"id":"l1","board_id":"b1","name":"Por hacer","position":"a0","version":1}],
               "cards":[${card("c2", "l1", "Del servidor", 1)}]}""",
        )
        r.applyBoard(snapshot)
        assertFalse("c1" in r.cards)
        assertFalse("l2" in r.lists)
        assertTrue("c2" in r.cards && offline in r.cards)
        assertEquals("Ana", r.membersOf("b1").single().user.name)
        assertTrue("b1" in r.loadedBoards)
    }

    @Test
    fun persistsAndReloadsWithTheStore() {
        val store = MemoryStore()
        val r = replica(store)
        r.createCard(Replica.Place.Inbox, "Idea")
        val reloaded = Replica(store)
        reloaded.load(store.entities.map { (key, value) -> Triple(key.first, key.second, value) }, store.ops.values.toList(), store.meta)
        assertEquals("Idea", reloaded.inboxCards().single().title)
        assertEquals(1, reloaded.pendingCount)
        reloaded.reset()
        assertTrue(store.entities.isEmpty() && store.ops.isEmpty())
    }

    @Test
    fun editsChecklistsCommentsAndLabelsLocally() {
        val r = replica()
        val checklist = r.createChecklist("c1", "Pasos")
        val item = r.createItem(checklist, "Uno")
        r.updateItem(item, checked = true)
        assertTrue(r.items.getValue(item).checked)
        r.setComments("c1", emptyList())
        val comment = r.createComment("c1", "Hola")
        r.react(comment, "👍", true)
        assertEquals(1, r.commentsOf("c1")!!.single().reactions.single().count)
        r.deleteComment(comment)
        assertTrue(r.commentsOf("c1")!!.isEmpty())
        val label = r.createLabel("b1", "green", "Urgente")
        r.toggleLabel("c1", label, true)
        assertEquals(listOf(label), r.cards.getValue("c1").labelIds)
        r.deleteLabel(label)
        assertTrue(r.cards.getValue("c1").labelIds.isEmpty())
    }

    @Test
    fun convertsAChecklistItemIntoACardRightAfterItsCard() {
        val r = replica()
        r.upsert("card", json("""{"id":"c2","board_id":"b1","list_id":"l1","title":"Segunda","position":"a5","version":1}"""), true)
        r.upsert("board_member", json("""{"board_id":"b1","user":{"id":"u2","name":"Ana"},"role":"member"}"""), true)
        r.upsert("checklist", json("""{"id":"k1","card_id":"c1","title":"Pasos","position":"a0","version":1}"""), true)
        r.upsert("checklist_item", json("""{"id":"i1","checklist_id":"k1","text":"Esto merece tarjeta","position":"a0","due_at":"2026-12-24T10:00:00Z","assignee_id":"u2","version":1}"""), true)
        r.takeChanges()

        val id = r.convertItem("i1", "l1")!!
        val card = r.cards.getValue(id)
        assertEquals("Esto merece tarjeta", card.title)
        assertEquals("2026-12-24T10:00:00Z", card.dueAt)
        assertEquals(listOf("u2"), card.memberIds)
        assertNull(r.items["i1"])
        // Justo detrás de la tarjeta de origen, antes de la siguiente
        assertEquals(listOf("c1", id, "c2"), r.cardsOfList("l1").map { it.id })
        val op = r.nextBatch().single()
        assertEquals("checklist_item.convert", op.type)
        assertEquals("i1", op.entityId)
        assertEquals(id, op.data["card_id"]?.let { (it as JsonPrimitive).content })

        // El servidor confirma y devuelve la tarjeta nueva
        r.settle(listOf(op), listOf(applied(op, json("""{"id":"$id","board_id":"b1","list_id":"l1","title":"Esto merece tarjeta","position":"${card.position}","member_ids":["u2"],"version":2}"""))))
        assertEquals(2L, r.cards.getValue(id).version)
        assertNull(r.items["i1"])
    }

    @Test
    fun undoesTheConversionWhenRejected() {
        val r = replica()
        r.upsert("checklist", json("""{"id":"k1","card_id":"c1","title":"Pasos","position":"a0","version":1}"""), true)
        r.upsert("checklist_item", json("""{"id":"i1","checklist_id":"k1","text":"Uno","position":"a0","assignee_id":"u9","version":1}"""), true)
        r.takeChanges()

        val id = r.convertItem("i1", "l2")!!
        // u9 no es del tablero: no pasa a miembro; en otra lista, va al final
        assertTrue(r.cards.getValue(id).memberIds.isEmpty())
        val op = r.nextBatch().single()
        val notices = r.settle(listOf(op), listOf(rejected(op, null)))
        assertEquals(1, notices.size)
        assertNull(r.cards[id])
        assertEquals("Uno", r.items.getValue("i1").text)
    }

    @Test
    fun generatesVersion7Ids() {
        val id = Replica.newId()
        assertEquals('7', id[14])
        assertTrue(id[19] in "89ab")
    }

    /** Almacén en memoria para comprobar lo que se escribe. */
    private class MemoryStore : ReplicaStore {
        val entities = linkedMapOf<Pair<String, String>, String>()
        val ops = linkedMapOf<String, String>()
        val meta = mutableMapOf<String, String>()
        override fun put(kind: String, id: String, json: String) { entities[kind to id] = json }
        override fun delete(kind: String, id: String) { entities.remove(kind to id) }
        override fun deleteKinds(kinds: List<String>) { entities.keys.removeAll { it.first in kinds } }
        override fun setMeta(key: String, value: String?) { if (value == null) meta.remove(key) else meta[key] = value }
        override fun pushOp(opId: String, json: String) { ops.remove(opId); ops[opId] = json }
        override fun removeOp(opId: String) { ops.remove(opId) }
        override fun clear() { entities.clear(); ops.clear(); meta.clear() }
        override fun batch(block: () -> Unit) = block()
    }

    @Test
    fun `un aviso descartado desaparece al momento y vuelve si el servidor no lo borra`() {
        val saved = mutableMapOf<String, String>()
        val store = object : ReplicaStore by ReplicaStore.None {
            override fun put(kind: String, id: String, json: String) { saved[id] = json }
            override fun delete(kind: String, id: String) { saved.remove(id) }
            override fun batch(block: () -> Unit) = block()
        }
        val fromServer = listOf(json("""{"id":"n1","type":"card.comment"}"""), json("""{"id":"n2","type":"card.comment"}"""))
        val r = Replica(store)
        r.setNotifications(fromServer)
        r.takeChanges()
        val removed = r.dismissNotifications("n1")
        assertEquals(listOf("n1"), removed.map { it.id })
        assertEquals(setOf("n2"), r.notifications.keys)
        assertEquals(setOf("n2"), saved.keys)
        assertTrue(r.takeChanges().notifications)
        // Una lista pedida antes de que el servidor lo borre no lo devuelve
        r.setNotifications(fromServer)
        assertEquals(setOf("n2"), r.notifications.keys)
        // La petición falla: vuelve
        r.restoreNotifications(removed)
        assertEquals(setOf("n1", "n2"), r.notifications.keys)
        assertEquals(setOf("n1", "n2"), saved.keys)
        // Descartar todos, y el servidor los borra
        assertEquals(2, r.dismissNotifications(null).size)
        r.dismissalSent(listOf("n1", "n2"))
        assertTrue(r.notifications.isEmpty() && saved.isEmpty())
        assertTrue(r.dismissNotifications(null).isEmpty())
    }

    @Test
    fun `el borrado de un aviso que llega por la sincronización lo quita`() {
        val r = Replica()
        r.setNotifications(listOf(json("""{"id":"n1","type":"card.comment"}""")))
        r.takeChanges()
        r.applyChange(change("notification", "n1", null, op = "delete", scope = Scope("user", "u1")))
        assertTrue(r.notifications.isEmpty())
        assertTrue(r.takeChanges().notifications)
    }

    @Test
    fun `los avisos leídos sin conexión siguen leídos y pendientes hasta que el servidor lo sabe`() {
        val saved = mutableMapOf<String, String?>()
        val store = object : ReplicaStore by ReplicaStore.None {
            override fun setMeta(key: String, value: String?) { saved[key] = value }
        }
        val fromServer = listOf(json("""{"id":"n1","type":"card.comment"}"""), json("""{"id":"n2","type":"card.comment"}"""))
        val r = Replica(store)
        r.setNotifications(fromServer)
        assertEquals(listOf("n1"), r.markRead("n1"))
        assertEquals("n1", saved["reads_pending"])
        // La lista del servidor, que aún no lo sabe, no lo devuelve a «no leído»
        r.setNotifications(fromServer)
        assertTrue(r.notifications.getValue("n1").readAt != null)
        assertNull(r.notifications.getValue("n2").readAt)
        // Tras cerrar y abrir la aplicación siguen pendientes
        val reopened = Replica().apply { load(emptyList(), emptyList(), mapOf("reads_pending" to "n1")) }
        assertEquals(setOf("n1"), reopened.pendingReads)
        r.readsSent(listOf("n1"))
        assertTrue(r.pendingReads.isEmpty())
        assertNull(saved["reads_pending"])
        // «Todos»: quedan pendientes los que estaban sin leer
        assertEquals(listOf("n2"), r.markRead(null))
    }
}
