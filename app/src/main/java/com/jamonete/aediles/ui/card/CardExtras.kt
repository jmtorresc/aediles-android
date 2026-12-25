package com.jamonete.aediles.ui.card

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Attachment
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.DescriptionVersion
import com.jamonete.aediles.core.LineDiff
import com.jamonete.aediles.core.ReminderPresets
import com.jamonete.aediles.core.Snooze
import com.jamonete.aediles.core.TextImages
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.common.CardNumberLinks
import com.jamonete.aediles.ui.common.Markdown
import com.jamonete.aediles.ui.common.dueLabel
import com.jamonete.aediles.ui.common.parseInstant
import com.jamonete.aediles.ui.common.relativeTime
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Aviso dentro de la tarjeta con «Deshacer» (en el móvil la hoja tapa el aviso de la pantalla):
 * posponer el vencimiento o restaurar una versión de la descripción. Se va solo a los 6 s.
 */
data class CardNotice(val text: String, val id: Long = System.nanoTime(), val undo: (() -> Unit)? = null)

@Composable
fun CardNoticeBar(notice: CardNotice?, onDone: () -> Unit, modifier: Modifier = Modifier) {
    notice ?: return
    LaunchedEffect(notice.id) {
        delay(6_000)
        onDone()
    }
    Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = RoundedCornerShape(12.dp), shadowElevation = 3.dp, modifier = modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                notice.text,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
            )
            notice.undo?.let { undo ->
                TextButton(onClick = { undo(); onDone() }) { Text(stringResource(R.string.undo), color = MaterialTheme.colorScheme.inversePrimary) }
            }
        }
    }
}

// ---- Posponer el vencimiento ---------------------------------------------------------------------

/** «Posponer» junto al vencimiento: mañana, el lunes o una semana más, a la misma hora. */
@Composable
fun SnoozeButton(session: Session, card: Card, onNotice: (CardNotice) -> Unit) {
    val res = LocalResources.current
    var menu by remember { mutableStateOf(false) }
    fun snooze(option: Snooze.Option) {
        menu = false
        val previous = card.dueAt
        val next = Snooze.next(option, parseInstant(previous), Instant.now(), ZoneId.systemDefault()).toString()
        session.apply { updateCard(card.id, mapOf("due_at" to JsonPrimitive(next))) }
        onNotice(
            CardNotice(res.getString(R.string.due_snoozed, dueLabel(next))) {
                session.apply { updateCard(card.id, mapOf("due_at" to (previous?.let(::JsonPrimitive) ?: JsonNull))) }
            },
        )
    }
    Box {
        TextButton(onClick = { menu = true }) { Text(stringResource(R.string.snooze)) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.snooze_tomorrow)) }, onClick = { snooze(Snooze.Option.Tomorrow) })
            DropdownMenuItem(text = { Text(stringResource(R.string.snooze_monday)) }, onClick = { snooze(Snooze.Option.Monday) })
            DropdownMenuItem(text = { Text(stringResource(R.string.snooze_week)) }, onClick = { snooze(Snooze.Option.Week) })
        }
    }
}

// ---- Recordatorio personal -------------------------------------------------------------------------

/** El recordatorio personal puesto: la fecha y «Quitar». */
@Composable
fun ReminderChip(session: Session, cardId: String, remindAt: String, onEdit: () -> Unit) {
    val res = LocalResources.current
    InputChip(
        selected = true,
        onClick = onEdit,
        label = { Text(dueLabel(remindAt)) },
        leadingIcon = { Icon(Icons.Outlined.Alarm, null, Modifier.size(18.dp)) },
        trailingIcon = {
            // Botón propio con nombre y una zona táctil de todo el alto del chip (el icono es pequeño)
            val remove = stringResource(R.string.reminder_remove)
            Box(
                Modifier.size(32.dp).clip(CircleShape)
                    .clickable(role = Role.Button) { session.apply { setReminder(cardId, null) } }
                    .semantics { contentDescription = remove },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)) }
        },
        modifier = Modifier.semantics { contentDescription = res.getString(R.string.reminder_set_for, dueLabel(remindAt)) },
    )
}

