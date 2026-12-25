package com.jamonete.aediles.ui.board

import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Board
import com.jamonete.aediles.core.BoardFilter
import com.jamonete.aediles.core.BoardList
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.CustomField
import com.jamonete.aediles.core.DeletedCard
import com.jamonete.aediles.core.Fields
import com.jamonete.aediles.core.FractionalIndex
import com.jamonete.aediles.core.Label
import com.jamonete.aediles.core.ListSort
import com.jamonete.aediles.core.ListTools
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.AppActions
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.colorName
import com.jamonete.aediles.ui.common.daysLeft
import com.jamonete.aediles.ui.common.parseInstant
import com.jamonete.aediles.ui.common.shortDate
import kotlinx.coroutines.launch

/*
 * Lo que se hace con una lista entera y con el tablero filtrado (docs/personalizacion.md):
 * ordenar, mover, archivar y copiar sus tarjetas con las operaciones de siempre (en lotes que
 * la cola trocea), su límite de tarjetas, la suma de los campos de número, el filtro del tablero
 * y la papelera de tarjetas.
 */

// ---- Cabecera de una lista ----

/** Lo que dice la cabecera de una lista: cuántas tiene (o se ven), su límite y sus sumas. */
data class ListHeaderInfo(
    /** «12», «3 de 12» con el filtro o «5 / 3» con límite. */
    val count: String,
    /** Tiene más tarjetas que su límite. */
    val over: Boolean,
    /** Para TalkBack: «12 tarjetas, límite 10, por encima del límite». */
    val description: String,
    /** «34 h · 1200 €», o null si el tablero no suma ningún campo. */
    val sums: String?,
)

/**
 * La cabecera de [list]: [shown] son las que se ven (con el filtro, las que coinciden) de
 * [total]. Las sumas son de las que se ven.
 */
fun listHeaderInfo(
    resources: Resources,
    list: BoardList,
    shown: List<Card>,
    total: Int,
    filtering: Boolean,
    sumFields: List<CustomField>,
    decimal: Char,
): ListHeaderInfo {
    val limit = list.cardLimit
    val over = limit != null && total > limit
    val count = when {
        filtering -> resources.getString(R.string.list_count_filtered, shown.size, total)
        limit != null -> resources.getString(R.string.list_count_limit, total, limit)
        else -> total.toString()
    }
    val description = buildList {
        add(resources.getQuantityString(R.plurals.list_card_count, total, total))
        if (filtering) add(resources.getString(R.string.list_shown_description, shown.size, total))
        if (limit != null) add(resources.getString(R.string.list_limit_description, limit))
        if (over) add(resources.getString(R.string.list_over_limit))
    }.joinToString(", ")
    val sums = sumFields.mapNotNull { field ->
        ListTools.sum(shown, field)?.let { total -> Fields.formatNumber(total, decimal) + (field.unit?.let { " $it" } ?: "") }
    }.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    return ListHeaderInfo(count, over, description, sums)
}

// ---- Acciones sobre todas las tarjetas de una lista ----

/** Ordena la lista moviendo solo las tarjetas que hace falta; «Deshacer» las devuelve. */
fun sortList(session: Session, list: BoardList, cards: List<Card>, by: ListSort, actions: AppActions, resources: Resources) {
    val moves = ListTools.reorder(ListTools.sorted(cards, by))
    if (moves.isEmpty()) {
        actions.showMessage(resources.getString(R.string.list_already_sorted), null)
        return
    }
    val before = cards.filter { it.id in moves }.associate { it.id to it.position }
    session.apply { moves.forEach { (id, position) -> moveCard(id, Replica.Place.InList(list.id), position) } }
    actions.showMessage(resources.getString(R.string.list_sorted)) {
        session.apply { before.forEach { (id, position) -> moveCard(id, Replica.Place.InList(list.id), position) } }
    }
}

