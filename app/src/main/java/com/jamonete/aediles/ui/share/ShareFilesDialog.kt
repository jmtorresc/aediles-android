package com.jamonete.aediles.ui.share

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.data.SharedFiles
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.common.createCardFromText
import com.jamonete.aediles.ui.common.uploadErrorMessage
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fotos y ficheros que otra aplicación comparte con Aediles: van a una tarjeta nueva de la
 * bandeja o se adjuntan a una tarjeta existente (con buscador), con la misma subida, límites y
 * mensajes que el botón de adjuntar. Subir necesita conexión: sin ella se dice claramente.
 */
@Composable
fun ShareFilesDialog(session: Session, uris: List<Uri>, text: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val connection by session.connection.collectAsStateWithLifecycle()
    val offline = connection == Session.Connection.Offline
    // Los nombres los da la otra aplicación: se piden fuera del hilo principal
    var names by remember(uris) { mutableStateOf(uris.map { it.lastPathSegment.orEmpty() }) }
    var toInbox by rememberSaveable { mutableStateOf(true) }
    var title by rememberSaveable { mutableStateOf(text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(255).orEmpty()) }
    LaunchedEffect(uris) {
        names = withContext(Dispatchers.IO) { uris.map { SharedFiles.name(context, it) ?: it.lastPathSegment.orEmpty() } }
        // Sin texto, el título propuesto es el nombre del primer fichero
        if (title.isEmpty()) title = names.firstOrNull().orEmpty().take(255)
    }
    // Lo hecho en un intento anterior que falló a medias: reintentar no repite la tarjeta nueva ni
    // los ficheros ya subidos, y cada fichero conserva su clave de idempotencia en cada tarjeta
    var created by rememberSaveable { mutableStateOf<String?>(null) }
    val uploaded = remember { mutableSetOf<Pair<String, Uri>>() }
    val keys = remember { mutableMapOf<Pair<String, Uri>, String>() }
    var checked by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Los errores se dicen en el propio diálogo (un aviso abajo quedaría detrás de él)
    var error by remember { mutableStateOf<String?>(null) }
    val candidates = remember(query) { attachableCards(session, query) }
    val inbox = stringResource(R.string.inbox)

    /** Lee un fichero fuera del hilo principal; si no se puede, lo dice en el diálogo y devuelve null. */
    suspend fun read(uri: Uri): SharedFiles.File? = when (val read = withContext(Dispatchers.IO) { SharedFiles.read(context, uri) }) {
        is SharedFiles.Read.Ok -> read.file
        SharedFiles.Read.TooBig -> null.also { error = resources.getString(R.string.share_file_too_big) }
        SharedFiles.Read.Unreadable -> null.also { error = resources.getString(R.string.share_file_unreadable) }
    }

    fun send() {
        busy = true
        error = null
        scope.launch {
            try {
                // Antes de crear o adjuntar nada se comprueba que todos se leen y caben, sin retenerlos
                if (!checked) {
                    for (uri in uris) read(uri) ?: return@launch
                    checked = true
                }
                val cardId = if (toInbox) {
                    val id = created ?: session.createCardFromText(Replica.Place.Inbox, text, title = title) ?: return@launch
                    created = id
                    // El adjunto necesita la tarjeta en el servidor: se espera a que salga la cola
                    val sent = withTimeoutOrNull(20_000) { session.pending.first { it == 0 } } != null
                    if (!sent) {
                        actions.showMessage(resources.getString(R.string.share_added_without_files), null)
                        onDone()
                        return@launch
                    }
                    id
                } else {
                    target ?: return@launch
                }
                // De uno en uno: en memoria solo está el fichero que se sube
                for (uri in uris) {
                    val step = cardId to uri
                    if (step in uploaded) continue
                    val file = read(uri) ?: return@launch
                    session.api.uploadAttachment(cardId, Triple(file.name, file.bytes, file.mime), null, keys.getOrPut(step) { Replica.newId() })
                    uploaded += step
                }
                session.sync()
                actions.showMessage(
                    if (toInbox) resources.getString(R.string.added_to_inbox)
                    else resources.getString(R.string.share_attached, session.replica.cards[cardId]?.title.orEmpty()),
                    null,
                )
                onDone()
            } catch (e: ApiException) {
                error = uploadErrorMessage(resources, e)
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDone() },
        title = { Text(stringResource(R.string.share_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (names.size == 1) names.first() else pluralStringResource(R.plurals.shared_files, names.size, names.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(Modifier.selectableGroup()) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.share_new_inbox_card)) },
                        leadingContent = { RadioButton(selected = toInbox, onClick = null) },
                        modifier = Modifier.selectable(selected = toInbox, enabled = !busy, role = Role.RadioButton) { toInbox = true },
                    )
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.share_attach_to_card)) },
                        leadingContent = { RadioButton(selected = !toInbox, onClick = null) },
                        modifier = Modifier.selectable(selected = !toInbox, enabled = !busy, role = Role.RadioButton) { toInbox = false },
                    )
                }
                if (toInbox) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.replace("\n", "").take(255) },
                        label = { Text(stringResource(R.string.card_title)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.search_cards)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(Modifier.heightIn(max = 240.dp).selectableGroup()) {
                        items(candidates, key = { it.id }) { card ->
                            ListItem(
                                headlineContent = { Text(card.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(placeOf(session, card, inbox), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingContent = { RadioButton(selected = target == card.id, onClick = null) },
                                modifier = Modifier.selectable(selected = target == card.id, enabled = !busy, role = Role.RadioButton) { target = card.id },
                            )
                        }
                    }
                }
                (if (offline) stringResource(R.string.share_needs_connection) else error)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && !offline && (if (toInbox) title.isNotBlank() else target != null),
                onClick = ::send,
            ) { Text(stringResource(if (toInbox) R.string.add else R.string.attach)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDone) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Tarjetas a las que se puede adjuntar: de la bandeja o de tableros editables, sin las espejo. */
internal fun attachableCards(session: Session, query: String): List<Card> {
    val replica = session.replica
    val needle = fold(query.trim())
    return replica.cards.values.asSequence()
        .filter { it.archivedAt == null && it.mirrorOfId == null }
        .filter { it.inbox || replica.boards[it.boardId]?.let { board -> board.canEdit && board.closedAt == null } == true }
        .filter { needle.isEmpty() || needle in fold(it.title) }
        .sortedByDescending { it.createdAt.orEmpty() }
        .take(50)
        .toList()
}

/** Dónde está una tarjeta: «Tablero · Lista» o la bandeja. */
private fun placeOf(session: Session, card: Card, inbox: String): String {
    if (card.inbox) return inbox
    val replica = session.replica
    return listOfNotNull(replica.boards[card.boardId]?.name, replica.lists[card.listId]?.name).filter { it.isNotBlank() }.joinToString(" · ")
}

/** Sin mayúsculas ni tildes, para buscar «cafe» y encontrar «Café». */
private fun fold(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
