package com.jamonete.aediles.ui.boards

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.ViewKanban
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.ImportJob
import com.jamonete.aediles.core.ImportSource
import com.jamonete.aediles.core.WorkspaceMember
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.data.SharedFiles
import com.jamonete.aediles.ui.common.readableWidth
import com.jamonete.aediles.ui.common.uploadErrorMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Como mucho lo que acepta la API. */
private const val MAX_BYTES = 20 * 1024 * 1024

private val MEMBERS = MapSerializer(String.serializer(), String.serializer().nullable)

/** Tipos que se ofrecen en el selector de documentos: JSON (también comprimido) y CSV. */
internal val IMPORT_TYPES = arrayOf(
    "application/json", "application/gzip", "application/x-gzip", "text/csv", "text/comma-separated-values",
    "text/tab-separated-values", "application/csv", "application/vnd.ms-excel", "text/plain", "application/octet-stream",
)

/**
 * Importar un tablero (docs/importacion.md): se elige la exportación JSON de Trello o de Aediles,
 * o un CSV, se revisa el resumen (el servidor reconoce el formato por el contenido) y se asigna
 * cada persona del fichero a alguien del espacio de trabajo, y se sigue el trabajo en el
 * servidor hasta ver el informe. Pantalla completa, como pide Material 3 para tareas de varios
 * pasos. Necesita conexión.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(session: Session, workspaceId: String?, onOpenBoard: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val workspaces = remember { session.replica.sortedWorkspaces() }
    var workspace by rememberSaveable { mutableStateOf(workspaceId?.takeIf { id -> workspaces.any { it.id == id } } ?: workspaces.firstOrNull()?.id) }
    // El trabajo y la asignación se guardan como JSON para sobrevivir a los giros de pantalla
    var jobJson by rememberSaveable { mutableStateOf<String?>(null) }
    val job = remember(jobJson) { jobJson?.let { AppJson.decodeFromString(ImportJob.serializer(), it) } }
    fun setJob(value: ImportJob) { jobJson = AppJson.encodeToString(ImportJob.serializer(), value) }
    var membersJson by rememberSaveable { mutableStateOf("{}") }
    val members = remember(membersJson) { AppJson.decodeFromString(MEMBERS, membersJson) }
    var name by rememberSaveable { mutableStateOf("") }
    var archived by rememberSaveable { mutableStateOf(false) }
    var comments by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun failure(e: ApiException) = uploadErrorMessage(resources, e, R.string.import_needs_connection)

    /** Al salir sin confirmar se descarta la importación (y su fichero en el servidor). */
    fun close() {
        job?.takeIf { it.status == "pending" }?.let { session.discardImport(it.id) }
        onBack()
    }
    BackHandler { close() }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = workspace
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        busy = true
        error = null
        scope.launch {
            try {
                when (val picked = withContext(Dispatchers.IO) { readExport(context, uri) }) {
                    Picked.Unreadable -> error = resources.getString(R.string.import_file_unreadable)
                    Picked.TooBig -> error = resources.getString(R.string.import_file_too_big)
                    is Picked.File -> {
                        val uploaded = session.api.uploadImport(target, picked.bytes, picked.name)
                        name = uploaded.preview?.name.orEmpty()
                        membersJson = AppJson.encodeToString(MEMBERS, uploaded.preview?.members.orEmpty().associate { it.id to it.suggestedUserId })
                        setJob(uploaded)
                    }
                }
            } catch (e: ApiException) {
                error = failure(e)
            } finally {
                busy = false
            }
        }
    }

    fun start() {
        val pending = job ?: return
        busy = true
        error = null
        scope.launch {
            try {
                val body = buildJsonObject {
                    put("name", name.trim().ifEmpty { pending.preview?.name.orEmpty() })
                    put("members", buildJsonObject { members.forEach { (trello, user) -> put(trello, user) } })
                    put("archived", archived)
                    put("comments", comments)
                }
                setJob(session.api.startImport(pending.id, body))
            } catch (e: ApiException) {
                error = failure(e)
            } finally {
                busy = false
            }
        }
    }

    // Mientras está en cola o en marcha, se consulta cada segundo y medio
    LaunchedEffect(job?.id, job?.isRunning) {
        var current = job?.takeIf { it.isRunning } ?: return@LaunchedEffect
        while (current.isRunning) {
            delay(1500)
            try {
                current = session.api.importStatus(current.id)
                setJob(current)
            } catch (_: ApiException) {
                // Sin conexión: se vuelve a intentar
            }
        }
        // El tablero nuevo llega por la sincronización; se pide ya
        if (current.status == "done") session.sync()
    }

    fun openBoard(boardId: String) {
        busy = true
        scope.launch {
            try {
                // Se descarga ya para abrirlo aunque la sincronización no haya llegado
                session.loadBoard(boardId)
                onOpenBoard(boardId)
            } catch (e: ApiException) {
                busy = false
                error = failure(e)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_board)) },
                navigationIcon = { IconButton(onClick = ::close) { Icon(Icons.Filled.Close, stringResource(R.string.close)) } },
                actions = {
                    if (job?.status == "pending") {
                        TextButton(onClick = ::start, enabled = !busy) { Text(stringResource(R.string.import_start)) }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (job?.status) {
                null -> PickStep(
                    workspaces = workspaces.map { it.id to it.name },
                    workspace = workspace,
                    onWorkspace = { workspace = it },
                    busy = busy,
                    error = error,
                    onPick = { pick.launch(IMPORT_TYPES) },
                )
                "pending" -> ReviewStep(
                    session = session,
                    job = job,
                    workspaceId = workspace,
                    name = name,
                    onName = { name = it },
                    members = members,
                    onMember = { trello, user -> membersJson = AppJson.encodeToString(MEMBERS, members + (trello to user)) },
                    archived = archived,
                    onArchived = { archived = it },
                    comments = comments,
                    onComments = { comments = it },
                    error = error,
                )
                "done" -> DoneStep(job, busy, error) { job.result?.boardId?.let(::openBoard) }
                "failed" -> Outcome(Icons.Outlined.ErrorOutline, MaterialTheme.colorScheme.error, stringResource(R.string.import_failed)) {
                    job.error?.let { Description(it) }
                }
                else -> Column(
                    Modifier.fillMaxSize().padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.size(24.dp))
                    Text(stringResource(R.string.import_working), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

// ---- 1. Elegir el fichero ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickStep(
    workspaces: List<Pair<String, String>>,
    workspace: String?,
    onWorkspace: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onPick: () -> Unit,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp).readableWidth(560.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.UploadFile, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.size(24.dp))
        Text(
            stringResource(R.string.import_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.size(8.dp))
        Description(stringResource(R.string.import_description))
        Spacer(Modifier.size(24.dp))
        Text(
            stringResource(R.string.import_how),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).semantics { heading() },
        )
        OutlinedCard(Modifier.fillMaxWidth()) {
            // Son tres orígenes posibles, no pasos: cada uno con su icono
            listOf(
                R.string.import_step_trello to Icons.Outlined.ViewKanban,
                R.string.import_step_aediles to Icons.Outlined.Dashboard,
                R.string.import_step_csv to Icons.Outlined.TableChart,
            ).forEachIndexed { index, (step, icon) ->
                if (index > 0) HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(step), style = MaterialTheme.typography.bodyMedium) },
                    leadingContent = {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                )
            }
        }
        Text(
            stringResource(R.string.import_csv_columns),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp),
        )
        if (workspaces.size > 1) {
            Spacer(Modifier.size(24.dp))
            var expanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = workspaces.firstOrNull { it.first == workspace }?.second.orEmpty(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.workspace)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    workspaces.forEach { (id, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { onWorkspace(id); expanded = false })
                    }
                }
            }
        }
        Spacer(Modifier.size(32.dp))
        if (busy) {
            CircularProgressIndicator()
        } else {
            Button(onClick = onPick) {
                Icon(Icons.Outlined.UploadFile, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.import_choose_file))
            }
        }
        error?.let { ErrorText(it) }
    }
}

