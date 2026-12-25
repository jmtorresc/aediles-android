package com.jamonete.aediles.ui.moderation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.res.Resources
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Moderation
import com.jamonete.aediles.core.ReportReason
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.core.UserSummary
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.common.Markdown
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.rememberRevision
import kotlinx.coroutines.launch

/*
 * Moderación (docs/moderacion.md): denunciar contenido o a una persona y bloquearla. Las dos cosas
 * van directas al servidor (no por la cola): sin conexión se dice, y se puede reintentar.
 */

/** Abre en el navegador (pestaña personalizada) una página del servidor: términos, privacidad. Solo http(s). */
fun openWebPage(context: Context, url: String) {
    val target = Markdown.safeLink(url)?.takeIf { it.startsWith("http", ignoreCase = true) } ?: return
    try {
        CustomTabsIntent.Builder().build().launchUrl(context, target.toUri())
    } catch (_: ActivityNotFoundException) {
        // Sin navegador en el dispositivo no hay dónde abrirla
    }
}

/** Cómo se nombra a una persona en los menús y diálogos: su nombre o, si no tiene, su usuario. */
@Composable
fun personName(user: UserSummary): String =
    user.name.ifBlank { user.username.takeIf { it.isNotBlank() }?.let { "@$it" } ?: stringResource(R.string.deleted_user) }

/** El texto de cada motivo de denuncia. */
internal fun reasonLabel(reason: ReportReason): Int = when (reason) {
    ReportReason.Spam -> R.string.report_reason_spam
    ReportReason.Harassment -> R.string.report_reason_harassment
    ReportReason.Hate -> R.string.report_reason_hate
    ReportReason.Sexual -> R.string.report_reason_sexual
    ReportReason.Violence -> R.string.report_reason_violence
    ReportReason.Illegal -> R.string.report_reason_illegal
    ReportReason.Other -> R.string.report_reason_other
}

/** El título del diálogo según lo que se denuncia (a una persona, con su nombre). */
internal fun reportTitle(resources: Resources, subject: ReportSubject, name: String): String = when (subject.type) {
    ReportSubject.Type.Comment -> resources.getString(R.string.report_comment)
    ReportSubject.Type.Card -> resources.getString(R.string.report_card)
    ReportSubject.Type.Attachment -> resources.getString(R.string.report_attachment)
    ReportSubject.Type.Board -> resources.getString(R.string.report_board)
    ReportSubject.Type.User -> resources.getString(R.string.report_user, name)
}

/**
 * Por qué no se ha podido denunciar o bloquear, dicho claro: sin conexión ([offline]), demasiadas
 * denuncias seguidas, algo que ya no existe o, si no, lo que explique el servidor.
 */
internal fun moderationError(resources: Resources, error: ApiException, offline: Int): String = when {
    error is ApiException.Network -> resources.getString(offline)
    error is ApiException.Http && error.status == 429 -> resources.getString(R.string.report_too_many)
    error is ApiException.Http && error.status == 404 -> resources.getString(R.string.report_not_found)
    error is ApiException.Http && error.fromApi && !error.message.isNullOrBlank() -> error.message.orEmpty()
    else -> resources.getString(R.string.moderation_failed)
}

/**
 * Lo que hay abierto de moderación en una pantalla: qué se está denunciando, a quién se va a
 * bloquear (pide confirmación) y a quién se está desbloqueando (no la pide). Se conserva si
 * Android recrea la actividad.
 */
@Stable
class ModerationState(reporting: ReportSubject? = null, blocking: UserSummary? = null) {
    var reporting by mutableStateOf(reporting)
        private set
    var blocking by mutableStateOf(blocking)
        private set
    var unblocking by mutableStateOf<UserSummary?>(null)
        private set

    fun report(subject: ReportSubject) { reporting = subject }
    fun block(user: UserSummary) { blocking = user }
    fun unblock(user: UserSummary) { unblocking = user }
    internal fun closeReport() { reporting = null }
    internal fun closeBlock() { blocking = null }
    internal fun unblockDone() { unblocking = null }

