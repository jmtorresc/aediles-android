package com.jamonete.aediles.ui.boards

import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.TableRows
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jamonete.aediles.ui.moderation.openWebPage
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Board
import com.jamonete.aediles.core.DeletedBoard
import com.jamonete.aediles.core.Workspace
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.common.BoardImage
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.common.StatusBanner
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.SectionHeader
import com.jamonete.aediles.ui.common.TopBarActions
import com.jamonete.aediles.ui.common.daysLeft
import com.jamonete.aediles.ui.rememberRevision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Tableros: los destacados y los de cada espacio de trabajo. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BoardsScreen(session: Session) {
    val revision = session.rememberRevision()
    // Las plantillas no se mezclan con los tableros: van en su sección de cada espacio, también si están destacadas
    val starred = remember(revision) { session.replica.starredBoards().filter { !it.isTemplate } }
    val workspaces = remember(revision) { session.replica.sortedWorkspaces().map { it to session.replica.boardsOf(it.id) } }
    val templates = remember(revision) { workspaces.associate { (workspace, _) -> workspace.id to session.replica.templatesOf(workspace.id) } }
    // Sección de plantillas abierta, por espacio: se recuerda en el dispositivo (plegada si no)
    var viewVersion by remember { mutableIntStateOf(0) }
    val openTemplates = remember(revision, viewVersion) { workspaces.map { it.first.id }.filter { session.replica.viewPref(templatesKey(it)) != null }.toSet() }
    var creatingBoard by rememberSaveable { mutableStateOf(false) }
    var fromTemplate by rememberSaveable { mutableStateOf<String?>(null) }
    var creatingWorkspace by rememberSaveable { mutableStateOf(false) }
    val actions = LocalActions.current
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()
    // Tableros borrados que la cuenta puede restaurar, por espacio (docs/personalizacion.md#papelera-de-tableros).
    // Se piden con conexión y otra vez cuando cambia el número de tableros (al borrar uno)
    val connection by session.connection.collectAsStateWithLifecycle()
    // La dirección de la web llega con la configuración del servidor, que puede cargarse después
    val webUrl = session.configState.collectAsStateWithLifecycle().value?.webUrl?.takeIf { it.isNotBlank() }
    var deleted by remember { mutableStateOf<Map<String, List<DeletedBoard>>>(emptyMap()) }
    var trashOf by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingWorkspace by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val boardCounts = workspaces.map { (workspace, boards) -> workspace.id to boards.size + templates[workspace.id].orEmpty().size }
    LaunchedEffect(boardCounts, connection) {
        if (connection == Session.Connection.Offline) return@LaunchedEffect
        val found = mutableMapOf<String, List<DeletedBoard>>()
        for ((workspace, _) in workspaces) {
            found[workspace.id] = try {
                session.api.deletedBoards(workspace.id)
            } catch (_: ApiException) {
                deleted[workspace.id].orEmpty()
            }
        }
        deleted = found
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.boards)) },
                    actions = { TopBarActions(session) },
                    scrollBehavior = scroll,
                )
                StatusBanner(session)
            }
        },
        floatingActionButton = {
            val label = stringResource(R.string.new_board)
            ExtendedFloatingActionButton(
                onClick = { if (workspaces.isEmpty()) creatingWorkspace = true else creatingBoard = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(label) },
                // El texto del botón extendido no llega a los servicios de accesibilidad: se nombra aquí
                modifier = Modifier.semantics { contentDescription = label },
            )
        },
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
    ) { padding ->
        if (workspaces.isEmpty()) {
            EmptyState(
                Icons.Outlined.Dashboard,
                stringResource(R.string.no_boards),
                stringResource(R.string.no_boards_description),
            ) { Button(onClick = { creatingWorkspace = true }) { Text(stringResource(R.string.new_workspace)) } }
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 12.dp, end = 12.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 88.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (starred.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader(stringResource(R.string.starred)) }
                items(starred, key = { "s" + it.id }) { BoardTile(it) }
            }
            for ((workspace, boards) in workspaces) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "w" + workspace.id) {
                    WorkspaceHeader(workspace, webUrl, online = connection != Session.Connection.Offline) { deletingWorkspace = workspace.id }
                }
                items(boards, key = { it.id }) { BoardTile(it) }
                val own = templates[workspace.id].orEmpty()
                if (boards.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(R.string.workspace_without_boards),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                if (own.isNotEmpty()) {
                    val open = workspace.id in openTemplates
                    item(span = { GridItemSpan(maxLineSpan) }, key = "p" + workspace.id) {
                        TemplatesHeader(own.size, open) {
                            session.apply { setViewPref(templatesKey(workspace.id), if (open) null else "1") }
                            viewVersion++
                        }
                    }
                    if (open) {
                        items(own, key = { "p" + it.id }) { template ->
                            TemplateTile(session, template, online = connection == Session.Connection.Online) { fromTemplate = template.id }
                        }
                    }
                }
                val trash = deleted[workspace.id].orEmpty()
                if (trash.isNotEmpty() || boards.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "t" + workspace.id) {
                        Row(Modifier.padding(horizontal = 4.dp)) {
                            // Todas las tarjetas del espacio en una tabla (docs/personalizacion.md#vista-de-tabla)
                            if (boards.isNotEmpty()) {
                                TextButton(onClick = { actions.openTable(null, workspace.id) }) {
                                    Icon(Icons.Outlined.TableRows, null)
                                    Spacer(Modifier.size(8.dp))
                                    Text(stringResource(R.string.view_as_table))
                                }
                            }
                            if (trash.isNotEmpty()) {
                                TextButton(onClick = { trashOf = workspace.id }) {
                                    Icon(Icons.Outlined.RestoreFromTrash, null)
                                    Spacer(Modifier.size(8.dp))
                                    Text(pluralStringResource(R.plurals.deleted_boards, trash.size, trash.size))
                                }
                            }
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                FlowRow(modifier = Modifier.padding(horizontal = 4.dp)) {
                    TextButton(onClick = { creatingWorkspace = true }) {
                        Icon(Icons.Filled.Add, null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.new_workspace))
                    }
                    TextButton(onClick = { actions.importBoard(null) }) {
                        Icon(Icons.Outlined.UploadFile, null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.import_board))
                    }
                }
            }
        }
    }
    trashOf?.let { workspaceId ->
        val trash = deleted[workspaceId].orEmpty()
        if (trash.isEmpty()) {
            trashOf = null
        } else {
            DeletedBoardsDialog(
                session,
                session.replica.workspaces[workspaceId]?.name.orEmpty(),
                trash,
                onRestored = { id -> deleted = deleted + (workspaceId to trash.filter { it.id != id }) },
                onDismiss = { trashOf = null },
            )
        }
    }
    deletingWorkspace?.let { workspaceId ->
        val workspace = session.replica.workspaces[workspaceId]
        if (workspace == null) {
            deletingWorkspace = null
        } else {
            DeleteWorkspaceDialog(session, workspace, session.replica.allBoardsOf(workspaceId).size, scope) { deletingWorkspace = null }
        }
    }
    if (creatingBoard) NewBoardDialog(session) { creatingBoard = false }
    fromTemplate?.let { NewBoardDialog(session, source = it) { fromTemplate = null } }
    if (creatingWorkspace) NewWorkspaceDialog(session) { creatingWorkspace = false }
}