/** Mueve todas las tarjetas al final de [target], en su orden; «Deshacer» las devuelve. */
fun moveAllCards(session: Session, from: BoardList, cards: List<Card>, target: BoardList, actions: AppActions, resources: Resources) {
    if (cards.isEmpty()) return
    val moving = cards.map { it.id }.toSet()
    var last = session.replica.cardsOfList(target.id).lastOrNull { it.id !in moving }?.position
    val before = cards.map { it.id to it.position }
    session.apply {
        cards.forEach { card ->
            val position = FractionalIndex.positionBetween(last, null)
            moveCard(card.id, Replica.Place.InList(target.id), position)
            last = position
        }
    }
    actions.showMessage(resources.getQuantityString(R.plurals.list_cards_moved, cards.size, cards.size)) {
        session.apply { before.forEach { (id, position) -> moveCard(id, Replica.Place.InList(from.id), position) } }
    }
}

fun archiveAllCards(session: Session, cards: List<Card>, actions: AppActions, resources: Resources) {
    if (cards.isEmpty()) return
    val ids = cards.map { it.id }
    session.apply { ids.forEach { archiveCard(it, true) } }
    actions.showMessage(resources.getQuantityString(R.plurals.list_cards_archived, ids.size, ids.size)) {
        session.apply { ids.forEach { archiveCard(it, false) } }
    }
}

/**
 * Copia la lista justo detrás de ella, con su límite y sus tarjetas en el mismo orden: las
 * normales con `card.copy` (checklists, etiquetas, miembros y campos) y las espejo como espejos
 * nuevos de la misma original (la API no copia espejos).
 */
fun copyList(session: Session, list: BoardList, cards: List<Card>, name: String, actions: AppActions, resources: Resources) {
    val lists = session.replica.listsOf(list.boardId)
    val next = lists.getOrNull(lists.indexOfFirst { it.id == list.id } + 1)
    session.apply {
        val copy = createList(list.boardId, name, FractionalIndex.positionBetween(list.position, next?.position), list.cardLimit)
        cards.forEach { card ->
            if (card.mirrorOfId != null) {
                mirrorCard(card.id, copy, card.position)
            } else {
                copyCard(card.id, Replica.Place.InList(copy), card.title, Replica.CopyKeep(), card.position)
            }
        }
    }
    actions.showMessage(resources.getString(R.string.list_copied), null)
}

// ---- Diálogos de la lista ----

