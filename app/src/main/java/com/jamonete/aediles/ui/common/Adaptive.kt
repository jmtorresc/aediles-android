package com.jamonete.aediles.ui.common

import android.content.ClipDescription
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.Session
import kotlinx.serialization.json.JsonPrimitive

/**
 * Anchos de ventana de Material 3 (window size classes). Por debajo de [Medium], el móvil: una
 * lista por página y el detalle en una hoja inferior. Desde [Medium] caben varias listas a la
 * vez; desde [Expanded], el detalle de la tarjeta va en un panel al lado; desde [Large] (una
 * tableta grande en apaisado, como la Galaxy Tab S8 Ultra) las listas y el panel son más anchos.
 */
object WindowWidth {
    val Medium = 600.dp
    val Expanded = 840.dp
    val Large = 1200.dp
}

/** Ancho de la ventana de la aplicación (cambia al girar, en pantalla dividida o en DeX). */
@Composable
fun windowWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/** Tarjeta abierta en el panel lateral (pantallas anchas), para resaltarla donde aparezca. */
val LocalOpenCard = compositionLocalOf<String?> { null }

/** Si lo que llega arrastrado desde otra aplicación es texto (lo único que se acepta). */
fun DragAndDropEvent.hasText(): Boolean = mimeTypes().any { it == ClipDescription.MIMETYPE_TEXT_PLAIN || it.startsWith("text/") }

/** Punto de la ventana donde está el arrastre de otra aplicación (coordenadas de la raíz). */
fun DragAndDropEvent.rootPosition(): Offset = toAndroidDragEvent().let { Offset(it.x, it.y) }

/**
 * Texto soltado desde otra aplicación. Solo se lee el texto que trae el propio arrastre (o un
 * enlace web): nunca se abre un `content://` ajeno, que exigiría permisos y leería ficheros de
 * otra aplicación. Se recorta como el texto compartido (MainActivity).
 */
fun DragAndDropEvent.droppedText(): String? {
    val clip = toAndroidDragEvent().clipData ?: return null
    val parts = (0 until clip.itemCount).mapNotNull { index ->
        val item = clip.getItemAt(index)
        item.text?.toString()?.takeIf { it.isNotBlank() }
            ?: item.uri?.takeIf { it.scheme == "https" || it.scheme == "http" }?.toString()
    }
    return parts.joinToString("\n").trim().take(MAX_DROPPED_TEXT).takeIf { it.isNotEmpty() }
}

private const val MAX_DROPPED_TEXT = 2000

/**
 * Tarjeta a partir de un texto que llega de fuera (compartido o soltado): la primera línea es el
 * título y el resto, la descripción.
 */
fun Session.createCardFromText(place: Replica.Place, text: String, position: String? = null, title: String? = null): String? {
    val heading = (title ?: text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()).trim().take(255)
    if (heading.isEmpty()) return null
    val rest = text.trim().removePrefix(heading).trim()
    val id = apply { createCard(place, heading, position) }
    if (rest.isNotEmpty()) apply { updateCard(id, mapOf("description" to JsonPrimitive(rest))) }
    return id
}
