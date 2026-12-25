package com.jamonete.aediles.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat

/**
 * Fotos y ficheros que otra aplicación comparte con Aediles («Compartir»): van a una tarjeta
 * nueva de la bandeja o se adjuntan a una tarjeta (docs/sincronizacion.md, adjuntos).
 *
 * La actividad que los recibe está exportada: cualquier aplicación puede mandarle cualquier
 * dirección. Solo valen las `content://` de otras aplicaciones, que llegan con permiso de lectura
 * temporal. Un `file://` (o una dirección de un proveedor propio) haría que Aediles leyera sus
 * propios ficheros privados, como la base de datos, y los subiera a una tarjeta.
 */
object SharedFiles {
    /** Ficheros por envío, como mucho. */
    const val MAX_FILES = 10

    /** Lo que admite la API por adjunto (`AttachmentController::MAX_SIZE_KB`). */
    const val MAX_BYTES = 25L * 1024 * 1024

    data class File(val name: String, val mime: String, val bytes: ByteArray)

    /**
     * Dirección aceptable para leer lo compartido: solo `content://` de otra aplicación. Android
     * admite `usuario@autoridad` y quita el usuario al buscar el proveedor: con «@» se colaría
     * una autoridad propia, así que no vale.
     */
    fun acceptable(scheme: String?, authority: String?, ownPackage: String): Boolean =
        scheme.equals("content", ignoreCase = true) && !authority.isNullOrBlank() && '@' !in authority &&
            authority != ownPackage && !authority.startsWith("$ownPackage.")

    /** Las direcciones compartidas en un `ACTION_SEND` o `ACTION_SEND_MULTIPLE` (las válidas). */
    fun fromIntent(context: Context, intent: Intent): List<Uri> {
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        return uris.filter { acceptable(it.scheme, it.authority, context.packageName) }.distinct().take(MAX_FILES)
    }

    sealed interface Read {
        data class Ok(val file: File) : Read
        data object TooBig : Read
        data object Unreadable : Read
    }

    /**
     * Lee un fichero de otra aplicación, compartido o elegido en el selector del sistema, como
     * mucho [maxBytes]. Bloquea: fuera del hilo principal. El proveedor es código ajeno y sus
     * fallos llegan como cualquier `RuntimeException`: ninguno cierra la aplicación. Sin nombre
     * visible, [fallbackName].
     */
    fun read(context: Context, uri: Uri, maxBytes: Long = MAX_BYTES, fallbackName: String = "file"): Read {
        if (!acceptable(uri.scheme, uri.authority, context.packageName)) return Read.Unreadable
        val resolver = context.contentResolver
        return try {
            val name = name(context, uri) ?: fallbackName
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val bytes = resolver.openInputStream(uri)?.use { input ->
                val data = input.readNBytesCompat(maxBytes + 1)
                if (data.size > maxBytes) return Read.TooBig
                data
            } ?: return Read.Unreadable
            Read.Ok(File(name.take(255), mime, bytes))
        } catch (_: RuntimeException) {
            Read.Unreadable
        } catch (_: java.io.IOException) {
            Read.Unreadable
        } catch (_: OutOfMemoryError) {
            Read.TooBig
        }
    }

    /** Nombre visible de un fichero de otra aplicación, si lo da (bloquea: fuera del hilo principal). */
    fun name(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    } catch (_: RuntimeException) {
        null
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (total < limit) {
            val read = read(buffer, 0, minOf(buffer.size.toLong(), limit - total).toInt())
            if (read < 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }
}
