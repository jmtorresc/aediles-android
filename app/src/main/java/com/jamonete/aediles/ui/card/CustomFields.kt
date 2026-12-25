package com.jamonete.aediles.ui.card

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.CustomField
import com.jamonete.aediles.core.FieldOption
import com.jamonete.aediles.core.Fields
import com.jamonete.aediles.core.FractionalIndex
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.rememberRevision
import com.jamonete.aediles.ui.common.ConfirmDialog
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.colorName
import com.jamonete.aediles.ui.common.shortDate
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/*
 * Campos personalizados (docs/personalizacion.md): sus valores en la hoja de la tarjeta y la
 * gestión de los campos del tablero, en un diálogo a pantalla completa (Material 3).
 */

/** Separador decimal del idioma de la interfaz. */
@Composable
fun decimalSeparator(): Char = DecimalFormatSymbols.getInstance(LocalConfiguration.current.locales[0]).decimalSeparator

fun fieldTypeName(resources: android.content.res.Resources, type: String): String = resources.getString(
    when (type) {
        "number" -> R.string.field_type_number
        "date" -> R.string.field_type_date
        "checkbox" -> R.string.field_type_checkbox
        "list" -> R.string.field_type_list
        else -> R.string.field_type_text
    },
)

fun fieldTypeIcon(type: String): ImageVector = when (type) {
    "number" -> Icons.Outlined.Numbers
    "date" -> Icons.Outlined.CalendarMonth
    "checkbox" -> Icons.Outlined.CheckBox
    "list" -> Icons.AutoMirrored.Filled.List
    else -> Icons.Outlined.TextFields
}

/** Texto de un valor (frontal de la tarjeta y lectores de pantalla). */
fun fieldValueText(field: CustomField, value: JsonElement, decimal: Char, locale: Locale): String =
    Fields.formatValue(field, value, decimal) { iso -> runCatching { shortDate(Instant.parse(iso), locale) }.getOrDefault("") }

// ---- Valores en la hoja de la tarjeta ------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardFieldsBlock(session: Session, card: Card, fields: List<CustomField>, editable: Boolean) {
    if (fields.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.custom_fields), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fields.forEach { field ->
                Box(Modifier.fillMaxWidth()) { FieldEditor(session, card, field, editable) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldEditor(session: Session, card: Card, field: CustomField, editable: Boolean) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    val decimal = decimalSeparator()
    val locale = LocalConfiguration.current.locales[0]
    val value = card.fieldValue(field.id)
    fun set(newValue: JsonElement?) = session.apply { setFieldValue(card.id, field.id, newValue) }

    when (field.type) {
        "checkbox" -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(
                checked = Fields.isChecked(value),
                onCheckedChange = { set(if (it) JsonPrimitive(true) else null) },
                enabled = editable,
            )
            Text(field.name, style = MaterialTheme.typography.bodyLarge)
        }
        "list" -> {
            var expanded by remember { mutableStateOf(false) }
            val selected = field.options.firstOrNull { it.id == (value as? JsonPrimitive)?.contentOrNull }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (editable) expanded = it }) {
                OutlinedTextField(
                    value = selected?.name ?: stringResource(R.string.field_none),
                    onValueChange = {},
                    readOnly = true,
                    enabled = editable,
                    label = { Text(field.name) },
                    leadingIcon = selected?.color?.let { color -> { ColorDot(color) } },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.field_none)) }, onClick = { expanded = false; set(null) })
                    field.options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.name) },
                            leadingIcon = option.color?.let { color -> { ColorDot(color) } },
                            onClick = { expanded = false; set(JsonPrimitive(option.id)) },
                        )
                    }
                }
            }
        }
        "date" -> {
            var picking by remember { mutableStateOf(false) }
            val instant = (value as? JsonPrimitive)?.contentOrNull?.let { runCatching { Instant.parse(it) }.getOrNull() }
            OutlinedButton(onClick = { picking = true }, enabled = editable, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp))
                Text(
                    "${field.name}: " + (instant?.let { shortDate(it, locale) } ?: stringResource(R.string.field_no_date)),
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
            }
            if (picking) {
                // La fecha se elige en UTC (como hace el selector) y se guarda a las 9:00 locales salvo que ya tuviera hora
                val zone = ZoneId.systemDefault()
                val local = instant?.atZone(zone)
                val state = rememberDatePickerState(
                    initialSelectedDateMillis = (local?.toLocalDate() ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                )
                DatePickerDialog(
                    onDismissRequest = { picking = false },
                    confirmButton = {
                        TextButton(onClick = {
                            state.selectedDateMillis?.let { millis ->
                                val day = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                                val time = local?.toLocalTime() ?: LocalTime.of(9, 0)
                                set(JsonPrimitive(day.atTime(time).atZone(zone).toInstant().toString()))
                            }
                            picking = false
                        }) { Text(stringResource(R.string.save)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { set(null); picking = false }) { Text(stringResource(R.string.remove)) }
                    },
                ) { DatePicker(state) }
            }
        }
        else -> {
            val number = field.type == "number"
            val shown = when {
                value == null -> ""
                number -> Fields.asNumber(value)?.let { Fields.formatNumber(it, decimal) }.orEmpty()
                else -> (value as? JsonPrimitive)?.contentOrNull.orEmpty()
            }
            var text by remember(card.id, field.id, shown) { mutableStateOf(shown) }
            var error by remember { mutableStateOf(false) }
            fun save() {
                if (text.trim() == shown) return
                val input = text.trim()
                val newValue = when {
                    input.isEmpty() -> null
                    number -> Fields.parseNumber(input, decimal)?.let(Fields::numberValue) ?: run {
                        error = true
                        actions.showMessage(resources.getString(R.string.field_enter_number), null)
                        return
                    }
                    else -> JsonPrimitive(input.take(Fields.MAX_TEXT))
                }
                error = false
                set(newValue)
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(field.name) },
                enabled = editable,
                singleLine = true,
                isError = error,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) save() },
            )
        }
    }
}