    companion object {
        private fun user(values: List<String?>, at: Int): UserSummary? =
            values[at]?.let { UserSummary(it, values[at + 1].orEmpty(), values[at + 2].orEmpty(), values[at + 3]) }

        private fun fields(user: UserSummary?): List<String?> = listOf(user?.id, user?.name, user?.username, user?.avatarUrl)

        val Saver: Saver<ModerationState, Any> = Saver(
            save = { state ->
                ArrayList(listOf(state.reporting?.type?.name, state.reporting?.id) + fields(state.reporting?.author) + fields(state.blocking))
            },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                val values = saved as List<String?>
                val type = values[0]?.let { name -> ReportSubject.Type.entries.firstOrNull { it.name == name } }
                val id = values[1]
                ModerationState(
                    reporting = if (type != null && id != null) ReportSubject(type, id, user(values, 2)) else null,
                    blocking = user(values, 6),
                )
            },
        )
    }
}

@Composable
fun rememberModeration(): ModerationState = rememberSaveable(saver = ModerationState.Saver) { ModerationState() }

/**
 * Los diálogos de [state] (denunciar y confirmar el bloqueo) y el desbloqueo en curso. El resultado
 * («Denuncia enviada…», «Has bloqueado a…» o por qué no se ha podido) va a [onMessage], que cada
 * pantalla enseña donde se vea.
 */
@Composable
fun ModerationDialogs(session: Session, state: ModerationState, onMessage: (String) -> Unit) {
    val resources = LocalResources.current
    state.reporting?.let { subject -> ReportDialog(session, subject, onSent = onMessage, onDismiss = state::closeReport) }
    state.blocking?.let { user -> BlockDialog(session, user, onBlocked = onMessage, onDismiss = state::closeBlock) }
    state.unblocking?.let { user ->
        val name = personName(user)
        LaunchedEffect(user.id) {
            try {
                session.setBlocked(user.id, false)
                onMessage(resources.getString(R.string.user_unblocked, name))
            } catch (e: ApiException) {
                onMessage(moderationError(resources, e, R.string.block_needs_connection))
            } finally {
                state.unblockDone()
            }
        }
    }
}

/** «Denunciar…» en un menú. */
@Composable
fun ReportMenuItem(onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(R.string.report_menu)) }, onClick = onClick)
}

/** «Bloquear a {nombre}» en un menú o, si ya lo está, «Desbloquear a {nombre}». */
@Composable
fun BlockMenuItem(session: Session, user: UserSummary, state: ModerationState, onClose: () -> Unit) {
    val revision = session.rememberRevision()
    val blocked = remember(revision, user.id) { Moderation.isBlocked(session.me, user.id) }
    DropdownMenuItem(
        text = { Text(stringResource(if (blocked) R.string.unblock_user else R.string.block_user, personName(user))) },
        onClick = {
            onClose()
            if (blocked) state.unblock(user) else state.block(user)
        },
    )
}

