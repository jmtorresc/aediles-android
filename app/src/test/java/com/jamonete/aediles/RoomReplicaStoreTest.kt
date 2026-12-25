package com.jamonete.aediles

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jamonete.aediles.data.AedilesDatabase
import com.jamonete.aediles.data.RoomReplicaStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** La réplica guardada en Room: escrituras en orden, lotes y la cola de operaciones. */
@RunWith(AndroidJUnit4::class)
class RoomReplicaStoreTest {
    private lateinit var db: AedilesDatabase
    private lateinit var store: RoomReplicaStore
    private var marks = 0

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AedilesDatabase::class.java).build()
        store = RoomReplicaStore(db)
    }

    @After fun close() = db.close()

    /** Las escrituras van en segundo plano y en orden: basta esperar a una marca escrita al final. */
    private fun saved() = runBlocking {
        val mark = "${++marks}"
        store.setMeta("test-mark", mark)
        withTimeout(5_000) {
            while (store.load().third["test-mark"] != mark) delay(10)
        }
        store.load().let { (entities, ops, meta) -> Triple(entities, ops, meta - "test-mark") }
    }

    @Test
    fun `guarda y borra entidades y metadatos`() {
        store.put("board", "b1", """{"id":"b1"}""")
        store.put("card", "c1", """{"id":"c1","title":"Uno"}""")
        store.put("card", "c1", """{"id":"c1","title":"Dos"}""")
        store.setMeta("cursor", "42")
        store.delete("board", "b1")
        val (entities, _, meta) = saved()
        assertEquals(listOf(Triple("card", "c1", """{"id":"c1","title":"Dos"}""")), entities)
        assertEquals(mapOf("cursor" to "42"), meta)

        store.setMeta("cursor", null)
        assertEquals(emptyMap<String, String>(), saved().third)
    }

    @Test
    fun `la cola conserva el orden y una operación repetida pasa al final`() {
        store.pushOp("op1", "uno")
        store.pushOp("op2", "dos")
        store.pushOp("op3", "tres")
        store.pushOp("op1", "uno otra vez")
        store.removeOp("op2")
        assertEquals(listOf("tres", "uno otra vez"), saved().second)
    }

    @Test
    fun `un lote se guarda entero y en orden`() {
        store.put("list", "l1", "{}")
        store.batch {
            store.put("card", "c1", "{}")
            store.put("card", "c2", "{}")
            // Un lote dentro de otro se une al de fuera
            store.batch { store.deleteKinds(listOf("list")) }
            store.pushOp("op1", "{}")
        }
        val (entities, ops, _) = saved()
        assertEquals(setOf("c1", "c2"), entities.map { it.second }.toSet())
        assertTrue(entities.all { it.first == "card" })
        assertEquals(listOf("{}"), ops)
    }

    @Test
    fun `cerrar sesión lo borra todo`() {
        store.put("card", "c1", "{}")
        store.pushOp("op1", "{}")
        store.setMeta("user", "u1")
        store.clear()
        val (entities, ops, meta) = saved()
        assertTrue(entities.isEmpty())
        assertTrue(ops.isEmpty())
        assertTrue(meta.isEmpty())
    }

    @Test
    fun `el recordatorio personal se guarda y vuelve al arrancar`() {
        val replica = com.jamonete.aediles.core.Replica(store)
        replica.upsert(
            "card_reminder",
            com.jamonete.aediles.core.AppJson.parseToJsonElement("""{"card_id":"c1","remind_at":"2027-01-07T08:00:00Z"}""")
                as kotlinx.serialization.json.JsonObject,
        )
        val (entities, ops, meta) = saved()
        val reloaded = com.jamonete.aediles.core.Replica().apply { load(entities, ops, meta) }
        assertEquals("2027-01-07T08:00:00Z", reloaded.reminderOf("c1"))

        replica.remove("card_reminder", "c1")
        val (after, afterOps, afterMeta) = saved()
        assertEquals(null, com.jamonete.aediles.core.Replica().apply { load(after, afterOps, afterMeta) }.reminderOf("c1"))
    }

    @Test
    fun `awaitIdle espera a que se guarde lo escrito`() = runBlocking {
        store.put("card", "c2", """{"id":"c2"}""")
        store.awaitIdle()
        assertTrue(store.load().first.any { it.second == "c2" })
    }
}
