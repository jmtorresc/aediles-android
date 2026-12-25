package com.jamonete.aediles.ui.card

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions

/**
 * Dependencias de una tarjeta (docs/personalizacion.md#dependencias): las que la bloquean y las
 * que bloquea, con las tarjetas que hay en la réplica (de las demás solo se sabe que existen).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DependenciesBlock(session: Session, card: Card, revision: Long, editable: Boolean, onAdd: () -> Unit) {
    val replica = session.replica
    val actions = LocalActions.current
    val resources = LocalResources.current
    val blockedBy = remember(revision, card) { card.blockedBy.map { it to replica.cards[it.id] } }
    val blocks = remember(revision, card) { card.blocks.map { it to replica.cards[it] } }
    val blocked = remember(revision, card) { replica.isBlocked(card) }
    var hiddenToRemove by remember { mutableStateOf<String?>(null) }
    if (blockedBy.isEmpty() && blocks.isEmpty() && !editable) return

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Con el texto grande, el botón baja a otra línea en vez de partir el título
        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.dependencies),
                // Como los demás títulos de sección de la tarjeta
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (editable) TextButton(onClick = onAdd) { Text(stringResource(R.string.add_blocker)) }
        }
        if (blocked) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(R.string.card_is_blocked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
        if (blockedBy.isNotEmpty()) {
            Text(stringResource(R.string.blocked_by), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            blockedBy.forEach { (ref, other) ->
                DependencyRow(
                    other = other,
                    done = replica.blockerDone(ref),
                    onOpen = other?.let { { actions.openCard(it.id) } },
                    onRemove = if (!editable) null else if (other == null) ({ hiddenToRemove = ref.id }) else ({
                        session.apply { setBlocker(card.id, ref.id, false) }
                        actions.showMessage(resources.getString(R.string.blocker_removed)) {
                            session.apply { setBlocker(card.id, ref.id, true) }
                        }
                    }),
                )
            }
        }
        // Una tarjeta que no se ve no se puede volver a poner: se confirma y no hay «Deshacer»
        hiddenToRemove?.let { blockerId ->
            AlertDialog(
                onDismissRequest = { hiddenToRemove = null },
                title = { Text(stringResource(R.string.remove_hidden_blocker)) },
                text = { Text(stringResource(R.string.remove_hidden_blocker_text)) },
                confirmButton = {
                    TextButton(onClick = {
                        hiddenToRemove = null
                        session.apply { setBlocker(card.id, blockerId, false) }
                        actions.showMessage(resources.getString(R.string.blocker_removed), null)
                    }) { Text(stringResource(R.string.remove)) }
                },
                dismissButton = { TextButton(onClick = { hiddenToRemove = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        if (blocks.isNotEmpty()) {
            Text(stringResource(R.string.blocks), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            blocks.forEach { (id, other) ->
                // Quitarla desde aquí cambia la otra tarjeta: hace falta poder editar su tablero
                val canEditOther = other?.boardId?.let { replica.boards[it]?.canEdit } == true
                DependencyRow(
                    other = other,
                    done = card.isCompleted || card.archivedAt != null,
                    onOpen = other?.let { { actions.openCard(it.id) } },
                    onRemove = if (canEditOther) ({ session.apply { setBlocker(id, card.id, false) } }) else null,
                )
            }
        }
    }
}

@Composable
private fun DependencyRow(other: Card?, done: Boolean, onOpen: (() -> Unit)?, onRemove: (() -> Unit)?) {
    val title = other?.let { listOfNotNull(it.number?.let { n -> "#$n" }, it.title).joinToString(" ") }
        ?: stringResource(R.string.inaccessible_card)
    val state = stringResource(if (done) R.string.dependency_done else R.string.dependency_pending)
    Row(
        Modifier.fillMaxWidth()
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
            .padding(vertical = 4.dp)
            .semantics { contentDescription = "$title, $state" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (done) Icons.Outlined.CheckCircle else Icons.Outlined.Lock,
            null,
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = if (done) TextDecoration.LineThrough else null,
            color = if (other == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        onRemove?.let {
            IconButton(onClick = it) { Icon(Icons.Filled.Close, stringResource(R.string.remove_blocker)) }
        }
    }
}

/**
 * Elegir la tarjeta que bloquea a [card]: las de los tableros de la réplica (también sin
 * conexión), buscando por texto o por número (#42). Comprueba ciclos y límites antes de encolar.
 */
