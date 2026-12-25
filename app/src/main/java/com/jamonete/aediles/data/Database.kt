package com.jamonete.aediles.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.jamonete.aediles.core.ReplicaStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Réplica local en Room: cada entidad como JSON por tipo e id, la cola de operaciones en su
 * orden y algunos metadatos (cursor, usuario). Excluida de las copias de seguridad
 * (`allowBackup=false`) y borrada al cerrar sesión.
 */
@Entity(tableName = "entities", primaryKeys = ["kind", "id"])
data class EntityRow(val kind: String, val id: String, val data: String)

@Entity(tableName = "ops")
data class OpRow(@androidx.room.PrimaryKey(autoGenerate = true) val seq: Long = 0, val opId: String, val data: String)

@Entity(tableName = "meta", primaryKeys = ["key"])
data class MetaRow(val key: String, val value: String)

@Dao
interface ReplicaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: EntityRow)

    @Query("DELETE FROM entities WHERE kind = :kind AND id = :id")
    suspend fun delete(kind: String, id: String)

    @Query("DELETE FROM entities WHERE kind IN (:kinds)")
    suspend fun deleteKinds(kinds: List<String>)

    @Query("SELECT * FROM entities")
    suspend fun entities(): List<EntityRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setMeta(row: MetaRow)

    @Query("DELETE FROM meta WHERE key = :key")
    suspend fun deleteMeta(key: String)

    @Query("SELECT * FROM meta")
    suspend fun meta(): List<MetaRow>

    /** Una operación reintentada conserva su sitio: se borra y se vuelve a añadir al final. */
    @Query("DELETE FROM ops WHERE opId = :opId")
    suspend fun removeOp(opId: String)

    @Insert
    suspend fun insertOp(row: OpRow)

    @Query("SELECT data FROM ops ORDER BY seq")
    suspend fun ops(): List<String>

    @Query("DELETE FROM entities")
    suspend fun clearEntities()

    @Query("DELETE FROM ops")
    suspend fun clearOps()

    @Query("DELETE FROM meta")
    suspend fun clearMeta()
}

@Database(entities = [EntityRow::class, OpRow::class, MetaRow::class], version = 1, exportSchema = true)
abstract class AedilesDatabase : RoomDatabase() {
    abstract fun replica(): ReplicaDao

    companion object {
        fun open(context: Context): AedilesDatabase =
            Room.databaseBuilder(context, AedilesDatabase::class.java, "replica.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}

/**
 * Escrituras de la réplica en Room, en orden y fuera del hilo principal. Las de un
 * [batch] van en una sola transacción.
 */
class RoomReplicaStore(private val db: AedilesDatabase) : ReplicaStore {
    private sealed interface Write
    private data class Put(val row: EntityRow) : Write
    private data class Delete(val kind: String, val id: String) : Write
    private data class DeleteKinds(val kinds: List<String>) : Write
    private data class Meta(val key: String, val value: String?) : Write
    private data class PushOp(val opId: String, val data: String) : Write
    private data class RemoveOp(val opId: String) : Write
    private data object Clear : Write
    private data class Batch(val writes: List<Write>) : Write
    /** Marca: se completa cuando todo lo anterior ya está en Room. */
    private data class Barrier(val done: CompletableDeferred<Unit>) : Write

    private val writes = Channel<Write>(Channel.UNLIMITED)
    private var collecting: MutableList<Write>? = null
    private val dao = db.replica()

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (write in writes) {
                runCatching {
                    if (write is Batch) db.withTransaction { write.writes.forEach { apply(it) } } else apply(write)
                }
            }
        }
    }

    private suspend fun apply(write: Write) {
        when (write) {
            is Put -> dao.put(write.row)
            is Delete -> dao.delete(write.kind, write.id)
            is DeleteKinds -> dao.deleteKinds(write.kinds)
            is Meta -> if (write.value == null) dao.deleteMeta(write.key) else dao.setMeta(MetaRow(write.key, write.value))
            is PushOp -> {
                dao.removeOp(write.opId)
                dao.insertOp(OpRow(opId = write.opId, data = write.data))
            }
            is RemoveOp -> dao.removeOp(write.opId)
            Clear -> db.withTransaction { dao.clearEntities(); dao.clearOps(); dao.clearMeta() }
            is Batch -> write.writes.forEach { apply(it) }
            is Barrier -> write.done.complete(Unit)
        }
    }

    private fun send(write: Write) {
        collecting?.let { it += write; return }
        writes.trySend(write)
    }

    override fun put(kind: String, id: String, json: String) = send(Put(EntityRow(kind, id, json)))
    override fun delete(kind: String, id: String) = send(Delete(kind, id))
    override fun deleteKinds(kinds: List<String>) = send(DeleteKinds(kinds))
    override fun setMeta(key: String, value: String?) = send(Meta(key, value))
    override fun pushOp(opId: String, json: String) = send(PushOp(opId, json))
    override fun removeOp(opId: String) = send(RemoveOp(opId))
    override fun clear() = send(Clear)

    override fun batch(block: () -> Unit) {
        if (collecting != null) return block()
        val list = mutableListOf<Write>()
        collecting = list
        try {
            block()
        } finally {
            collecting = null
            writes.trySend(Batch(list))
        }
    }

    /**
     * Espera a que todo lo escrito hasta ahora esté en Room (p. ej. antes de que el sistema pare
     * el proceso tras una acción de una notificación). Como mucho [timeoutMs].
     */
    suspend fun awaitIdle(timeoutMs: Long = 5_000) {
        val done = CompletableDeferred<Unit>()
        writes.trySend(Barrier(done))
        withTimeoutOrNull(timeoutMs) { done.await() }
    }

    /** Lee todo lo guardado (al arrancar). */
    suspend fun load(): Triple<List<Triple<String, String, String>>, List<String>, Map<String, String>> =
        Triple(dao.entities().map { Triple(it.kind, it.id, it.data) }, dao.ops(), dao.meta().associate { it.key to it.value })
}