@Composable
private fun ColorDot(color: String?, modifier: Modifier = Modifier) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        modifier
            .size(14.dp)
            .clip(CircleShape)
            .then(if (color != null) Modifier.background(Palette.label(color)) else Modifier.border(1.dp, outline, CircleShape)),
    )
}

// ---- Gestión de los campos del tablero ---------------------------------------------------------

/** Diálogo a pantalla completa con los campos del tablero y la edición de cada uno. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomFieldsDialog(session: Session, boardId: String, editable: Boolean, onDismiss: () -> Unit) {
    val revision = session.rememberRevision()
    val resources = LocalResources.current
    val fields = remember(revision) { session.replica.fieldsOf(boardId) }
    /** null: la lista; "": un campo nuevo; si no, el id del campo que se edita. */
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val current = editing
        if (current != null) {
            FieldEditorPage(session, boardId, session.replica.customFields[current]) { editing = null }
            return@Dialog
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.custom_fields)) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.close)) } },
                    actions = {
                        if (editable && fields.size < 50) {
                            IconButton(onClick = { editing = "" }) { Icon(Icons.Filled.Add, stringResource(R.string.add_field)) }
                        }
                    },
                )
            },
        ) { padding ->
            if (fields.isEmpty()) {
                Box(Modifier.padding(padding).fillMaxSize()) {
                    com.jamonete.aediles.ui.common.EmptyState(
                        Icons.AutoMirrored.Filled.List,
                        stringResource(R.string.no_custom_fields),
                        stringResource(R.string.no_custom_fields_description),
                    ) {
                        if (editable) Button(onClick = { editing = "" }) { Text(stringResource(R.string.add_field)) }
                    }
                }
                return@Scaffold
            }
            LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                item {
                    Text(
                        stringResource(R.string.custom_fields_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                itemsIndexed(fields, key = { _, f -> f.id }) { index, field ->
                    ListItem(
                        headlineContent = { Text(field.name) },
                        supportingContent = { Text(fieldTypeName(resources, field.type)) },
                        leadingContent = { Icon(fieldTypeIcon(field.type), null) },
                        trailingContent = if (editable) {
                            {
                                Row {
                                    IconButton(onClick = { moveField(session, fields, index, -1) }, enabled = index > 0) {
                                        Icon(Icons.Outlined.ArrowUpward, resources.getString(R.string.move_field_up, field.name))
                                    }
                                    IconButton(onClick = { moveField(session, fields, index, 1) }, enabled = index < fields.lastIndex) {
                                        Icon(Icons.Outlined.ArrowDownward, resources.getString(R.string.move_field_down, field.name))
                                    }
                                }
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.clickable(enabled = editable) { editing = field.id },
                    )
                }
            }
        }
    }
}

private fun moveField(session: Session, fields: List<CustomField>, index: Int, delta: Int) {
    val field = fields[index]
    val rest = fields.filter { it.id != field.id }
    val target = index + delta
    val position = FractionalIndex.positionBetween(rest.getOrNull(target - 1)?.position, rest.getOrNull(target)?.position)
    session.apply { updateField(field.id, position = position) }
}

/** Crear (`field == null`) o editar un campo: nombre, tipo, opciones y si se ve en el frontal. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldEditorPage(session: Session, boardId: String, field: CustomField?, onBack: () -> Unit) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    var name by rememberSaveable { mutableStateOf(field?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(field?.type ?: "text") }
    var showOnFront by rememberSaveable { mutableStateOf(field?.showOnFront ?: false) }
    // Solo en los de número: sumar en las listas, con su unidad
    var sumInLists by rememberSaveable { mutableStateOf(field?.sumInLists ?: false) }
    var unit by rememberSaveable { mutableStateOf(field?.unit.orEmpty()) }
    val options = remember { mutableStateListOf<FieldOption>().apply { addAll(field?.options ?: listOf(FieldOption(Replica.newId(), ""))) } }
    var typeMenu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val valid = name.isNotBlank() && (type != "list" || (options.isNotEmpty() && options.all { it.name.isNotBlank() }))

    fun save() {
        if (!valid) {
            actions.showMessage(resources.getString(if (name.isBlank()) R.string.field_name_required else R.string.field_options_required), null)
            return
        }
        val cleaned = options.map { it.copy(name = it.name.trim()) }
        val sum = Replica.FieldSum(sumInLists, unit.trim().ifEmpty { null }).takeIf { type == "number" }
        if (field == null) {
            session.apply { createField(boardId, name.trim(), type, cleaned, showOnFront, sum) }
        } else {
            // La suma solo se manda si ha cambiado
            val changedSum = sum?.takeIf { it.enabled != field.sumInLists || it.unit != field.unit }
            session.apply { updateField(field.id, name = name.trim(), options = cleaned.takeIf { type == "list" }, showOnFront = showOnFront, sum = changedSum) }
        }
        onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (field == null) R.string.new_field else R.string.edit_field)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = { TextButton(onClick = ::save) { Text(stringResource(if (field == null) R.string.create else R.string.save)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(120) },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                ExposedDropdownMenuBox(expanded = typeMenu, onExpandedChange = { if (field == null) typeMenu = it }) {
                    OutlinedTextField(
                        value = fieldTypeName(resources, type),
                        onValueChange = {},
                        readOnly = true,
                        enabled = field == null,
                        label = { Text(stringResource(R.string.field_type)) },
                        supportingText = field?.let { { Text(stringResource(R.string.field_type_fixed)) } },
                        leadingIcon = { Icon(fieldTypeIcon(type), null) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(typeMenu) },
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                        Fields.TYPES.forEach { t ->
                            DropdownMenuItem(
                                text = { Text(fieldTypeName(resources, t)) },
                                leadingIcon = { Icon(fieldTypeIcon(t), null) },
                                onClick = { type = t; typeMenu = false },
                            )
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(value = showOnFront, role = Role.Switch) { showOnFront = it }) {
                    Text(stringResource(R.string.show_on_card_front), modifier = Modifier.weight(1f))
                    Switch(checked = showOnFront, onCheckedChange = null)
                }
            }
            if (type == "number") {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(value = sumInLists, role = Role.Switch) { sumInLists = it }) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(stringResource(R.string.sum_in_lists))
                            Text(
                                stringResource(R.string.sum_in_lists_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = sumInLists, onCheckedChange = null)
                    }
                }
                if (sumInLists) {
                    item {
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it.replace("\n", "").take(16) },
                            label = { Text(stringResource(R.string.field_unit)) },
                            supportingText = { Text(stringResource(R.string.field_unit_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (type == "list") {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.field_options), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { if (options.size < 50) options += FieldOption(Replica.newId(), "") }) {
                            Icon(Icons.Filled.Add, stringResource(R.string.add_option))
                        }
                    }
                    if (field != null) {
                        Text(
                            stringResource(R.string.remove_option_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                itemsIndexed(options, key = { _, o -> o.id }) { index, option ->
                    OptionRow(
                        option,
                        canRemove = options.size > 1,
                        onChange = { options[index] = it },
                        onRemove = { options.removeAt(index) },
                    )
                }
            }
            if (field != null) {
                item {
                    Button(
                        onClick = { deleting = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.delete_field)) }
                }
            }
        }
    }
    if (deleting && field != null) {
        ConfirmDialog(
            title = stringResource(R.string.delete_field_question),
            text = stringResource(R.string.delete_field_description, field.name),
            confirm = stringResource(R.string.delete),
            onConfirm = { session.apply { deleteField(field.id) }; onBack() },
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun OptionRow(option: FieldOption, canRemove: Boolean, onChange: (FieldOption) -> Unit, onRemove: () -> Unit) {
    val resources = LocalResources.current
    var colors by remember { mutableStateOf(false) }
    val colorLabel = option.color?.let { colorName(resources, it) } ?: stringResource(R.string.no_color)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            IconButton(
                onClick = { colors = true },
                modifier = Modifier.semantics { contentDescription = resources.getString(R.string.option_color, colorLabel) },
            ) { ColorDot(option.color, Modifier.size(24.dp)) }
            androidx.compose.material3.DropdownMenu(expanded = colors, onDismissRequest = { colors = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.no_color)) },
                    leadingIcon = { ColorDot(null) },
                    onClick = { colors = false; onChange(option.copy(color = null)) },
                )
                Palette.labelColors.forEach { color ->
                    DropdownMenuItem(
                        text = { Text(colorName(resources, color)) },
                        leadingIcon = { ColorDot(color) },
                        onClick = { colors = false; onChange(option.copy(color = color)) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = option.name,
            onValueChange = { onChange(option.copy(name = it.take(120))) },
            label = { Text(stringResource(R.string.field_option)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRemove, enabled = canRemove) { Icon(Icons.Outlined.Delete, stringResource(R.string.remove_option)) }
    }
}

/** Fondo redondeado para las píldoras de campo en el frontal. */
val FieldChipShape = RoundedCornerShape(6.dp)