@Composable
fun SortListDialog(list: BoardList, onSort: (ListSort) -> Unit, onDismiss: () -> Unit) {
    var choice by rememberSaveable { mutableStateOf(ListSort.Due) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sort_list_title, list.name)) },
        text = {
            Column(Modifier.selectableGroup()) {
                listOf(
                    Triple(ListSort.Due, R.string.sort_by_due, R.string.sort_by_due_description),
                    Triple(ListSort.Name, R.string.sort_by_name, R.string.sort_by_name_description),
                    Triple(ListSort.Created, R.string.sort_by_created, R.string.sort_by_created_description),
                ).forEach { (value, title, description) ->
                    ListItem(
                        headlineContent = { Text(stringResource(title)) },
                        supportingContent = { Text(stringResource(description)) },
                        leadingContent = { RadioButton(selected = choice == value, onClick = null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.selectable(selected = choice == value, role = Role.RadioButton) { choice = value },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSort(choice); onDismiss() }) { Text(stringResource(R.string.sort)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Destino de «Mover todas»: las listas de los tableros que se pueden editar (este primero), menos
 * la de origen. Las de otro tablero llevan su nombre.
 */
@Composable
fun MoveAllDialog(session: Session, from: BoardList, onPick: (BoardList) -> Unit, onDismiss: () -> Unit) {
    val replica = session.replica
    val targets = remember {
        replica.boards.values.filter { it.canEdit && it.closedAt == null }
            .sortedWith(compareBy<Board> { it.id != from.boardId }.thenBy { it.name.lowercase() })
            .flatMap { board -> replica.listsOf(board.id).filter { it.id != from.id }.map { board to it } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_all_cards_title, from.name)) },
        text = {
            if (targets.isEmpty()) {
                Text(stringResource(R.string.move_all_no_targets))
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(targets, key = { it.second.id }) { (board, list) ->
                        ListItem(
                            headlineContent = { Text(list.name) },
                            supportingContent = if (board.id != from.boardId) ({ Text(board.name) }) else null,
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable { onPick(list); onDismiss() },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Nombre de la copia de una lista (al principio, el mismo) y qué se copia con ella. */
@Composable
fun CopyListDialog(list: BoardList, onCopy: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(list.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.copy_list_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(120) },
                    label = { Text(stringResource(R.string.list_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.copy_list_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onCopy(name.trim()); onDismiss() }) { Text(stringResource(R.string.copy_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Límite de tarjetas de la lista (1–999), o quitarlo. */
@Composable
fun CardLimitDialog(list: BoardList, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(list.cardLimit?.toString().orEmpty()) }
    val value = text.trim().toIntOrNull()?.takeIf { it in 1..999 }
    val invalid = text.isNotBlank() && value == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.card_limit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.card_limit_hint), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = text,
                    onValueChange = { new -> text = new.filter(Char::isDigit).take(3) },
                    label = { Text(stringResource(R.string.card_limit_field)) },
                    singleLine = true,
                    isError = invalid,
                    supportingText = if (invalid) ({ Text(stringResource(R.string.card_limit_invalid)) }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = value != null && value != list.cardLimit, onClick = { onSave(value); onDismiss() }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (list.cardLimit != null) TextButton(onClick = { onSave(null); onDismiss() }) { Text(stringResource(R.string.remove_limit)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

// ---- Lista plegada (columnas) ----

/** El texto en vertical, de arriba abajo, ocupando lo que ocupa girado. */
private fun Modifier.vertical(): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(
            constraints.copy(minWidth = 0, maxWidth = constraints.maxHeight, minHeight = 0, maxHeight = constraints.maxWidth),
        )
        layout(placeable.height, placeable.width) {
            placeable.place(-(placeable.width - placeable.height) / 2, (placeable.width - placeable.height) / 2)
        }
    }
    .rotate(90f)

/**
 * Lista plegada en columnas: una franja estrecha con su cuenta y su nombre en vertical. Tocarla
 * la despliega; sigue recibiendo tarjetas al soltarlas encima y se puede arrastrar.
 */
@Composable
fun CollapsedList(list: BoardList, info: ListHeaderInfo, highlighted: Boolean, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.collapsed_list_description, list.name, info.description)
    val expand = stringResource(R.string.expand_list)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (highlighted) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .clickable(onClickLabel = expand, role = Role.Button, onClick = onExpand)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Column(Modifier.padding(vertical = 12.dp).heightIn(min = 160.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                info.count,
                style = MaterialTheme.typography.labelLarge,
                color = if (info.over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                list.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp).vertical(),
            )
        }
    }
}

// ---- Filtro del tablero ----

/**
 * Barra del filtro: el texto, con la sintaxis de la búsqueda, y atajos que ponen o quitan «Lo
 * mío», «Vencidas» y cada etiqueta del tablero.
 */
@Composable
fun BoardFilterBar(query: String, labels: List<Label>, onQuery: (String) -> Unit) {
    val resources = LocalResources.current
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.FilterList, null) },
            trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } }) else null,
            label = { Text(stringResource(R.string.table_filter)) },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = BoardFilter.hasMine(query),
                onClick = { onQuery(BoardFilter.toggleMine(query)) },
                label = { Text(stringResource(R.string.filter_mine)) },
                leadingIcon = { Icon(Icons.Outlined.Person, null, Modifier.size(18.dp)) },
            )
            FilterChip(
                selected = BoardFilter.hasOverdue(query),
                onClick = { onQuery(BoardFilter.toggleOverdue(query)) },
                label = { Text(stringResource(R.string.filter_overdue)) },
                leadingIcon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp)) },
            )
            labels.forEach { label ->
                val name = label.name?.takeIf { it.isNotBlank() } ?: colorName(resources, label.color)
                FilterChip(
                    selected = BoardFilter.hasLabel(query, label),
                    onClick = { onQuery(BoardFilter.toggleLabel(query, label)) },
                    label = { Text(name, maxLines = 1) },
                    leadingIcon = { ColorDot(Palette.label(label.color)) },
                )
            }
        }
    }
}

@Composable
private fun ColorDot(color: Color) {
    Surface(shape = CircleShape, color = color, modifier = Modifier.size(10.dp)) {}
}

// ---- Papelera de tarjetas ----

/**
 * Tarjetas borradas del tablero (docs/personalizacion.md#papelera-de-tarjetas), con conexión:
 * quién la borró y cuándo, a qué lista vuelve y, si se puede, «Restaurar». Lo que cuelga de la
 * tarjeta llega después por la sincronización.
 */
@Composable
fun DeletedCardsDialog(session: Session, boardId: String, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    var cards by remember { mutableStateOf<List<DeletedCard>?>(null) }
    var next by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf<String?>(null) }

    fun load(cursor: String?) {
        loading = true
        scope.launch {
            try {
                val page = session.api.deletedCards(boardId, cursor)
                cards = (if (cursor == null) emptyList() else cards.orEmpty()) + page.cards
                next = page.nextCursor
            } catch (_: ApiException) {
                if (cursor == null) failed = true else actions.showMessage(resources.getString(R.string.needs_connection), null)
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(boardId) { load(null) }

    fun restore(card: DeletedCard) {
        restoring = card.id
        scope.launch {
            try {
                val restored = session.api.restoreCard(card.id)
                session.apply { upsert("card", restored, true) }
                // Sus checklists, comentarios y adjuntos
                session.sync()
                cards = cards?.filter { it.id != card.id }
                actions.showMessage(resources.getString(R.string.card_restored), null)
            } catch (e: ApiException) {
                actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message.orEmpty(), null)
            } finally {
                restoring = null
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.card_trash_title)) },
        text = {
            when {
                failed -> Text(stringResource(R.string.card_trash_needs_connection))
                cards == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else -> LazyColumn(Modifier.heightIn(max = 460.dp).fillMaxWidth()) {
                    item {
                        Text(
                            stringResource(R.string.card_trash_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    if (cards.orEmpty().isEmpty()) item { Text(stringResource(R.string.card_trash_empty), modifier = Modifier.padding(vertical = 12.dp)) }
                    items(cards.orEmpty(), key = { it.id }) { card -> DeletedCardRow(card, busy = restoring == card.id, enabled = restoring == null) { restore(card) } }
                    if (next != null) {
                        item {
                            TextButton(enabled = !loading, onClick = { load(next) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.load_more)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun DeletedCardRow(card: DeletedCard, busy: Boolean, enabled: Boolean, onRestore: () -> Unit) {
    val date = parseInstant(card.deletedAt)?.let { shortDate(it) }.orEmpty()
    val who = card.deletedBy?.name?.takeIf { it.isNotBlank() }
    val title = (card.number?.let { "#$it " } ?: "") + card.title
    val days = daysLeft(card.purgeAt)
    ListItem(
        headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(if (who != null) stringResource(R.string.deleted_by_on, who, date) else stringResource(R.string.deleted_on, date))
                Text(
                    if (card.listOpen && card.listName != null) stringResource(R.string.returns_to_list, card.listName) else stringResource(R.string.returns_to_first_list),
                    color = if (card.listOpen) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary,
                )
                if (card.purgeAt != null) Text(pluralStringResource(R.plurals.purge_in_days, days, days), style = MaterialTheme.typography.bodySmall)
                // Sin permiso para restaurarla: se dice quién puede, en vez de no ofrecer nada sin más
                if (!card.canRestore) {
                    Text(stringResource(R.string.cannot_restore), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        trailingContent = if (card.canRestore) {
            {
                val restoreLabel = stringResource(R.string.restore_card, card.title)
                if (busy) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                } else {
                    TextButton(enabled = enabled, onClick = onRestore, modifier = Modifier.semantics { contentDescription = restoreLabel }) {
                        Text(stringResource(R.string.restore))
                    }
                }
            }
        } else {
            null
        },
    )
}