/**
 * Tableros borrados de un espacio, con los días que faltan para que se borren del todo y
 * «Restaurar». Quienes tenían acceso lo vuelven a recibir por la sincronización.
 */
@Composable
private fun DeletedBoardsDialog(session: Session, workspace: String, boards: List<DeletedBoard>, onRestored: (String) -> Unit, onDismiss: () -> Unit) {
    val actions = LocalActions.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.deleted_boards_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.deleted_boards_description, workspace), style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(boards, key = { it.id }) { board ->
                        val days = daysLeft(board.purgeAt)
                        ListItem(
                            leadingContent = { Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Palette.background(board.background))) },
                            headlineContent = { Text(board.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(pluralStringResource(R.plurals.purge_in_days, days, days)) },
                            trailingContent = {
                                TextButton(enabled = restoring == null, onClick = {
                                    restoring = board.id
                                    scope.launch {
                                        try {
                                            session.api.restoreBoard(board.id)
                                            onRestored(board.id)
                                            // Llega por la sincronización; además se descarga ya para poder abrirlo
                                            session.sync()
                                            session.loadBoardInBackground(board.id)
                                            actions.showMessage(resources.getString(R.string.board_restored, board.name), null)
                                        } catch (e: ApiException) {
                                            actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message.orEmpty(), null)
                                        } finally {
                                            restoring = null
                                        }
                                    }
                                }) { Text(stringResource(R.string.restore)) }
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun BoardTile(board: Board) {
    val actions = LocalActions.current
    val image = board.background.image != null
    // Texto blanco salvo sobre un color claro; sobre una imagen, con un velo oscuro arriba
    val light = !image && Palette.isLight(Palette.backgroundColor(board.background))
    Box(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.background(board.background))
            .clickable { actions.openBoard(board.id) },
    ) {
        BoardImage(board, thumbnail = true)
        if (image) Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x99000000), Color(0x00000000)))))
        Text(
            board.name,
            color = if (light) Color(0xDE000000) else Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
        )
        if (board.starred) {
            Icon(
                Icons.Filled.Star,
                contentDescription = stringResource(R.string.starred),
                tint = Color(0xFFFFD54F),
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).size(20.dp),
            )
        }
    }
}

/** Preferencia de vista: la sección de plantillas de un espacio está abierta. */
private fun templatesKey(workspaceId: String) = "templates:$workspaceId"

/** Cabecera plegable de las plantillas de un espacio (docs/personalizacion.md#plantillas-de-tablero). */
@Composable
private fun TemplatesHeader(count: Int, open: Boolean, onToggle: () -> Unit) {
    val label = pluralStringResource(R.plurals.board_templates_count, count, count)
    val state = stringResource(if (open) R.string.section_expanded else R.string.section_collapsed)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = open, role = Role.Button, onValueChange = { onToggle() })
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { stateDescription = state },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Una plantilla en su sección: se abre como un tablero y su menú crea un tablero a partir de
 * ella o, a quien la administra y con conexión, deja de usarla como plantilla.
 */
