package com.jamonete.aediles.ui.board

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TableRows
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Board
import com.jamonete.aediles.core.BoardList
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.FractionalIndex
import com.jamonete.aediles.core.Label
import com.jamonete.aediles.core.LocalSearch
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.UserSummary
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.common.DueState
import com.jamonete.aediles.ui.common.LabelChip
import com.jamonete.aediles.ui.common.StatusBanner
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.common.WindowWidth
import com.jamonete.aediles.ui.common.dueLabel
import com.jamonete.aediles.ui.common.dueState
import com.jamonete.aediles.ui.common.windowWidth
import com.jamonete.aediles.ui.rememberRevision
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** Fila de la tabla: la tarjeta con lo que se muestra de ella. */
private data class TableRow(
    val card: Card,
    val board: Board?,
    val list: BoardList?,
    val listIndex: Int,
    val labels: List<Label>,
    val members: List<UserSummary>,
    val blocked: Boolean,
) {
    val editable: Boolean get() = board?.canEdit == true
}

/** Columnas por las que se puede ordenar. */
private enum class SortKey { Board, Number, Title, List, Due, Completed, Blocked }

/**
 * Vista de tabla (docs/personalizacion.md#vista-de-tabla) de un tablero ([boardId]) o de todo un
 * espacio ([workspaceId]), desde la réplica y también sin conexión. En pantallas anchas, una tabla
 * con columnas ordenables; en el móvil, una lista compacta con los mismos datos. Se filtra con la
 * sintaxis de la búsqueda, y con una pulsación larga se seleccionan tarjetas para cambiarlas en
 * bloque: cada cambio es la operación de siempre y va por la cola, con «Deshacer».
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TableScreen(session: Session, boardId: String?, workspaceId: String?, onBack: () -> Unit, onBoardView: (() -> Unit)?) {
    val revision = session.rememberRevision()
    val replica = session.replica
    val actions = LocalActions.current
    val resources = LocalResources.current
    val wide = windowWidth() >= WindowWidth.Medium
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf<SortKey?>(null) }
    var ascending by rememberSaveable { mutableStateOf(true) }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var overflow by remember { mutableStateOf(false) }

    val title = remember(revision) {
        boardId?.let { replica.boards[it]?.name } ?: workspaceId?.let { replica.workspaces[it]?.name }.orEmpty()
    }
    val all = remember(revision) { tableRows(replica, boardId, workspaceId) }
    val rows = remember(revision, query, sort, ascending) {
        val visible = LocalSearch.filter(replica, all.map { it.card }, query).map { it.id }.toSet()
        all.filter { it.card.id in visible }.let { sorted(it, sort, ascending) }
    }
    // Lo seleccionado que sigue en la tabla (al archivar o filtrar puede desaparecer)
    val selection = remember(rows, selected) { rows.filter { it.card.id in selected } }
    val selecting = selection.isNotEmpty()
    fun toggle(row: TableRow) {
        if (!row.editable) return
        selected = if (row.card.id in selected) selected - row.card.id else selected + row.card.id
    }
    fun open(row: TableRow) = if (selecting) toggle(row) else actions.openCard(row.card.id)
    fun sortBy(key: SortKey) {
        if (sort == key) ascending = !ascending else { sort = key; ascending = true }
    }
    // Etiquetas y miembros son de un tablero: solo si todo lo seleccionado es del mismo
    val sameBoard = selection.map { it.card.boardId }.distinct().singleOrNull()

    Scaffold(
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        if (selecting) IconButton(onClick = { selected = emptyList() }) { Icon(Icons.Filled.Close, stringResource(R.string.clear_selection)) }
                        else BackButton(onBack)
                    },
                    title = {
                        if (selecting) {
                            Text(pluralStringResource(R.plurals.selected_cards, selection.size, selection.size))
                        } else {
                            Column {
                                Text(stringResource(R.string.table_view))
                                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    },
                    actions = {
                        if (selecting) {
                            IconButton(onClick = { dialog = "move" }) { Icon(Icons.Outlined.DriveFileMove, stringResource(R.string.bulk_move)) }
                            IconButton(onClick = { dialog = "due" }) { Icon(Icons.Outlined.Schedule, stringResource(R.string.bulk_due)) }
                            IconButton(onClick = { complete(session, selection, actions, resources) ; selected = emptyList() }) {
                                Icon(Icons.Outlined.CheckCircle, stringResource(R.string.bulk_complete))
                            }
                            Box {
                                IconButton(onClick = { overflow = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_actions)) }
                                DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.bulk_label)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Label, null) },
                                        enabled = sameBoard != null,
                                        onClick = { overflow = false; dialog = "label" },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.bulk_member)) },
                                        leadingIcon = { Icon(Icons.Outlined.PersonAdd, null) },
                                        enabled = sameBoard != null,
                                        onClick = { overflow = false; dialog = "member" },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.bulk_archive)) },
                                        leadingIcon = { Icon(Icons.Outlined.Archive, null) },
                                        onClick = { overflow = false; archive(session, selection, actions, resources); selected = emptyList() },
                                    )
                                    if (sameBoard == null) {
                                        Text(
                                            stringResource(R.string.bulk_same_board),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).width(240.dp),
                                        )
                                    }
                                }
                            }
                        } else if (onBoardView != null) {
                            IconButton(onClick = onBoardView) { Icon(Icons.Outlined.ViewColumn, stringResource(R.string.view_as_board)) }
                        }
                    },
                )
                StatusBanner(session)
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.FilterList, null) },
                trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } }) else null,
                label = { Text(stringResource(R.string.table_filter)) },
                supportingText = { Text(pluralStringResource(R.plurals.table_count, rows.size, rows.size)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (rows.isEmpty()) {
                Text(
                    stringResource(if (all.isEmpty()) R.string.table_no_cards else R.string.table_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else if (wide) {
                WideTable(rows, workspaceId != null, selection.map { it.card.id }.toSet(), selecting, sort, ascending, ::sortBy, ::toggle, ::open)
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(rows, key = { it.card.id }) { row -> CompactRow(row, workspaceId != null, row.card.id in selected, selecting, { open(row) }, { toggle(row) }) }
                }
            }
        }
    }

    when (dialog) {
        "move" -> MoveDialog(session, boardId, workspaceId, selection) { dialog = null; selected = emptyList() }
        "label" -> sameBoard?.let { board -> ToggleDialog(stringResource(R.string.bulk_label), replica.labelsOf(board).map { it.id to (it.name?.takeIf(String::isNotBlank) ?: com.jamonete.aediles.ui.common.colorName(resources, it.color)) }, onDismiss = { dialog = null }) { labelId, add ->
            bulkToggle(session, selection, actions, resources, add, has = { labelId in it.labelIds }) { card, on -> toggleLabel(card, labelId, on) }
            dialog = null
            selected = emptyList()
        } }
        "member" -> sameBoard?.let { board -> ToggleDialog(stringResource(R.string.bulk_member), replica.membersOf(board).map { it.user.id to it.user.name }, onDismiss = { dialog = null }) { userId, add ->
            bulkToggle(session, selection, actions, resources, add, has = { userId in it.memberIds }) { card, on -> toggleMember(card, userId, on) }
            dialog = null
            selected = emptyList()
        } }
        "due" -> DueDialog(onDismiss = { dialog = null }) { due ->
            setDue(session, selection, actions, resources, due)
            dialog = null
            selected = emptyList()
        }
    }
}

/** Las tarjetas abiertas del tablero o del espacio, en el orden del tablero. */
private fun tableRows(replica: Replica, boardId: String?, workspaceId: String?): List<TableRow> {
    val boards = when {
        boardId != null -> listOfNotNull(replica.boards[boardId])
        workspaceId != null -> replica.boardsOf(workspaceId).filter { it.closedAt == null }
        else -> emptyList()
    }
    return boards.sortedBy { it.name.lowercase() }.flatMap { board ->
        val lists = replica.listsOf(board.id)
        val index = lists.withIndex().associate { (i, list) -> list.id to i }
        val labels = replica.labelsOf(board.id).associateBy { it.id }
        val members = replica.membersOf(board.id).associate { it.user.id to it.user }
        lists.flatMap { replica.cardsOfList(it.id) }
            .filter { it.archivedAt == null && it.mirrorOfId == null && !it.isTemplate }
            .map { card ->
                TableRow(
                    card, board, card.listId?.let { replica.lists[it] }, card.listId?.let { index[it] } ?: Int.MAX_VALUE,
                    card.labelIds.mapNotNull { labels[it] }, card.memberIds.mapNotNull { members[it] ?: replica.userById(it) },
                    replica.isBlocked(card),
                )
            }
    }
}

