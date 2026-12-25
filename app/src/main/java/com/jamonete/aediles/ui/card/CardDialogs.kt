package com.jamonete.aediles.ui.card

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.ChecklistItem
import com.jamonete.aediles.core.FractionalIndex
import com.jamonete.aediles.core.Label
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.common.LabelChip
import com.jamonete.aediles.ui.common.Markdown
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.common.colorName
import com.jamonete.aediles.ui.common.labelName
import com.jamonete.aediles.ui.common.parseInstant
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonObject
import com.jamonete.aediles.core.Attachment
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip

/** Etiquetas del tablero con su casilla; editor para crear o cambiar una. */
@Composable
fun LabelsDialog(session: Session, card: Card, onDismiss: () -> Unit) {
    val boardId = card.boardId ?: return onDismiss()
    var version by remember { mutableIntStateOf(0) }
    val labels = remember(version) { session.replica.labelsOf(boardId) }
    val attached = remember(version) { session.replica.cards[card.id]?.labelIds.orEmpty().toSet() }
    var editing by remember { mutableStateOf<Label?>(null) }
    var creating by remember { mutableStateOf(false) }
    if (editing != null || creating) {
        LabelEditor(
            label = editing,
            onSave = { name, color ->
                val label = editing
                if (label != null) {
                    session.apply { updateLabel(label.id, name, color) }
                } else {
                    val id = session.apply { createLabel(boardId, color, name) }
                    session.apply { toggleLabel(card.id, id, true) }
                }
                editing = null; creating = false; version++
            },
            onDelete = editing?.let { label -> { session.apply { deleteLabel(label.id) }; editing = null; version++ } },
            onDismiss = { editing = null; creating = false },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.labels)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(labels, key = { it.id }) { label ->
                    val name = labelName(label)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        val checked = label.id in attached
                        Checkbox(checked = checked, onCheckedChange = {
                            session.apply { toggleLabel(card.id, label.id, it) }
                            version++
                        }, modifier = Modifier.semantics { contentDescription = name })
                        LabelChip(label, showName = true, modifier = Modifier.weight(1f))
                        IconButton(onClick = { editing = label }) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit_label)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
        dismissButton = { TextButton(onClick = { creating = true }) { Text(stringResource(R.string.create_label)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelEditor(label: Label?, onSave: (String?, String) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    var name by rememberSaveable { mutableStateOf(label?.name.orEmpty()) }
    var color by rememberSaveable { mutableStateOf(label?.color ?: "green") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (label == null) R.string.new_label else R.string.edit_label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.name_optional)) }, singleLine = true)
                ColorSwatches(selected = color) { color = it }
                Text(colorName(resources, color), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim().ifEmpty { null }, color) }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorSwatches(selected: String?, onSelect: (String) -> Unit) {
    val resources = LocalResources.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Palette.labelColors.forEach { color ->
            val isSelected = color == selected
            Box(
                Modifier
                    .size(44.dp, 32.dp)
                    .background(Palette.label(color), RoundedCornerShape(8.dp))
                    .then(if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
                    .clickable(role = Role.RadioButton) { onSelect(color) }
                    .semantics { contentDescription = colorName(resources, color); this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) { if (isSelected) Icon(Icons.Filled.Check, null, tint = Palette.onLabel) }
        }
    }
}

/** Minutos de antelación del recordatorio. */
private val REMINDERS = listOf<Long?>(null, 0, 5, 15, 60, 1440, 2880)

@Composable
private fun reminderText(minutes: Long?): String = stringResource(
    when (minutes) {
        null -> R.string.no_reminder
        0L -> R.string.reminder_at_time
        5L -> R.string.reminder_5_minutes
        15L -> R.string.reminder_15_minutes
        60L -> R.string.reminder_1_hour
        1440L -> R.string.reminder_1_day
        else -> R.string.reminder_2_days
    },
)

/** Fecha de vencimiento (día y hora) y recordatorio, con los selectores de Material 3. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatesDialog(session: Session, card: Card, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val current = parseInstant(card.dueAt)?.atZone(zone)
    var step by rememberSaveable { mutableStateOf("date") }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = (current?.toLocalDate() ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    val timeState = rememberTimePickerState(initialHour = current?.hour ?: 12, initialMinute = current?.minute ?: 0)
    var reminder by rememberSaveable { mutableStateOf(card.dueReminderMinutes) }
    var reminderMenu by remember { mutableStateOf(false) }

    fun save() {
        val day = dateState.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: return
        val due = day.atTime(LocalTime.of(timeState.hour, timeState.minute)).atZone(zone).toInstant()
        session.apply {
            updateCard(
                card.id,
                mapOf(
                    "due_at" to JsonPrimitive(due.toString()),
                    "due_reminder_minutes" to (reminder?.let(::JsonPrimitive) ?: JsonNull),
                ),
            )
        }
        onDismiss()
    }

    when (step) {
        "date" -> DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(onClick = { step = "time" }, enabled = dateState.selectedDateMillis != null) { Text(stringResource(R.string.next)) } },
            dismissButton = {
                Row {
                    if (card.dueAt != null) {
                        TextButton(onClick = {
                            session.apply { updateCard(card.id, mapOf("due_at" to JsonNull, "due_reminder_minutes" to JsonNull)) }
                            onDismiss()
                        }) { Text(stringResource(R.string.remove)) }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                }
            },
        ) { DatePicker(state = dateState) }
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.due_time)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TimePicker(state = timeState)
                    ExposedDropdownMenuBox(expanded = reminderMenu, onExpandedChange = { reminderMenu = it }) {
                        OutlinedTextField(
                            value = reminderText(reminder),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.reminder)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(reminderMenu) },
                            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = reminderMenu, onDismissRequest = { reminderMenu = false }) {
                            REMINDERS.forEach { minutes ->
                                DropdownMenuItem(text = { Text(reminderText(minutes)) }, onClick = { reminder = minutes; reminderMenu = false })
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = ::save) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { step = "date" }) { Text(stringResource(R.string.back)) } },
        )
    }
}

@Composable
fun MembersPicker(session: Session, card: Card, onDismiss: () -> Unit) {
    val boardId = card.boardId ?: return onDismiss()
    val members = remember { session.replica.membersOf(boardId) }
    var version by remember { mutableIntStateOf(0) }
    val assigned = remember(version) { session.replica.cards[card.id]?.memberIds.orEmpty().toSet() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.members)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(members, key = { it.user.id }) { member ->
                    val checked = member.user.id in assigned
                    ListItem(
                        headlineContent = { Text(member.user.name) },
                        leadingContent = { UserAvatar(member.user, size = 36.dp, decorative = true) },
                        trailingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                        modifier = Modifier.toggleable(value = checked, role = Role.Checkbox) {
                            session.apply { toggleMember(card.id, member.user.id, !checked) }
                            version++
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}

/**
 * Portada de la tarjeta (docs/personalizacion.md#portadas-con-imagen): un color, o una de sus
 * imágenes adjuntas ([images], null si no se han podido cargar), y su tamaño. Todo por la cola
 * (`card.update`), también sin conexión.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoverDialog(session: Session, card: Card, images: List<Attachment>?, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val imageId = card.coverAttachmentId
    fun setCover(cover: JsonObject?) = session.apply { updateCard(card.id, mapOf("cover" to (cover ?: JsonNull))) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cover)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.cover_colors), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                ColorSwatches(selected = card.coverColor) { color ->
                    setCover(buildJsonObject { put("color", color) })
                    onDismiss()
                }
                Text(stringResource(R.string.cover_images), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                when {
                    images == null -> Text(stringResource(R.string.cover_images_need_connection), style = MaterialTheme.typography.bodyMedium)
                    images.isEmpty() -> Text(stringResource(R.string.no_attachments), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        images.forEach { image ->
                            val isSelected = image.id == imageId
                            Box(
                                Modifier
                                    .size(96.dp, 64.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .then(if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
                                    .clickable(role = Role.RadioButton) {
                                        setCover(buildJsonObject { put("attachment_id", image.id); put("size", card.coverSize) })
                                    }
                                    .semantics { contentDescription = resources.getString(R.string.cover_image_named, image.name); this.selected = isSelected },
                                contentAlignment = Alignment.Center,
                            ) {
                                AsyncImage(model = image.thumbnailUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                                if (isSelected) {
                                    Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (imageId != null) {
                    Text(stringResource(R.string.cover_size), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("normal" to R.string.cover_size_normal, "full" to R.string.cover_size_full).forEachIndexed { index, (size, label) ->
                            SegmentedButton(
                                selected = card.coverSize == size,
                                onClick = { setCover(buildJsonObject { put("attachment_id", imageId); put("size", size) }) },
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                            ) { Text(stringResource(label)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = {
            if (card.cover != null && card.cover !is JsonNull) {
                TextButton(onClick = { setCover(null); onDismiss() }) { Text(stringResource(R.string.remove_cover)) }
            }
        },
    )
}

/** Qué se hace con la tarjeta en el destino elegido (docs/personalizacion.md). */
enum class CardDestination { Move, Copy, Template, Mirror }

/**
 * Destino de una tarjeta: otra lista, otro tablero o la bandeja, en la posición elegida. Sirve
 * para mover, copiar, crear a partir de una plantilla y crear una espejo (que no va a la bandeja).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveCardDialog(session: Session, card: Card, mode: CardDestination = CardDestination.Move, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    val creates = mode != CardDestination.Move
    val copies = mode == CardDestination.Copy || mode == CardDestination.Template
    val boards = remember { session.replica.boards.values.filter { it.closedAt == null && it.canEdit }.sortedBy { it.name.lowercase() } }
    var boardId by rememberSaveable { mutableStateOf(card.boardId ?: boards.firstOrNull()?.id?.takeIf { mode == CardDestination.Mirror }) }
    val lists = remember(boardId) { boardId?.let { session.replica.listsOf(it) }.orEmpty() }
    var listId by rememberSaveable(boardId) { mutableStateOf(if (boardId == card.boardId) card.listId else lists.firstOrNull()?.id) }
    val siblings = remember(boardId, listId) {
        (if (boardId == null) session.replica.inboxCards() else listId?.let { session.replica.cardsOfList(it) }.orEmpty())
            .filter { creates || it.id != card.id }
    }
    var position by rememberSaveable(boardId, listId) {
        // Al mover se queda donde está; una copia va justo detrás de la original si comparten lista
        val here = siblings.indexOfFirst { it.id == card.id }
        mutableIntStateOf(
            when {
                creates && here >= 0 -> here + 1
                !creates && listId == card.listId && boardId == card.boardId ->
                    siblings.indexOfFirst { it.position >= card.position }.let { if (it < 0) siblings.size else it }
                else -> siblings.size
            },
        )
    }
    var title by rememberSaveable { mutableStateOf(if (mode == CardDestination.Copy) card.title else "") }
    var keep by remember { mutableStateOf(Replica.CopyKeep()) }
    var boardMenu by remember { mutableStateOf(false) }
    var listMenu by remember { mutableStateOf(false) }
    var positionMenu by remember { mutableStateOf(false) }
    val inbox = stringResource(R.string.inbox)
    val heading = stringResource(
        when (mode) {
            CardDestination.Move -> R.string.move_card
            CardDestination.Copy -> R.string.copy_card
            CardDestination.Template -> R.string.new_card_from_template
            CardDestination.Mirror -> R.string.mirror_card_title
        },
    )
    val ready = (boardId == null && mode != CardDestination.Mirror || listId != null) && (!copies || title.isNotBlank())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(heading) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (mode == CardDestination.Mirror) {
                    Text(stringResource(R.string.mirror_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (copies) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.replace("\n", "").take(512) },
                        label = { Text(stringResource(R.string.card_title)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Dropdown(stringResource(R.string.board), boards.firstOrNull { it.id == boardId }?.name ?: inbox, boardMenu, { boardMenu = it }) {
                    if (mode != CardDestination.Mirror) DropdownMenuItem(text = { Text(inbox) }, onClick = { boardId = null; boardMenu = false })
                    boards.forEach { DropdownMenuItem(text = { Text(it.name) }, onClick = { boardId = it.id; boardMenu = false }) }
                }
                if (boardId != null) {
                    Dropdown(stringResource(R.string.list), lists.firstOrNull { it.id == listId }?.name.orEmpty(), listMenu, { listMenu = it }) {
                        lists.forEach { DropdownMenuItem(text = { Text(it.name) }, onClick = { listId = it.id; listMenu = false }) }
                    }
                }
                Dropdown(stringResource(R.string.position), (position + 1).toString(), positionMenu, { positionMenu = it }) {
                    (0..siblings.size).forEach { index ->
                        DropdownMenuItem(text = { Text((index + 1).toString()) }, onClick = { position = index; positionMenu = false })
                    }
                }
                if (copies) {
                    Text(stringResource(R.string.keep), style = MaterialTheme.typography.titleSmall)
                    listOf(
                        R.string.checklists to keep.checklists,
                        R.string.labels to keep.labels,
                        R.string.members to keep.members,
                        R.string.custom_fields to keep.customFields,
                    ).forEachIndexed { index, (label, checked) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox) {
                                keep = when (index) {
                                    0 -> keep.copy(checklists = !checked)
                                    1 -> keep.copy(labels = !checked)
                                    2 -> keep.copy(members = !checked)
                                    else -> keep.copy(customFields = !checked)
                                }
                            },
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text(stringResource(label), modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    if (boardId != card.boardId) {
                        Text(stringResource(R.string.keep_other_board), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = {
                val key = FractionalIndex.positionBetween(siblings.getOrNull(position - 1)?.position, siblings.getOrNull(position)?.position)
                val place = listId?.takeIf { boardId != null }?.let { Replica.Place.InList(it) } ?: Replica.Place.Inbox
                when (mode) {
                    CardDestination.Move -> {
                        session.apply { moveCard(card.id, place, key) }
                        actions.showMessage(resources.getString(R.string.card_moved), null)
                    }
                    CardDestination.Mirror -> {
                        val list = (place as? Replica.Place.InList)?.listId ?: return@TextButton
                        session.apply { mirrorCard(card.id, list, key) }
                        actions.showMessage(resources.getString(R.string.mirror_created), null)
                    }
                    else -> {
                        session.apply { copyCard(card.id, place, title.trim(), keep, key) }
                        actions.showMessage(resources.getString(R.string.card_created), null)
                    }
                }
                onDismiss()
            }) { Text(stringResource(if (mode == CardDestination.Move) R.string.move else R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Convierte un elemento de checklist en una tarjeta (docs/personalizacion.md): se elige la lista,
 * por defecto la de la tarjeta de origen (y entonces queda justo detrás de ella). Funciona sin
 * conexión: la tarjeta aparece al momento y el cambio se envía con la cola.
 */
@Composable
fun ConvertItemDialog(session: Session, item: ChecklistItem, sourceCardId: String, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    val source = remember { session.replica.cards[sourceCardId] }
    val boards = remember { session.replica.boards.values.filter { it.closedAt == null && it.canEdit }.sortedBy { it.name.lowercase() } }
    var boardId by rememberSaveable { mutableStateOf(source?.boardId?.takeIf { id -> boards.any { it.id == id } } ?: boards.firstOrNull()?.id) }
    val lists = remember(boardId) { boardId?.let { session.replica.listsOf(it) }.orEmpty() }
    var listId by rememberSaveable(boardId) {
        mutableStateOf(source?.listId?.takeIf { id -> lists.any { it.id == id } } ?: lists.firstOrNull()?.id)
    }
    var boardMenu by remember { mutableStateOf(false) }
    var listMenu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.convert_to_card_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.convert_to_card_description, item.text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (boards.isEmpty()) {
                    Text(stringResource(R.string.no_editable_boards), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Dropdown(stringResource(R.string.board), boards.firstOrNull { it.id == boardId }?.name.orEmpty(), boardMenu, { boardMenu = it }) {
                        boards.forEach { DropdownMenuItem(text = { Text(it.name) }, onClick = { boardId = it.id; boardMenu = false }) }
                    }
                    Dropdown(stringResource(R.string.list), lists.firstOrNull { it.id == listId }?.name.orEmpty(), listMenu, { listMenu = it }) {
                        lists.forEach { DropdownMenuItem(text = { Text(it.name) }, onClick = { listId = it.id; listMenu = false }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = listId != null, onClick = {
                val list = listId ?: return@TextButton
                session.apply { convertItem(item.id, list) }
                actions.showMessage(resources.getString(R.string.converted_to_card, lists.firstOrNull { it.id == list }?.name.orEmpty()), null)
                onDismiss()
            }) { Text(stringResource(R.string.convert)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Dropdown(label: String, value: String, expanded: Boolean, onExpanded: (Boolean) -> Unit, items: @Composable () -> Unit) {
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpanded) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpanded(false) }) { items() }
    }
}

@Composable
fun LinkDialog(onDismiss: () -> Unit, onAttach: (String, String) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    val valid = Markdown.safeLink(url)?.startsWith("http") == true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.attach_link)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.address)) },
                    singleLine = true,
                    isError = url.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.name_optional)) }, singleLine = true)
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onAttach(name.trim(), url.trim()); onDismiss() }) { Text(stringResource(R.string.attach)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

