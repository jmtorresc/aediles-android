package com.jamonete.aediles.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.data.CoverImages
import java.io.File

/** Portadas de imagen de la sesión abierta (las pone la pantalla principal). */
val LocalCoverImages = staticCompositionLocalOf<CoverImages?> { null }

/** Alto máximo de la portada `normal` en la tarjeta del tablero. */
val COVER_MAX_HEIGHT: Dp = 160.dp

/** Alto mientras se descarga (o si no se puede): un hueco del tono de la superficie. */
private val COVER_PLACEHOLDER_HEIGHT: Dp = 96.dp

/** Fichero de la portada de imagen de [card] (null mientras se descarga o si no tiene). */
@Composable
fun rememberCoverFile(card: Card): File? {
    val attachmentId = card.coverAttachmentId
    val covers = LocalCoverImages.current
    val file by produceState<File?>(null, card.id, attachmentId) {
        value = if (attachmentId != null && covers != null) covers.file(card.id, attachmentId) else null
    }
    return file
}

/**
 * Portada de imagen encima del título (`size: normal`): a lo ancho de la tarjeta y con la
 * proporción de la imagen, recortada a [maxHeight] como mucho. Mientras se descarga, un hueco.
 */
@Composable
fun CoverImageBand(card: Card, maxHeight: Dp = COVER_MAX_HEIGHT) {
    val file = rememberCoverFile(card)
    if (file == null) {
        Box(Modifier.fillMaxWidth().height(COVER_PLACEHOLDER_HEIGHT).background(MaterialTheme.colorScheme.surfaceVariant))
    } else {
        AsyncImage(
            model = file,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight),
        )
    }
}

/** Portada de imagen de fondo de toda la caja (`size: full`), recortada para llenarla. */
@Composable
fun BoxScope.CoverImageFill(card: Card) {
    val file = rememberCoverFile(card)
    Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant))
    file?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
}