/** «Recordármelo»: opciones rápidas o una fecha y hora elegidas (solo para quien lo pone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderDialog(session: Session, card: Card, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val now = remember { Instant.now() }
    var step by rememberSaveable { mutableStateOf("options") }
    val current = parseInstant(session.replica.reminderOf(card.id))?.atZone(zone)
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = (current?.toLocalDate() ?: LocalDate.now().plusDays(1)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    val timeState = rememberTimePickerState(initialHour = current?.hour ?: 9, initialMinute = current?.minute ?: 0)
    fun set(at: Instant) {
        session.apply { setReminder(card.id, at.toString()) }
        onDismiss()
    }
    when (step) {
        "options" -> AlertDialog(
            onDismissRequest = onDismiss,
            icon = { Icon(Icons.Outlined.Alarm, null) },
            title = { Text(stringResource(R.string.remind_me)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.remind_me_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    ReminderPresets.available(now, zone).forEach { option ->
                        val at = ReminderPresets.at(option, now, zone)
                        ListItem(
                            headlineContent = { Text(stringResource(presetName(option))) },
                            supportingContent = { Text(dueLabel(at.toString())) },
                            colors = DialogRow,
                            modifier = Modifier.clickable { set(at) },
                        )
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.remind_pick)) },
                        colors = DialogRow,
                        modifier = Modifier.clickable { step = "date" },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                Row {
                    if (current != null) {
                        TextButton(onClick = { session.apply { setReminder(card.id, null) }; onDismiss() }) { Text(stringResource(R.string.reminder_remove)) }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
        "date" -> DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(onClick = { step = "time" }, enabled = dateState.selectedDateMillis != null) { Text(stringResource(R.string.next)) } },
            dismissButton = { TextButton(onClick = { step = "options" }) { Text(stringResource(R.string.back)) } },
        ) { DatePicker(state = dateState) }
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.remind_time)) },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val day = dateState.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: return@TextButton
                    set(day.atTime(LocalTime.of(timeState.hour, timeState.minute)).atZone(zone).toInstant())
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { step = "date" }) { Text(stringResource(R.string.back)) } },
        )
    }
}

/** Filas de lista dentro de un diálogo: sin fondo propio, con el del diálogo. */
private val DialogRow: ListItemColors
    @Composable get() = ListItemDefaults.colors(containerColor = Color.Transparent)

private fun presetName(option: ReminderPresets.Option): Int = when (option) {
    ReminderPresets.Option.InOneHour -> R.string.remind_in_one_hour
    ReminderPresets.Option.ThisEvening -> R.string.remind_this_evening
    ReminderPresets.Option.TomorrowMorning -> R.string.remind_tomorrow_morning
    ReminderPresets.Option.NextMonday -> R.string.remind_next_monday
}

// ---- Historial de la descripción -------------------------------------------------------------------

/**
 * Versiones anteriores de la descripción (docs/personalizacion.md#historial-de-la-descripción):
 * quién y cuándo, la diferencia de cada una con la actual y «Restaurar» (con «Deshacer»).
 */