@Composable
fun BlockerPickerDialog(session: Session, card: Card, onDismiss: () -> Unit) {
    val replica = session.replica
    val actions = LocalActions.current
    val resources = LocalResources.current
    var query by rememberSaveable { mutableStateOf("") }
    // El problema se ve en el diálogo: el aviso de la pantalla queda detrás de la hoja
    var problem by remember { mutableStateOf<String?>(null) }
    // Tablero del filtro: null son todos (docs/personalizacion.md#dependencias)
    var boardId by rememberSaveable { mutableStateOf<String?>(null) }
    var boardMenu by remember { mutableStateOf(false) }
    var loads by remember { mutableIntStateOf(0) }
    val boards = remember { replica.openBoards().filter { it.id != card.boardId } }
    LaunchedEffect(boardId) {
        // Un tablero que aún no se haya descargado (recién llegado)
        val id = boardId?.takeIf { it !in replica.loadedBoards } ?: return@LaunchedEffect
        try {
            session.loadBoard(id)
            loads++
        } catch (e: ApiException) {
            problem = if (e.isTransient) resources.getString(R.string.needs_connection) else e.message
        }
    }
    val candidates = remember(query, boardId, loads) { replica.blockerCandidates(card, query, boardId).take(60) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_blocker_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.add_blocker_help), style = MaterialTheme.typography.bodyMedium)
                Dropdown(
                    label = stringResource(R.string.board),
                    value = when (boardId) {
                        null -> stringResource(R.string.all_boards)
                        card.boardId -> stringResource(R.string.this_board)
                        else -> replica.boards[boardId]?.name.orEmpty()
                    },
                    expanded = boardMenu,
                    onExpanded = { boardMenu = it },
                ) {
                    fun pick(id: String?) {
                        boardId = id
                        problem = null
                        boardMenu = false
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.all_boards)) }, onClick = { pick(null) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.this_board)) }, onClick = { pick(card.boardId) })
                    HorizontalDivider()
                    boards.forEach { board ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(board.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    replica.workspaces[board.workspaceId]?.let {
                                        Text(it.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            },
                            onClick = { pick(board.id) },
                        )
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; problem = null },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    label = { Text(stringResource(R.string.search_cards)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                problem?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (candidates.isEmpty()) Text(stringResource(R.string.no_cards_found), style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(candidates, key = { it.id }) { other ->
                        val board = replica.boards[other.boardId]
                        val list = other.listId?.let { replica.lists[it] }
                        ListItem(
                            headlineContent = {
                                Text(listOfNotNull(other.number?.let { "#$it" }, other.title).joinToString(" "), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = { Text(listOfNotNull(board?.name, list?.name).joinToString(" › "), maxLines = 1) },
                            modifier = Modifier.clickable {
                                when (session.apply { setBlocker(card.id, other.id, true) }) {
                                    null -> {
                                        actions.showMessage(resources.getString(R.string.blocker_added), null)
                                        onDismiss()
                                    }
                                    Replica.BlockProblem.Cycle -> problem = resources.getString(R.string.blocker_cycle)
                                    Replica.BlockProblem.TooMany ->
                                        problem = resources.getQuantityString(R.plurals.blocker_too_many, Replica.MAX_BLOCKERS, Replica.MAX_BLOCKERS)
                                    Replica.BlockProblem.Already -> problem = resources.getString(R.string.blocker_already)
                                    else -> problem = resources.getString(R.string.blocker_invalid)
                                }
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