@Composable
private fun TemplateTile(session: Session, template: Board, online: Boolean, onCreate: () -> Unit) {
    val actions = LocalActions.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    Box {
        BoardTile(template)
        Box(Modifier.align(Alignment.BottomEnd)) {
            IconButton(onClick = { menu = true }) {
                Icon(
                    Icons.Filled.MoreVert,
                    stringResource(R.string.template_options, template.name),
                    tint = if (template.background.image == null && Palette.isLight(Palette.backgroundColor(template.background))) Color(0xDE000000) else Color.White,
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.create_from_template)) },
                    leadingIcon = { Icon(Icons.Filled.Add, null) },
                    enabled = online,
                    onClick = { menu = false; onCreate() },
                )
                if (template.myRole == "admin") {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.stop_using_as_template)) },
                        leadingIcon = { Icon(Icons.Outlined.Dashboard, null) },
                        enabled = online,
                        onClick = {
                            menu = false
                            scope.launch {
                                try {
                                    val board = session.api.updateBoard(template.id, buildJsonObject { put("is_template", false) })
                                    session.apply { upsert("board", board) }
                                    actions.showMessage(resources.getString(R.string.template_now_board, template.name), null)
                                } catch (e: ApiException) {
                                    actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message.orEmpty(), null)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NewWorkspaceDialog(session: Session, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_workspace)) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true) },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val workspace = session.api.createWorkspace(name.trim())
                            session.apply { upsert("workspace", workspace) }
                            session.sync()
                            onDismiss()
                        } catch (e: ApiException) {
                            busy = false
                            actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message ?: "", null)
                        }
                    }
                },
            ) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Cabecera de un espacio de trabajo en la lista de tableros, con su menú: los ajustes en la web
 * (miembros, visibilidad…) y, para sus administradores y con conexión, eliminarlo.
 */
@Composable
private fun WorkspaceHeader(workspace: Workspace, webUrl: String?, online: Boolean, onDelete: () -> Unit) {
    val context = LocalContext.current
    val web = webUrl?.let { "${it.trimEnd('/')}/w/${workspace.id}/ajustes" }
    val admin = workspace.myRole == "admin"
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionHeader(workspace.name, Modifier.weight(1f))
        if (web != null || admin) {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, stringResource(R.string.workspace_options, workspace.name))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    web?.let { url ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.workspace_settings_web)) },
                            leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null) },
                            onClick = { menu = false; openWebPage(context, url) },
                        )
                    }
                    if (admin) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete_workspace)) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                            enabled = online,
                            onClick = { menu = false; onDelete() },
                            colors = MenuDefaults.itemColors(
                                textColor = MaterialTheme.colorScheme.error,
                                leadingIconColor = MaterialTheme.colorScheme.error,
                            ),
                        )
                    }
                }
            }
        }
    }
}

/** Si lo escrito confirma el borrado del espacio: su nombre, sin contar los espacios de los lados. */
internal fun confirmsWorkspaceName(typed: String, name: String): Boolean = name.isNotBlank() && typed.trim() == name.trim()

/**
 * Eliminar un espacio de trabajo (solo sus administradores, con conexión). Borra también sus
 * tableros para todo el mundo: se pide escribir su nombre, como en la web. Al terminar, el espacio
 * y sus tableros salen de la réplica al momento (los demás reciben la purga por la sincronización).
 * El diálogo sigue abierto mientras dura la petición, que va en el ámbito de la lista ([scope]): la
 * purga del propio borrado puede llegar por el tiempo real antes que la respuesta, el diálogo sale
 * entonces de la composición y con su ámbito se cancelaría la petición (y el aviso).
 */
@Composable
private fun DeleteWorkspaceDialog(session: Session, workspace: Workspace, boards: Int, scope: CoroutineScope, onDismiss: () -> Unit) {
    val actions = LocalActions.current
    val resources = LocalResources.current
    var typed by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val confirmed = confirmsWorkspaceName(typed, workspace.name)
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.delete_workspace_question)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (boards == 0) stringResource(R.string.delete_workspace_description_empty, workspace.name)
                    else pluralStringResource(R.plurals.delete_workspace_description, boards, workspace.name, boards),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it; error = null },
                    label = { Text(stringResource(R.string.delete_workspace_confirm_label)) },
                    supportingText = { Text(error ?: stringResource(R.string.delete_workspace_confirm_hint, workspace.name)) },
                    isError = error != null,
                    singleLine = true,
                    enabled = !busy,
                    // Se compara con el nombre tal cual: sin autocorrección ni mayúscula inicial del teclado
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = confirmed && !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            session.api.deleteWorkspace(workspace.id, workspace.name)
                            session.apply { purgeWorkspace(workspace.id) }
                            onDismiss()
                            actions.showMessage(resources.getString(R.string.workspace_deleted), null)
                        } catch (e: ApiException) {
                            error = if (e.isTransient) resources.getString(R.string.needs_connection) else e.message ?: resources.getString(R.string.needs_connection)
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

