package com.jamonete.aediles.data

import com.jamonete.aediles.core.Attachment
import com.jamonete.aediles.core.UUID_PATTERN
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Adjuntos descargados para verlos o abrirlos en otra aplicación
 * (docs/personalizacion.md#vista-previa-de-adjuntos). Van a la caché, en una carpeta por adjunto, y
 * se borran al abrir la aplicación y al cerrar la sesión. A otra aplicación solo se le da acceso al
 * fichero que se le abre (`FileProvider`).
 */
class OpenedFiles(
    private val dir: File,
    private val download: suspend (attachment: Attachment, target: File) -> Unit,
) {
    /** El fichero, descargándolo si hace falta. Lanza [ApiException] si no se puede. */
    suspend fun file(attachment: Attachment): File {
        require(UUID_PATTERN.matches(attachment.id)) { "Identificador no válido" }
        val folder = File(dir, attachment.id.lowercase())
        val target = File(folder, safeFileName(attachment.name))
        if (withContext(Dispatchers.IO) { target.isFile }) return target
        val partial = File(folder, ".descarga")
        withContext(Dispatchers.IO) { folder.mkdirs() }
        download(attachment, partial)
        withContext(Dispatchers.IO) { partial.renameTo(target) }
        return target
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        dir.deleteRecursively()
        Unit
    }
}

/** Nombre de fichero seguro: sin rutas ni caracteres de control, sin punto inicial y con su extensión. */
fun safeFileName(name: String): String {
    val clean = name.map { if (it == '/' || it == '\\' || it.isISOControl()) '_' else it }.joinToString("").trim().trimStart('.').trim()
    val extension = clean.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
    var stem = if (extension.isEmpty()) clean.trimEnd('.') else clean.removeSuffix(extension)
    // El límite de los sistemas de ficheros es de 255 bytes
    while (stem.isNotEmpty() && stem.toByteArray().size + extension.toByteArray().size > 200) stem = stem.dropLast(1)
    return if (stem.isEmpty()) "attachment$extension" else stem + extension
}
