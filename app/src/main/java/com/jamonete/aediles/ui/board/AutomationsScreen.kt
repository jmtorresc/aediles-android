package com.jamonete.aediles.ui.board

import android.icu.text.ListFormatter
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.jamonete.aediles.ui.moderation.openWebPage
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Automation
import com.jamonete.aediles.core.AutomationRun
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.common.ConfirmDialog
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.common.readableWidth
import com.jamonete.aediles.ui.common.relativeTime
import com.jamonete.aediles.ui.rememberRevision
import kotlinx.coroutines.launch

/**
 * Automatizaciones del tablero (docs/automatizaciones.md): gestión básica. Se ven las reglas con
 * su resumen (ya traducido por la API) y su última ejecución, se activan, desactivan y borran, y
 * se consulta su registro. Para crearlas o editarlas se abre la web. Necesita conexión.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationsScreen(session: Session, boardId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val revision = session.rememberRevision()
    val board = remember(revision) { session.replica.boards[boardId] }
    val canManage = board?.isAdmin == true && board.closedAt == null
    val web = session.config?.webUrl?.takeIf { it.isNotBlank() }?.let { "${it.trimEnd('/')}/b/$boardId?automations" }
    var rules by remember { mutableStateOf<List<Automation>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var runsOf by remember { mutableStateOf<Automation?>(null) }
    var deleting by remember { mutableStateOf<Automation?>(null) }

    LaunchedEffect(reload) {
        failed = false
        try {
            rules = session.api.automations(boardId)
        } catch (_: ApiException) {
            failed = true
        }
    }

    fun failure(e: ApiException) = if (e.isTransient) resources.getString(R.string.automations_need_connection) else e.message.orEmpty()
    fun replace(rule: Automation) { rules = rules?.map { if (it.id == rule.id) rule else it } }

    /** Se ve al momento y, si la API no lo acepta, vuelve atrás. */
    fun toggle(rule: Automation, enabled: Boolean) {
        replace(rule.copy(enabled = enabled))
        scope.launch {
            try {
                replace(session.api.setAutomationEnabled(rule.id, enabled))
            } catch (e: ApiException) {
                replace(rule)
                actions.showMessage(failure(e), null)
            }
        }
    }

    val openWeb = web?.let { url -> { openWebPage(context, url) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.automations))
                        board?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    openWeb?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.automations_edit_on_web)) } }
                },
            )
        },
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            val list = rules
            when {
                failed -> EmptyState(Icons.Outlined.CloudOff, stringResource(R.string.automations_failed), stringResource(R.string.automations_need_connection)) {
                    Button(onClick = { reload++ }) { Text(stringResource(R.string.retry)) }
                }
                list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                list.isEmpty() -> EmptyState(Icons.Outlined.SmartToy, stringResource(R.string.automations_empty), stringResource(R.string.automations_empty_description)) {
                    openWeb?.let { Button(onClick = it) { Text(stringResource(R.string.automations_open_web)) } }
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize().readableWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            stringResource(R.string.automations_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(list, key = { it.id }) { rule ->
                        RuleCard(
                            rule = rule,
                            canManage = canManage,
                            onToggle = { toggle(rule, it) },
                            onRuns = { runsOf = rule },
                            onDelete = { deleting = rule },
                        )
                    }
                    if (!canManage) {
                        item {
                            Text(
                                stringResource(R.string.automations_read_only),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    runsOf?.let { RunsSheet(session, it) { runsOf = null } }
    deleting?.let { rule ->
        ConfirmDialog(
            title = stringResource(R.string.automations_delete_question),
            text = stringResource(R.string.automations_delete_description, rule.name),
            confirm = stringResource(R.string.delete),
            // La petición va en el ámbito de la pantalla: el diálogo se cierra al confirmar
            onConfirm = {
                scope.launch {
                    try {
                        session.api.deleteAutomation(rule.id)
                        rules = rules?.filterNot { it.id == rule.id }
                        actions.showMessage(resources.getString(R.string.automations_deleted), null)
                    } catch (e: ApiException) {
                        actions.showMessage(failure(e), null)
                    }
                }
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun RuleCard(rule: Automation, canManage: Boolean, onToggle: (Boolean) -> Unit, onRuns: () -> Unit, onDelete: () -> Unit) {
    val toggleLabel = stringResource(R.string.automations_toggle, rule.name)
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rule.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                if (canManage) {
                    Switch(checked = rule.enabled, onCheckedChange = onToggle, modifier = Modifier.semantics { contentDescription = toggleLabel })
                }
            }
            Spacer(Modifier.size(4.dp))
            Text(sentence(rule), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val last = rule.lastRun
                if (last != null) {
                    val (icon, tint) = statusIcon(last.status)
                    Icon(icon, null, Modifier.size(16.dp), tint = tint)
                    Spacer(Modifier.size(6.dp))
                }
                val state = last?.let { runLine(it) } ?: stringResource(R.string.automations_never)
                Text(
                    if (rule.enabled) state else stringResource(R.string.automations_off) + " · " + state,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onRuns) { Text(stringResource(R.string.automations_runs)) }
                if (canManage) {
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

/** «Cuando…, si…: hacer esto y aquello.», con la conjunción del idioma. */
@Composable
private fun sentence(rule: Automation): String {
    val list = ListFormatter.getInstance()
    val actions = list.format(rule.summary.actions)
    return if (rule.summary.conditions.isEmpty()) {
        stringResource(R.string.automations_sentence, rule.summary.trigger, actions)
    } else {
        stringResource(R.string.automations_sentence_if, rule.summary.trigger, list.format(rule.summary.conditions), actions)
    }
}

@Composable
private fun statusIcon(status: String): Pair<ImageVector, Color> = when (status) {
    "done" -> Icons.Outlined.CheckCircle to MaterialTheme.colorScheme.primary
    "failed" -> Icons.Outlined.ErrorOutline to MaterialTheme.colorScheme.error
    "throttled" -> Icons.Outlined.PauseCircle to MaterialTheme.colorScheme.tertiary
    else -> Icons.Outlined.SmartToy to MaterialTheme.colorScheme.onSurfaceVariant
}

/** «Hecha · hace 5 minutos · motivo». */
@Composable
private fun runLine(run: AutomationRun): String {
    val status = stringResource(
        when (run.status) {
            "done" -> R.string.automation_status_done
            "failed" -> R.string.automation_status_failed
            "throttled" -> R.string.automation_status_throttled
            else -> R.string.automation_status_running
        },
    )
    return listOfNotNull(status, relativeTime(run.startedAt).takeIf { it.isNotEmpty() }, run.error).joinToString(" · ")
}

/** Registro de una regla: sus últimas 50 ejecuciones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RunsSheet(session: Session, rule: Automation, onDismiss: () -> Unit) {
    var runs by remember { mutableStateOf<List<AutomationRun>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(rule.id) {
        try {
            runs = session.api.automationRuns(rule.id)
        } catch (_: ApiException) {
            failed = true
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.automations_runs_of, rule.name),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.automations_runs_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            val list = runs
            when {
                failed -> Text(stringResource(R.string.automations_need_connection), Modifier.padding(vertical = 16.dp))
                list == null -> CircularProgressIndicator(Modifier.padding(16.dp).align(Alignment.CenterHorizontally))
                list.isEmpty() -> Text(stringResource(R.string.automations_never), Modifier.padding(vertical = 16.dp))
                else -> LazyColumn {
                    items(list, key = { it.id }) { run ->
                        val (icon, tint) = statusIcon(run.status)
                        ListItem(
                            headlineContent = { Text(run.card?.title ?: stringResource(R.string.automations_card_gone)) },
                            supportingContent = { Text(runLine(run)) },
                            leadingContent = { Icon(icon, null, tint = tint) },
                        )
                    }
                }
            }
        }
    }
}