/** Denunciar una tarjeta, un comentario, un adjunto, un tablero o a una persona. */
@Composable
fun ReportDialog(session: Session, subject: ReportSubject, onSent: (String) -> Unit, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val author = subject.author
    val authorName = author?.let { personName(it) }.orEmpty()
    // A quien ya se tiene bloqueado no se ofrece bloquearlo otra vez
    val canBlock = remember(subject) { author != null && !Moderation.isBlocked(session.me, author.id) }
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var details by rememberSaveable { mutableStateOf("") }
    var alsoBlock by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun send() {
        val chosen = reason
        if (chosen == null || busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val blocked = session.report(subject, chosen, Moderation.details(details), alsoBlock && canBlock)
                onSent(if (blocked) resources.getString(R.string.report_sent) else resources.getString(R.string.report_sent_not_blocked, authorName))
                onDismiss()
            } catch (e: ApiException) {
                error = moderationError(resources, e, R.string.report_needs_connection)
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Outlined.Flag, contentDescription = null) },
        title = { Text(reportTitle(resources, subject, authorName)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.report_whats_wrong),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
                )
                Column(Modifier.selectableGroup()) {
                    ReportReason.entries.forEach { value ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .selectable(selected = reason == value, enabled = !busy, role = Role.RadioButton) { reason = value; error = null },
                        ) {
                            RadioButton(selected = reason == value, onClick = null, enabled = !busy)
                            Text(stringResource(reasonLabel(value)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(Moderation.MAX_DETAILS) },
                    label = { Text(stringResource(R.string.report_details)) },
                    enabled = !busy,
                    minLines = 2,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                if (canBlock) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .toggleable(value = alsoBlock, enabled = !busy, role = Role.Checkbox) { alsoBlock = it },
                    ) {
                        Checkbox(checked = alsoBlock, onCheckedChange = null, enabled = !busy)
                        Text(stringResource(R.string.report_also_block, authorName), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                Text(
                    stringResource(R.string.report_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
                error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = {
            val sending = stringResource(R.string.report_sending)
            TextButton(
                onClick = ::send,
                enabled = reason != null && !busy,
                modifier = Modifier.semantics { if (busy) stateDescription = sending },
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
                }
                Text(stringResource(R.string.report_action))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Confirma el bloqueo de una persona y lo hace: si falla (sin conexión…), se dice aquí y se puede reintentar. */
@Composable
fun BlockDialog(session: Session, user: UserSummary, onBlocked: (String) -> Unit, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val name = personName(user)
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Outlined.Block, contentDescription = null) },
        title = { Text(stringResource(R.string.block_question, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.block_description))
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        },
        confirmButton = {
            val blocking = stringResource(R.string.blocking)
            TextButton(
                enabled = !busy,
                modifier = Modifier.semantics { if (busy) stateDescription = blocking },
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            session.setBlocked(user.id, true)
                            onBlocked(resources.getString(R.string.user_blocked, name))
                            onDismiss()
                        } catch (e: ApiException) {
                            error = moderationError(resources, e, R.string.block_needs_connection)
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.error)
                }
                Text(stringResource(R.string.block_action), color = if (busy) Color.Unspecified else MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Comentario de una persona bloqueada, plegado: no se ve quién ni qué hasta pulsar «Mostrar», que
 * lo despliega solo esa vez.
 */
@Composable
fun BlockedComment(onShow: () -> Unit) {
    val description = stringResource(R.string.show_blocked_comment)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Block, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        Text(
            stringResource(R.string.blocked_comment),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onShow, modifier = Modifier.semantics { contentDescription = description }) { Text(stringResource(R.string.show)) }
    }
}

/**
 * Personas bloqueadas (Ajustes), con «Desbloquear». La lista se pide al servidor: necesita conexión.
 * De paso deja al día a quién tiene bloqueado la cuenta guardada.
 */
@Composable
fun BlockedPeopleDialog(session: Session, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf<List<UserSummary>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    // Resultado de lo último (desbloqueada o por qué no): se lee en voz alta al aparecer
    var status by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(attempt) {
        failed = null
        try {
            val blocked = session.api.blocks()
            people = blocked
            session.me?.let { me -> session.apply { setMe(me.copy(blockedUserIds = blocked.map { it.id })) } }
        } catch (e: ApiException) {
            failed = moderationError(resources, e, R.string.blocked_people_need_connection)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.blocked_people)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val list = people
                when {
                    failed != null -> {
                        Text(failed.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { attempt++ }, modifier = Modifier.padding(top = 4.dp)) { Text(stringResource(R.string.try_again)) }
                    }
                    list == null -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        val loading = stringResource(R.string.loading)
                        CircularProgressIndicator(Modifier.semantics { contentDescription = loading })
                    }
                    list.isEmpty() -> Text(
                        stringResource(R.string.blocked_people_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> list.forEach { user ->
                        val name = personName(user)
                        val description = stringResource(R.string.unblock_user, name)
                        ListItem(
                            headlineContent = { Text(name) },
                            supportingContent = { if (user.username.isNotBlank()) Text("@${user.username}") },
                            leadingContent = { UserAvatar(user, size = 40.dp, decorative = true) },
                            trailingContent = {
                                TextButton(
                                    enabled = busy == null,
                                    modifier = Modifier.semantics { contentDescription = description },
                                    onClick = {
                                        busy = user.id
                                        scope.launch {
                                            try {
                                                session.setBlocked(user.id, false)
                                                people = people?.filter { it.id != user.id }
                                                status = resources.getString(R.string.user_unblocked, name)
                                            } catch (e: ApiException) {
                                                status = moderationError(resources, e, R.string.block_needs_connection)
                                            } finally {
                                                busy = null
                                            }
                                        }
                                    },
                                ) { Text(stringResource(R.string.unblock)) }
                            },
                            // Sobre el fondo del diálogo, no sobre el de las listas de pantalla
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                }
                status?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
