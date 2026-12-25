package com.jamonete.aediles.data

import com.jamonete.aediles.core.UUID_PATTERN
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Miniaturas de las portadas de imagen de las tarjetas (docs/personalizacion.md#portadas-con-imagen).
 * Se descargan con la sesión (`GET /cards/{id}/cover/{adjunto}`) y se guardan en la caché de la
 * aplicación por el id del adjunto, cuyo contenido no cambia: lo guardado no caduca y se ve sin
 * conexión. Al cerrar la sesión (o entrar con otra cuenta) se borran.
 */
class CoverImages(
    private val dir: File,
    private val download: suspend (cardId: String, attachmentId: String) -> ByteArray,
) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Fichero de la portada, descargándolo si hace falta; null si no se puede (sin red, sin acceso). */
    suspend fun file(cardId: String, attachmentId: String): File? {
        if (!UUID_PATTERN.matches(cardId) || !UUID_PATTERN.matches(attachmentId)) return null
        val key = attachmentId.lowercase()
        val target = File(dir, "$key.webp")
        // Una sola descarga por imagen aunque la pidan varias tarjetas a la vez (las espejo)
        val lock = locks.getOrPut(key) { Mutex() }
        return lock.withLock {
            if (withContext(Dispatchers.IO) { target.isFile }) return@withLock target
            val bytes = try {
                download(cardId, attachmentId)
            } catch (_: ApiException) {
                return@withLock null
            }
            withContext(Dispatchers.IO) {
                try {
                    dir.mkdirs()
                    val partial = File(dir, "$key.part")
                    partial.writeBytes(bytes)
                    if (partial.renameTo(target)) target else null.also { partial.delete() }
                } catch (_: IOException) {
                    null
                }
            }
        }.also { file ->
            // Con la imagen ya guardada no hace falta turno (quien llegue después la encuentra)
            if (file != null) locks.remove(key, lock)
        }
    }

    /** Borra las portadas que ya no usa ninguna tarjeta de la réplica. */
    suspend fun keepOnly(attachmentIds: Set<String>) = withContext(Dispatchers.IO) {
        val keep = attachmentIds.map(String::lowercase).toSet()
        dir.listFiles()?.forEach { file -> if (file.name.substringBefore('.') !in keep) file.delete() }
        Unit
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        dir.deleteRecursively()
        Unit
    }
}