private fun sorted(rows: List<TableRow>, key: SortKey?, ascending: Boolean): List<TableRow> {
    val comparator: Comparator<TableRow> = when (key) {
        null -> return rows
        SortKey.Board -> compareBy { it.board?.name?.lowercase() }
        SortKey.Number -> compareBy { it.card.number ?: Int.MAX_VALUE }
        SortKey.Title -> compareBy { it.card.title.lowercase() }
        SortKey.List -> compareBy<TableRow>({ it.board?.name?.lowercase() }, { it.listIndex })
        // Sin fecha, siempre al final
        SortKey.Due -> compareBy<TableRow> { it.card.dueAt == null }.thenBy { it.card.dueAt?.let(::parse) }
        SortKey.Completed -> compareBy { it.card.isCompleted }
        SortKey.Blocked -> compareBy { !it.blocked }
    }
    return if (ascending) rows.sortedWith(comparator) else rows.sortedWith(comparator.reversed())
}

private fun parse(iso: String): Instant? = runCatching { Instant.parse(iso) }.getOrNull()

// ---- Tabla de pantallas anchas ----

private val COLUMN_WIDTHS = mapOf(
    SortKey.Number to 64.dp, SortKey.Title to 280.dp, SortKey.Board to 160.dp, SortKey.List to 160.dp,
    SortKey.Due to 132.dp, SortKey.Completed to 88.dp, SortKey.Blocked to 104.dp,
)
private val LABELS_WIDTH = 180.dp
private val MEMBERS_WIDTH = 120.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WideTable(
    rows: List<TableRow>,
    showBoard: Boolean,
    selected: Set<String>,
    selecting: Boolean,
    sort: SortKey?,
    ascending: Boolean,
    onSort: (SortKey) -> Unit,
    onToggle: (TableRow) -> Unit,
    onOpen: (TableRow) -> Unit,
) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().horizontalScroll(scroll)) {
        Row(
            Modifier.background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(48.dp))
            Header(SortKey.Number, "#", sort, ascending, onSort)
            Header(SortKey.Title, stringResource(R.string.col_title), sort, ascending, onSort)
            if (showBoard) Header(SortKey.Board, stringResource(R.string.col_board), sort, ascending, onSort)
            Header(SortKey.List, stringResource(R.string.col_list), sort, ascending, onSort)
            Cell(LABELS_WIDTH) { Text(stringResource(R.string.labels), style = MaterialTheme.typography.labelLarge) }
            Cell(MEMBERS_WIDTH) { Text(stringResource(R.string.members), style = MaterialTheme.typography.labelLarge) }
            Header(SortKey.Due, stringResource(R.string.col_due), sort, ascending, onSort)
            Header(SortKey.Completed, stringResource(R.string.col_completed), sort, ascending, onSort)
            Header(SortKey.Blocked, stringResource(R.string.blocked), sort, ascending, onSort)
        }
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxSize()) {
            items(rows, key = { it.card.id }) { row ->
                val isSelected = row.card.id in selected
                val state = stringResource(if (isSelected) R.string.row_selected else R.string.row_not_selected)
                val selectAction = stringResource(R.string.select_action)
                Row(
                    Modifier
                        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                        .combinedClickable(onClick = { onOpen(row) }, onLongClickLabel = selectAction, onLongClick = { onToggle(row) })
                        .semantics { this.selected = isSelected; stateDescription = state }
                        .padding(horizontal = 8.dp)
                        .heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val selectLabel = stringResource(R.string.select_card, row.card.title)
                    Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggle(row) },
                            enabled = row.editable,
                            modifier = Modifier.semantics { contentDescription = selectLabel },
                        )
                    }
                    Cell(COLUMN_WIDTHS.getValue(SortKey.Number)) {
                        Text(row.card.number?.let { "#$it" }.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Cell(COLUMN_WIDTHS.getValue(SortKey.Title)) {
                        Text(
                            row.card.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textDecoration = if (row.card.isCompleted) TextDecoration.LineThrough else null,
                        )
                    }
                    if (showBoard) Cell(COLUMN_WIDTHS.getValue(SortKey.Board)) { Text(row.board?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Cell(COLUMN_WIDTHS.getValue(SortKey.List)) { Text(row.list?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Cell(LABELS_WIDTH) { Labels(row.labels) }
                    Cell(MEMBERS_WIDTH) { Members(row.members) }
                    Cell(COLUMN_WIDTHS.getValue(SortKey.Due)) { Due(row.card) }
                    Cell(COLUMN_WIDTHS.getValue(SortKey.Completed)) {
                        if (row.card.isCompleted) Icon(Icons.Outlined.CheckCircle, stringResource(R.string.completed), tint = MaterialTheme.colorScheme.primary)
                    }
                    Cell(COLUMN_WIDTHS.getValue(SortKey.Blocked)) {
                        if (row.blocked) Icon(Icons.Outlined.Lock, stringResource(R.string.blocked), tint = MaterialTheme.colorScheme.error)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Header(key: SortKey, text: String, sort: SortKey?, ascending: Boolean, onSort: (SortKey) -> Unit) {
    val active = sort == key
    val description = stringResource(R.string.sort_by, text)
    Row(
        Modifier.width(COLUMN_WIDTHS.getValue(key)).clickable(role = Role.Button, onClickLabel = description) { onSort(key) }
            .padding(vertical = 12.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        if (active) {
            Icon(
                if (ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                stringResource(if (ascending) R.string.ascending else R.string.descending),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun Cell(width: Dp, content: @Composable () -> Unit) {
    Box(Modifier.width(width).padding(horizontal = 8.dp, vertical = 6.dp)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Labels(labels: List<Label>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.take(4).forEach { LabelChip(it, showName = true) }
    }
}

@Composable
private fun Members(members: List<UserSummary>) {
    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) { members.take(4).forEach { UserAvatar(it, size = 24.dp) } }
}

@Composable
private fun Due(card: Card) {
    val due = card.dueAt ?: return
    val state = dueState(card)
    Text(
        dueLabel(due),
        style = MaterialTheme.typography.bodyMedium,
        color = if (state == DueState.Overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}

// ---- Lista compacta del móvil ----

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CompactRow(row: TableRow, showBoard: Boolean, isSelected: Boolean, selecting: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val state = stringResource(if (isSelected) R.string.row_selected else R.string.row_not_selected)
    val selectLabel = stringResource(R.string.select_card, row.card.title)
    val selectAction = stringResource(R.string.select_action)
    ListItem(
        colors = if (isSelected) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors(),
        leadingContent = if (selecting) ({
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggle() },
                enabled = row.editable,
                modifier = Modifier.semantics { contentDescription = selectLabel },
            )
        }) else null,
        headlineContent = {
            Text(
                listOfNotNull(row.card.number?.let { "#$it" }, row.card.title).joinToString(" "),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (row.card.isCompleted) TextDecoration.LineThrough else null,
            )
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    listOfNotNull(row.board?.name?.takeIf { showBoard }, row.list?.name).joinToString(" › "),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
                if (row.labels.isNotEmpty() || row.card.dueAt != null || row.blocked || row.members.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        if (row.blocked) Icon(Icons.Outlined.Lock, stringResource(R.string.blocked), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Due(row.card)
                        row.labels.take(3).forEach { LabelChip(it, showName = true) }
                        Members(row.members)
                    }
                }
            }
        },
        trailingContent = if (row.card.isCompleted) ({ Icon(Icons.Outlined.CheckCircle, stringResource(R.string.completed), tint = MaterialTheme.colorScheme.primary) }) else null,
        modifier = Modifier
            .combinedClickable(onClick = onOpen, onLongClickLabel = selectAction, onLongClick = onToggle)
            .semantics { selected = isSelected; stateDescription = state },
    )
    HorizontalDivider()
}

// ---- Acciones en bloque ----

private fun message(resources: android.content.res.Resources, count: Int) =
    resources.getQuantityString(R.plurals.bulk_done, count, count)

private fun complete(session: Session, rows: List<TableRow>, actions: com.jamonete.aediles.ui.AppActions, resources: android.content.res.Resources) {
    val editable = rows.filter { it.editable }
    // Si ya están todas completadas, se vuelven pendientes
    val target = !editable.all { it.card.isCompleted }
    val changed = editable.filter { it.card.isCompleted != target }.map { it.card.id }
    session.apply { changed.forEach { completeCard(it, target) } }
    actions.showMessage(message(resources, changed.size)) { session.apply { changed.forEach { completeCard(it, !target) } } }
}

private fun archive(session: Session, rows: List<TableRow>, actions: com.jamonete.aediles.ui.AppActions, resources: android.content.res.Resources) {
    val ids = rows.filter { it.editable }.map { it.card.id }
    session.apply { ids.forEach { archiveCard(it, true) } }
    actions.showMessage(message(resources, ids.size)) { session.apply { ids.forEach { archiveCard(it, false) } } }
}

private fun bulkToggle(
    session: Session,
    rows: List<TableRow>,
    actions: com.jamonete.aediles.ui.AppActions,
    resources: android.content.res.Resources,
    add: Boolean,
    has: (Card) -> Boolean,
    apply: Replica.(String, Boolean) -> Unit,
) {
    val changed = rows.filter { it.editable && has(it.card) != add }.map { it.card.id }
    session.apply { changed.forEach { apply(it, add) } }
    actions.showMessage(message(resources, changed.size)) { session.apply { changed.forEach { apply(it, !add) } } }
}

private fun setDue(session: Session, rows: List<TableRow>, actions: com.jamonete.aediles.ui.AppActions, resources: android.content.res.Resources, due: Instant?) {
    val editable = rows.filter { it.editable }
    val before = editable.associate { it.card.id to it.card.dueAt }
    val value: JsonElement = due?.let { JsonPrimitive(it.toString()) } ?: JsonNull
    session.apply { editable.forEach { updateCard(it.card.id, mapOf("due_at" to value)) } }
    actions.showMessage(message(resources, editable.size)) {
        session.apply { before.forEach { (id, old) -> updateCard(id, mapOf("due_at" to (old?.let(::JsonPrimitive) ?: JsonNull))) } }
    }
}

/** Mover lo seleccionado al final de una lista de un tablero editable (del espacio o del tablero). */
@Composable
private fun MoveDialog(session: Session, boardId: String?, workspaceId: String?, rows: List<TableRow>, onDismiss: () -> Unit) {
    val replica = session.replica
    val actions = LocalActions.current
    val resources = LocalResources.current
    val targets = remember {
        val boards = when {
            boardId != null -> listOfNotNull(replica.boards[boardId])
            workspaceId != null -> replica.boardsOf(workspaceId).filter { it.closedAt == null }
            else -> emptyList()
        }.filter { it.canEdit }
        boards.flatMap { board -> replica.listsOf(board.id).map { board to it } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bulk_move)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(targets, key = { it.second.id }) { (board, list) ->
                    ListItem(
                        headlineContent = { Text(list.name) },
                        supportingContent = if (boardId == null) ({ Text(board.name) }) else null,
                        modifier = Modifier.clickable {
                            val editable = rows.filter { it.editable }
                            val before = editable.mapNotNull { row -> row.card.listId?.let { Triple(row.card.id, it, row.card.position) } }
                            var last = replica.cardsOfList(list.id).filter { it.id !in editable.map { r -> r.card.id } }.lastOrNull()?.position
                            session.apply {
                                editable.forEach { row ->
                                    val position = FractionalIndex.positionBetween(last, null)
                                    moveCard(row.card.id, Replica.Place.InList(list.id), position)
                                    last = position
                                }
                            }
                            actions.showMessage(message(resources, editable.size)) {
                                session.apply { before.forEach { (id, listId, position) -> moveCard(id, Replica.Place.InList(listId), position) } }
                            }
                            onDismiss()
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Poner o quitar una etiqueta o una persona a todo lo seleccionado. */
@Composable
private fun ToggleDialog(title: String, options: List<Pair<String, String>>, onDismiss: () -> Unit, onPick: (String, Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(options, key = { it.first }) { (id, name) ->
                    ListItem(
                        headlineContent = { Text(name) },
                        trailingContent = {
                            Row {
                                TextButton(onClick = { onPick(id, true) }) { Text(stringResource(R.string.bulk_add)) }
                                TextButton(onClick = { onPick(id, false) }) { Text(stringResource(R.string.bulk_remove)) }
                            }
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Vencimiento para todo lo seleccionado (a las 9:00 de ese día), o quitarlo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DueDialog(onDismiss: () -> Unit, onPick: (Instant?) -> Unit) {
    val state = rememberDatePickerState()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                val day = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: return@TextButton
                onPick(day.atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant())
            }) { Text(stringResource(R.string.bulk_set_due)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onPick(null) }) { Text(stringResource(R.string.bulk_remove_due)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    ) { DatePicker(state) }
}

/** Icono del conmutador del tablero: abrir la vista de tabla. */
val TableIcon = Icons.Outlined.TableRows