@Composable
fun DescriptionHistoryDialog(session: Session, card: Card, editable: Boolean, onNotice: (CardNotice) -> Unit, onDismiss: () -> Unit) {
    val res = LocalResources.current
    var versions by remember { mutableStateOf<List<DescriptionVersion>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(card.id) {
        try {
            versions = session.api.descriptionVersions(card.id)
        } catch (_: ApiException) {
            failed = true
        }
    }
    val version = versions?.firstOrNull { it.id == selected }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (version == null) R.string.description_history else R.string.description_version)) },
        text = {
            when {
                failed -> Text(stringResource(R.string.history_needs_connection))
                versions == null -> Text(stringResource(R.string.loading))
                versions!!.isEmpty() -> Text(stringResource(R.string.history_empty))
                version != null -> VersionDiff(version, card.description.orEmpty())
                else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(versions!!, key = { it.id }) { v ->
                        val current = v.description.orEmpty().trim() == card.description.orEmpty().trim()
                        ListItem(
                            headlineContent = { Text(v.user?.name ?: stringResource(R.string.history_original)) },
                            supportingContent = {
                                Text(listOfNotNull(relativeTime(v.createdAt), stringResource(R.string.history_current).takeIf { current }).joinToString(" · "))
                            },
                            colors = DialogRow,
                            modifier = Modifier.clickable { selected = v.id },
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (version != null && editable && version.description.orEmpty().trim() != card.description.orEmpty().trim()) {
                TextButton(onClick = {
                    val previous = card.description
                    val restored = version.description?.takeIf { it.isNotBlank() }
                    session.apply { updateCard(card.id, mapOf("description" to (restored?.let(::JsonPrimitive) ?: JsonNull))) }
                    onNotice(CardNotice(res.getString(R.string.history_restored)) {
                        session.apply { updateCard(card.id, mapOf("description" to (previous?.let(::JsonPrimitive) ?: JsonNull))) }
                    })
                    onDismiss()
                }) { Text(stringResource(R.string.history_restore)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            }
        },
        dismissButton = {
            if (version != null) TextButton(onClick = { selected = null }) { Text(stringResource(R.string.back)) }
        },
    )
}

/** Lo que cambia de la versión a la actual, línea a línea: en rojo lo que se quitó, en verde lo añadido. */
@Composable
private fun VersionDiff(version: DescriptionVersion, current: String) {
    val lines = remember(version.id, current) { LineDiff.diff(version.description.orEmpty(), current) }
    val res = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            listOfNotNull(version.user?.name ?: res.getString(R.string.history_original), relativeTime(version.createdAt)).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(stringResource(R.string.history_diff_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.heightIn(max = 360.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            items(lines) { line ->
                val (bg, prefix, description) = when (line.kind) {
                    LineDiff.Kind.Removed -> Triple(Color(0x33D32F2F), "− ", R.string.history_line_removed)
                    LineDiff.Kind.Added -> Triple(Color(0x332E7D32), "+ ", R.string.history_line_added)
                    LineDiff.Kind.Same -> Triple(Color.Transparent, "  ", null)
                }
                Text(
                    prefix + line.text,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    textDecoration = if (line.kind == LineDiff.Kind.Removed) TextDecoration.LineThrough else null,
                    modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 8.dp, vertical = 3.dp)
                        .semantics {
                            // Una línea vacía también cuenta: se dice, en vez de leer solo «añadida:»
                            description?.let { contentDescription = res.getString(it, line.text.ifBlank { res.getString(R.string.history_blank_line) }) }
                        },
                )
            }
        }
    }
}

// ---- Imágenes dentro del texto ---------------------------------------------------------------------

/**
 * Markdown de una descripción o un comentario con sus imágenes adjuntas (docs/personalizacion.md#imágenes-en-el-texto):
 * una línea `![texto](attachment:<id>)` se ve como la imagen si es un adjunto de imagen de la
 * tarjeta; si no ([images] no la tiene, o no se puede descargar), como su texto. [images] null:
 * aún no se sabe qué adjuntos tiene (sin conexión), y se intenta con la caché.
 */
@Composable
fun MarkdownText(
    session: Session,
    cardId: String,
    source: String,
    images: Set<String>?,
    numberLinks: CardNumberLinks?,
    style: TextStyle,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val parts = remember(source) { TextImages.split(source) }
    if (parts.none { it is TextImages.Part.Image }) {
        Text(Markdown.render(source, linkColor, numberLinks), style = style)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        parts.forEach { part ->
            when (part) {
                is TextImages.Part.Markdown -> Text(Markdown.render(part.source, linkColor, numberLinks), style = style)
                is TextImages.Part.Image -> if (images == null || part.attachmentId in images) {
                    InlineImage(session, cardId, part.attachmentId, part.alt, style)
                } else {
                    Text(Markdown.render(part.source, linkColor, numberLinks), style = style)
                }
            }
        }
    }
}

@Composable
private fun InlineImage(session: Session, cardId: String, attachmentId: String, alt: String, style: TextStyle) {
    val file by produceState<File?>(null, cardId, attachmentId) { value = session.textImages.file(cardId, attachmentId) }
    var tried by remember(attachmentId) { mutableStateOf(false) }
    LaunchedEffect(file) { if (file == null) { delay(3_000); tried = true } }
    when {
        file != null -> AsyncImage(
            model = file,
            contentDescription = alt.ifBlank { stringResource(R.string.image) },
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(8.dp)),
        )
        // No se ha podido descargar: su texto, en cursiva
        tried -> Text(alt.ifBlank { stringResource(R.string.image) }, style = style.copy(fontStyle = FontStyle.Italic), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> Box(Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

/** De dónde sale la imagen que se inserta en el texto. */
enum class ImageSource { Gallery, Camera }

/**
 * «Insertar imagen» en un editor: una ya adjunta a la tarjeta (con su miniatura) o una nueva de
 * la galería o de la cámara, que se adjunta antes de insertar su referencia.
 */
@Composable
fun InsertImageButton(images: List<Attachment>?, onExisting: (Attachment) -> Unit, onNew: ((ImageSource) -> Unit)?) {
    var menu by remember { mutableStateOf(false) }
    // Sin poder adjuntar y sin imágenes en la tarjeta no hay nada que insertar
    if (onNew == null && images.isNullOrEmpty()) return
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.Image, stringResource(R.string.insert_image)) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            images.orEmpty().forEach { image ->
                DropdownMenuItem(
                    text = { Text(image.name, maxLines = 1) },
                    leadingIcon = {
                        AsyncImage(
                            model = image.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                    },
                    onClick = { menu = false; onExisting(image) },
                )
            }
            if (onNew != null) {
                if (!images.isNullOrEmpty()) HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.insert_image_gallery)) },
                    leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) },
                    onClick = { menu = false; onNew(ImageSource.Gallery) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.take_photo)) },
                    leadingIcon = { Icon(Icons.Outlined.CameraAlt, null) },
                    onClick = { menu = false; onNew(ImageSource.Camera) },
                )
            }
        }
    }
}
