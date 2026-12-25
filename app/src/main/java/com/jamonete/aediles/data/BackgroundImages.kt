package com.jamonete.aediles.data

import com.jamonete.aediles.core.Background
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Imágenes de fondo de los tableros (docs/personalizacion.md#fondos-de-tablero). Se descargan
 * con la sesión, como el resto del tablero, y se guardan por su nombre en la caché de la
 * aplicación: el nombre cambia con cada imagen, así que lo guardado nunca caduca. Al cerrar la
 * sesión (o entrar con otra cuenta) se borran.
 */
class BackgroundImages(
    private val dir: File,
    private val download: suspend (boardId: String, name: String, thumbnail: Boolean) -> ByteArray,
) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Fichero con la imagen (o su miniatura), descargándolo si hace falta; null si no se puede. */
    suspend fun file(boardId: String, name: String, thumbnail: Boolean): File? {
        if (!Background.IMAGE_NAME.matches(name)) return null
        val key = if (thumbnail) "$name.thumb" else name
        val target = File(dir, "$key.webp")
        // Una sola descarga por imagen aunque la pidan varias pantallas a la vez
        val lock = locks.getOrPut(key) { Mutex() }
        return lock.withLock {
            if (withContext(Dispatchers.IO) { target.isFile }) return@withLock target
            val bytes = try {
                download(boardId, name, thumbnail)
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

    /** Borra las imágenes que ya no usa ningún tablero (las de fondos que han cambiado). */
    suspend fun keepOnly(names: Set<String>) = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { file -> if (file.name.substringBefore('.') !in names) file.delete() }
        Unit
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        dir.deleteRecursively()
        Unit
    }
}