// ---- 2. Revisar y asignar los miembros ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewStep(
    session: Session,
    job: ImportJob,
    workspaceId: String?,
    name: String,
    onName: (String) -> Unit,
    members: Map<String, String?>,
    onMember: (String, String?) -> Unit,
    archived: Boolean,
    onArchived: (Boolean) -> Unit,
    comments: Boolean,
    onComments: (Boolean) -> Unit,
    error: String?,
) {
    val preview = job.preview ?: return
    val source = job.source ?: ImportSource.TRELLO
    val people = remember(workspaceId) {
        session.replica.workspaceMembers.values
            .filter { it.workspaceId == workspaceId }
            .sortedBy { it.user.name.lowercase() }
    }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).readableWidth(640.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 120) onName(it) },
            label = { Text(stringResource(R.string.import_board_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(
                R.string.import_contains,
                counts(preview.lists, preview.cards, preview.checklists, preview.comments, preview.attachments, preview.labels, preview.customFields),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            stringResource(R.string.import_format, stringResource(formatName(source))),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (preview.members.isNotEmpty()) {
            Text(
                stringResource(R.string.members),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, top = 16.dp).semantics { heading() },
            )
            Text(
                stringResource(R.string.import_members_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            preview.members.forEach { member ->
                MemberField(
                    label = stringResource(
                        if (source == ImportSource.TRELLO) R.string.import_member_as else R.string.import_member_as_file,
                        member.name.ifBlank { member.username },
                    ),
                    people = people,
                    selected = members[member.id],
                    onSelect = { onMember(member.id, it) },
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        SwitchRow(
            title = stringResource(R.string.import_archived),
            supporting = pluralStringResource(R.plurals.import_archived_cards, preview.archivedCards, preview.archivedCards),
            checked = archived,
            onChange = onArchived,
        )
        // Un CSV no trae comentarios ni adjuntos
        if (source != ImportSource.CSV) {
            SwitchRow(
                title = stringResource(R.string.import_comments),
                supporting = stringResource(R.string.import_comments_hint),
                checked = comments,
                onChange = onComments,
            )
            Text(
                stringResource(if (source == ImportSource.AEDILES) R.string.import_attachments_hint_aediles else R.string.import_attachments_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        error?.let { ErrorText(it) }
        Spacer(Modifier.size(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemberField(label: String, people: List<WorkspaceMember>, selected: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val nobody = stringResource(R.string.import_nobody)
    val display = { m: WorkspaceMember -> "${m.user.name} (@${m.user.username})" }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = people.firstOrNull { it.user.id == selected }?.let(display) ?: nobody,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(nobody) }, onClick = { onSelect(null); expanded = false })
            people.forEach { person ->
                DropdownMenuItem(text = { Text(display(person)) }, onClick = { onSelect(person.user.id); expanded = false })
            }
        }
    }
}

/** Opción con interruptor alineada con los campos (toda la fila lo cambia). */
@Composable
private fun SwitchRow(title: String, supporting: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

// ---- 3. Informe ----

@Composable
private fun DoneStep(job: ImportJob, busy: Boolean, error: String?, onOpen: () -> Unit) {
    val result = job.result ?: return
    Outcome(Icons.Outlined.CheckCircle, MaterialTheme.colorScheme.primary, stringResource(R.string.import_done)) {
        Description(
            counts(result.lists, result.cards, result.checklists, result.comments, result.attachments, result.labels, result.customFields) +
                if (result.dependencies > 0) " · " + pluralStringResource(R.plurals.import_dependencies, result.dependencies, result.dependencies) else "",
        )
        if (result.warnings.isNotEmpty()) {
            Spacer(Modifier.size(16.dp))
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.import_warnings), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    result.warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        Spacer(Modifier.size(32.dp))
        if (busy) CircularProgressIndicator() else Button(onClick = onOpen) { Text(stringResource(R.string.import_open_board)) }
        error?.let { ErrorText(it) }
    }
}

@Composable
private fun Outcome(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).readableWidth(560.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.size(48.dp))
        Icon(icon, null, Modifier.size(72.dp), tint = tint)
        Spacer(Modifier.size(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.size(8.dp))
        content()
    }
}

@Composable
private fun Description(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun ErrorText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun counts(lists: Int, cards: Int, checklists: Int, comments: Int, attachments: Int, labels: Int, fields: Int): String = listOf(
    pluralStringResource(R.plurals.import_lists, lists, lists),
    pluralStringResource(R.plurals.import_cards, cards, cards),
    pluralStringResource(R.plurals.import_checklists, checklists, checklists),
    pluralStringResource(R.plurals.comments, comments, comments),
    pluralStringResource(R.plurals.attachments, attachments, attachments),
    pluralStringResource(R.plurals.import_labels, labels, labels),
    pluralStringResource(R.plurals.import_fields, fields, fields),
).joinToString(" · ")

/** Nombre del formato que reconoció el servidor. */
internal fun formatName(source: String): Int = when (source) {
    ImportSource.AEDILES -> R.string.import_format_aediles
    ImportSource.CSV -> R.string.import_format_csv
    else -> R.string.import_format_trello
}

private sealed interface Picked {
    /** [name]: el nombre del fichero, que en un CSV da nombre al tablero. */
    class File(val bytes: ByteArray, val name: String) : Picked
    data object TooBig : Picked
    data object Unreadable : Picked
}

/** Lee el fichero elegido sin pasar del límite (bloquea: llamar fuera del hilo principal). */
private fun readExport(context: Context, uri: Uri): Picked =
    when (val read = SharedFiles.read(context, uri, MAX_BYTES.toLong(), fallbackName = "board.json")) {
        is SharedFiles.Read.Ok -> Picked.File(read.file.bytes, read.file.name)
        SharedFiles.Read.TooBig -> Picked.TooBig
        SharedFiles.Read.Unreadable -> Picked.Unreadable
    }
