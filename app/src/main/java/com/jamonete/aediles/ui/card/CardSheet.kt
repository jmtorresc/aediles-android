package com.jamonete.aediles.ui.card

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AddReaction
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.jamonete.aediles.R
import com.jamonete.aediles.core.TextImages
import com.jamonete.aediles.core.CommentThreads
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.material3.InputChip
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Alarm
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Attachment
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.Checklist
import com.jamonete.aediles.core.ChecklistItem
import com.jamonete.aediles.core.Comment
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.ui.moderation.BlockMenuItem
import com.jamonete.aediles.ui.moderation.BlockedComment
import com.jamonete.aediles.ui.moderation.ModerationDialogs
import com.jamonete.aediles.ui.moderation.ModerationState
import com.jamonete.aediles.ui.moderation.ReportMenuItem
import com.jamonete.aediles.ui.moderation.rememberModeration
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.data.SharedFiles
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.common.ConfirmDialog
import com.jamonete.aediles.ui.common.DueState
import com.jamonete.aediles.ui.common.LabelChip
import com.jamonete.aediles.ui.common.Markdown
import com.jamonete.aediles.ui.common.MarkdownDialog
import com.jamonete.aediles.ui.common.MarkdownField
import com.jamonete.aediles.ui.common.TextDialog
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.common.activityText
import com.jamonete.aediles.ui.common.dueLabel
import com.jamonete.aediles.ui.common.dueState
import com.jamonete.aediles.ui.common.fileSize
import com.jamonete.aediles.ui.common.relativeTime
import com.jamonete.aediles.ui.common.uploadErrorMessage
import com.jamonete.aediles.ui.rememberRevision
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jamonete.aediles.core.Automation
import com.jamonete.aediles.ui.common.CardNumberLinks
import com.jamonete.aediles.ui.common.cardNumberLinks
import kotlinx.coroutines.delay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import com.jamonete.aediles.ui.common.CoverImageBand
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val REACTIONS = listOf("👍", "🎉", "❤️", "😄", "👀", "🚀")

/** Detalle de una tarjeta en una hoja inferior (móvil; en pantallas medianas, centrada con ancho máximo). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardSheet(session: Session, cardId: String, onDismiss: () -> Unit) {
    val revision = session.rememberRevision()
    val card = remember(revision, cardId) { session.replica.cards[cardId] }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(card == null) { if (card == null) onDismiss() }
    if (card == null) return
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Box {
            key(cardId) { CardDetail(session, card, revision, onDismiss, onClose = null) }
            // La ficha tapa la pantalla de debajo y sus avisos: se muestran también aquí
            SnackbarHost(LocalSnackbar.current, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    }
}

/**
 * Detalle de una tarjeta en un panel al lado del contenido (tableta y pantallas anchas): el
 * tablero, la bandeja o el planificador siguen a la vista y se puede pasar de una tarjeta a otra.
 */
@Composable
fun CardPane(session: Session, cardId: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val revision = session.rememberRevision()
    val card = remember(revision, cardId) { session.replica.cards[cardId] }
    LaunchedEffect(card == null) { if (card == null) onDismiss() }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.fillMaxHeight()) {
        if (card == null) return@Surface
        Column(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                .imePadding()
                .padding(top = 8.dp),
        ) {
            key(cardId) { CardDetail(session, card, revision, onDismiss, onClose = onDismiss) }
        }
    }
}

/** Contenido común de la hoja y del panel; [onClose] pone el botón de cerrar (panel). */
@Composable
private fun CardDetail(session: Session, card: Card, revision: Long, onDismiss: () -> Unit, onClose: (() -> Unit)?) {
    // Una espejo abre su original (docs/personalizacion.md#tarjetas-espejo)
    val original = remember(revision, card.id) { session.replica.mirrorOriginal(card) }
    val shown = original ?: card
    LaunchedEffect(shown.id) { session.loadComments(shown.id) }
    if (card.mirrorOfId != null && original == null) {
        UnavailableMirror(session, card, onDismiss, onClose)
    } else {
        CardContent(session, shown, revision, onDismiss, mirror = card.takeIf { it.mirrorOfId != null }, onClose = onClose)
    }
}

/** Espejo sin original disponible: solo se puede quitar del tablero. */
@Composable
private fun UnavailableMirror(session: Session, mirror: Card, onDismiss: () -> Unit, onClose: (() -> Unit)?) {
    val editable = mirror.boardId?.let { session.replica.boards[it]?.canEdit } == true
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.mirror_unavailable), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            onClose?.let { CloseButton(it) }
        }
        Text(stringResource(R.string.card_not_available_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (editable) {
            OutlinedButton(onClick = { session.apply { deleteCard(mirror.id) }; onDismiss() }) { Text(stringResource(R.string.remove_mirror)) }
        }
    }
}

@Composable
private fun CloseButton(onClose: () -> Unit) {
    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
}

/** Aviso en la cabecera de la hoja, con una acción opcional (plantilla o espejo). */
@Composable
private fun SheetNotice(text: String, action: String?, onAction: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            action?.let { TextButton(onClick = onAction) { Text(it) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardContent(session: Session, card: Card, revision: Long, onDismiss: () -> Unit, mirror: Card? = null, onClose: (() -> Unit)? = null) {
    val replica = session.replica
    val context = LocalContext.current
    val resources = LocalResources.current
    val actions = LocalActions.current
    val board = remember(revision) { card.boardId?.let { replica.boards[it] } }
    val list = remember(revision) { card.listId?.let { replica.lists[it] } }
    val editable = card.inbox || board?.canEdit == true
    val labels = remember(revision) { card.labelIds.mapNotNull { replica.labels[it] } }
    val members = remember(revision) { card.memberIds.mapNotNull { replica.userById(it) } }
    val checklists = remember(revision) { replica.checklistsOf(card.id).map { it to replica.itemsOf(it.id) } }
    val comments = remember(revision) { replica.commentsOf(card.id) }
    val watching = remember(revision) { replica.isWatching(card.id) }
    val fields = remember(revision) { card.boardId?.let { replica.fieldsOf(it) }.orEmpty() }
    val mirrorBoard = remember(revision) { mirror?.boardId?.let { replica.boards[it] } }
    val reminder = remember(revision) { replica.reminderOf(card.id) }
    val me = replica.me
    // Denuncias y bloqueos (docs/moderacion.md): de la tarjeta, de sus adjuntos y de sus comentarios
    val moderation = rememberModeration()
    val blockedIds = remember(revision) { replica.me?.blockedUserIds.orEmpty().toSet() }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    // Aviso con «Deshacer» dentro de la tarjeta (posponer, restaurar una versión)
    var notice by remember(card.id) { mutableStateOf<CardNotice?>(null) }
    // Comentario al que se responde (docs/personalizacion.md#comentarios)
    var replyTo by remember(card.id) { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var attachments by remember { mutableStateOf<List<Attachment>?>(null) }
    var attachmentsFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Botones de tarjeta (docs/automatizaciones.md#botones): con conexión, para administradores y miembros
    var buttons by remember { mutableStateOf<List<Automation>>(emptyList()) }
    LaunchedEffect(card.boardId, board?.canEdit) {
        val boardId = card.boardId
        buttons = if (boardId != null && board?.canEdit == true && !card.isTemplate && card.archivedAt == null) {
            runCatching { session.api.automations(boardId) }.getOrNull()?.filter { it.isCardButton }.orEmpty()
        } else {
            emptyList()
        }
    }
    // El resultado se ve en la tarjeta: el aviso de la pantalla queda detrás de la hoja
    var buttonResult by remember(card.id) { mutableStateOf<String?>(null) }
    var pressing by remember(card.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(buttonResult) {
        if (buttonResult != null) {
            delay(5_000)
            buttonResult = null
        }
    }
    fun press(button: Automation) {
        pressing = button.id
        scope.launch {
            buttonResult = try {
                val runs = session.api.pressAutomation(button.id, card.id)
                session.sync()
                resources.getQuantityString(R.plurals.button_runs, runs, button.name, runs)
            } catch (e: ApiException) {
                if (e.isTransient) resources.getString(R.string.needs_connection) else e.message.orEmpty()
            } finally {
                pressing = null
            }
        }
    }
    // Presencia (docs/sincronizacion.md#presencia): qué tarjeta se ve y si se edita su título o su descripción
    var editingField by remember(card.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(card.id, editingField) { session.setPresenceCard(card.id, editingField) }
    DisposableEffect(card.id) { onDispose { session.setPresenceCard(null, null) } }
    val presence by session.presence.collectAsStateWithLifecycle()
    val editor = card.boardId?.let { presence[it] }.orEmpty().firstOrNull { it.cardId == card.id && it.editing != null }
    // #42 en descripciones y comentarios abre la tarjeta con ese número del mismo tablero
    val numberLinks = remember(revision, card.boardId) { cardNumberLinks(session, card.boardId) { actions.openCard(it) } }

    suspend fun loadAttachments() {
        try {
            val detail = session.api.card(card.id)
            attachments = detail["attachments"]?.let { AppJson.decodeFromJsonElement(ListSerializer(Attachment.serializer()), it) } ?: emptyList()
            attachmentsFailed = false
        } catch (_: ApiException) {
            attachmentsFailed = true
        }
    }
    LaunchedEffect(card.id, card.badges.attachments) { loadAttachments() }

    /** Lee el fichero fuera del hilo principal y lo sube como adjunto. */
    fun upload(read: () -> SharedFiles.Read) {
        scope.launch {
            val file = when (val picked = withContext(Dispatchers.IO) { runCatching(read).getOrDefault(SharedFiles.Read.Unreadable) }) {
                is SharedFiles.Read.Ok -> picked.file.let { Triple(it.name, it.bytes, it.mime) }
                // Como al compartir: se dice por qué no se adjunta
                SharedFiles.Read.TooBig -> return@launch actions.showMessage(resources.getString(R.string.share_file_too_big), null)
                SharedFiles.Read.Unreadable -> return@launch actions.showMessage(resources.getString(R.string.share_file_unreadable), null)
            }
            actions.showMessage(resources.getString(R.string.uploading, file.first), null)
            try {
                session.api.uploadAttachment(card.id, file, null, Replica.newId())
                session.sync()
                loadAttachments()
            } catch (e: ApiException) {
                actions.showMessage(uploadErrorMessage(resources, e), null)
            }
        }
    }
    // «Insertar imagen» en la descripción o un comentario: se adjunta y se inserta su referencia
    var pendingInsert by remember { mutableStateOf<((String) -> Unit)?>(null) }
    fun uploadForText(read: () -> SharedFiles.Read) {
        val insert = pendingInsert ?: return
        pendingInsert = null
        scope.launch {
            val file = when (val picked = withContext(Dispatchers.IO) { runCatching(read).getOrDefault(SharedFiles.Read.Unreadable) }) {
                is SharedFiles.Read.Ok -> picked.file.let { Triple(it.name, it.bytes, it.mime) }
                // Como al compartir: se dice por qué no se adjunta
                SharedFiles.Read.TooBig -> return@launch actions.showMessage(resources.getString(R.string.share_file_too_big), null)
                SharedFiles.Read.Unreadable -> return@launch actions.showMessage(resources.getString(R.string.share_file_unreadable), null)
            }
            actions.showMessage(resources.getString(R.string.uploading, file.first), null)
            try {
                // `inline`: la imagen es para el texto, no la nueva portada de la tarjeta
                val json = session.api.uploadAttachment(card.id, file, null, Replica.newId(), inline = true)
                val attachment = AppJson.decodeFromJsonElement(Attachment.serializer(), json)
                insert(TextImages.markdown(attachment.id, attachment.name))
                session.sync()
                loadAttachments()
            } catch (e: ApiException) {
                actions.showMessage(uploadErrorMessage(resources, e), null)
            }
        }
    }
    val pickTextImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) uploadForText { SharedFiles.read(context, uri) } else pendingInsert = null
    }
    val takeTextImage = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        if (bitmap == null) {
            pendingInsert = null
            return@rememberLauncherForActivityResult
        }
        uploadForText {
            val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
            SharedFiles.Read.Ok(SharedFiles.File("photo-${System.currentTimeMillis()}.jpg", "image/jpeg", bytes))
        }
    }
    val imageAttachments = attachments?.filter { it.thumbnailUrl != null }
    // Qué imágenes son de la tarjeta (null: aún no se sabe, sin conexión se prueba con la caché)
    val imageIds = imageAttachments?.map { it.id.lowercase() }?.toSet()
    val textEditor = TextEditorImages(
        images = imageAttachments,
        request = { source, insert ->
            pendingInsert = insert
            when (source) {
                ImageSource.Gallery -> pickTextImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                ImageSource.Camera -> takeTextImage.launch(null)
            }
        },
        canUpload = editable,
    )
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { upload { SharedFiles.read(context, it) } } }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { upload { SharedFiles.read(context, it) } } }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        bitmap ?: return@rememberLauncherForActivityResult
        upload {
            val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
            SharedFiles.Read.Ok(SharedFiles.File("photo-${System.currentTimeMillis()}.jpg", "image/jpeg", bytes))
        }
    }

    Box {
    LazyColumn(
        Modifier.fillMaxWidth().navigationBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (mirror != null && mirrorBoard != null) {
            item {
                SheetNotice(
                    stringResource(R.string.opened_from_mirror, mirrorBoard.name),
                    stringResource(R.string.remove_mirror).takeIf { mirrorBoard.canEdit },
                ) {
                    session.apply { deleteCard(mirror.id) }
                    actions.showMessage(resources.getString(R.string.mirror_removed), null)
                    onDismiss()
                }
            }
        }
        if (card.isTemplate) {
            item { SheetNotice(stringResource(R.string.card_is_template), stringResource(R.string.create_card)) { dialog = "template" } }
        }
        // Cabecera: ubicación y menú
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(
                        card.number?.let { "#$it" },
                        if (card.inbox) stringResource(R.string.inbox) else listOfNotNull(board?.name, list?.name).joinToString(" › "),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.card_menu)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (watching) R.string.unwatch else R.string.watch)) },
                            onClick = { menu = false; session.apply { watchCard(card.id, !watching) } },
                        )
                        val webUrl = session.config?.webUrl
                        if (webUrl != null && card.boardId != null) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.copy_card_link)) }, onClick = {
                                menu = false
                                copyText(context, "${webUrl.trimEnd('/')}/b/${card.boardId}/c/${card.id}")
                                actions.showMessage(resources.getString(R.string.link_copied), null)
                            })
                        }
                        card.number?.let { number ->
                            DropdownMenuItem(text = { Text(stringResource(R.string.copy_card_number)) }, onClick = {
                                menu = false
                                copyText(context, "#$number")
                                actions.showMessage(resources.getString(R.string.number_copied, number), null)
                            })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.copy)) }, onClick = { menu = false; dialog = "copy" })
                        if (card.boardId != null && !card.isTemplate && card.archivedAt == null) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.mirror_menu)) }, onClick = { menu = false; dialog = "mirror" })
                        }
                        if (editable && card.boardId != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(if (card.isTemplate) R.string.stop_template else R.string.make_template)) },
                                onClick = {
                                    menu = false
                                    session.apply { updateCard(card.id, mapOf("is_template" to JsonPrimitive(!card.isTemplate))) }
                                },
                            )
                        }
                        if (editable) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.move)) }, onClick = { menu = false; dialog = "move" })
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.archive)) },
                                onClick = {
                                    menu = false
                                    session.apply { archiveCard(card.id, true) }
                                    actions.showMessage(resources.getString(R.string.card_archived)) { session.apply { archiveCard(card.id, false) } }
                                    onDismiss()
                                },
                            )
                        }
                        if (card.createdBy == me?.id || board?.isAdmin == true || card.inbox) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menu = false; dialog = "delete" })
                        }
                        // Las de la bandeja son solo de quien las tiene: no hay nada que denunciar
                        if (card.boardId != null) {
                            ReportMenuItem { menu = false; moderation.report(ReportSubject(ReportSubject.Type.Card, card.id)) }
                        }
                    }
                }
                onClose?.let { CloseButton(it) }
            }
        }
        // Portada de imagen, como en Trello (docs/personalizacion.md#portadas-con-imagen)
        if (card.coverAttachmentId != null) {
            item(key = "cover") {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).semantics { contentDescription = resources.getString(R.string.cover_current) }) {
                    CoverImageBand(card, maxHeight = 200.dp)
                }
            }
        }
        // Título y completada
        item {
            var title by remember(card.id, card.title) { mutableStateOf(card.title) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = card.isCompleted,
                    onCheckedChange = { done -> session.apply { completeCard(card.id, done) } },
                    enabled = editable,
                    modifier = Modifier.semantics { contentDescription = resources.getString(R.string.completed) },
                )
                TextField(
                    value = title,
                    onValueChange = { title = it.replace("\n", "") },
                    enabled = editable,
                    textStyle = MaterialTheme.typography.titleLarge,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (title.isNotBlank() && title.trim() != card.title) {
                            session.apply { updateCard(card.id, mapOf("title" to JsonPrimitive(title.trim()))) }
                        }
                    }),
                    modifier = Modifier.weight(1f)
                        .onFocusChanged { state -> editingField = if (state.isFocused) "title" else editingField.takeIf { it != "title" } }
                        .semantics { contentDescription = resources.getString(R.string.card_title) },
                )
            }
        }
        // Otra persona está editando esta tarjeta
        editor?.let { viewer ->
            item {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UserAvatar(viewer.summary(), size = 24.dp, decorative = true)
                        Text(
                            stringResource(if (viewer.editing == "title") R.string.editing_title else R.string.editing_description, viewer.name),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
        }
        // Botones de automatización
        if (buttons.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        buttons.forEach { button ->
                            AssistChip(
                                onClick = { press(button) },
                                enabled = pressing == null,
                                label = { Text(button.name) },
                                leadingIcon = {
                                    if (pressing == button.id) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Bolt, null)
                                },
                            )
                        }
                    }
                    buttonResult?.let { result ->
                        Text(
                            result,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
        }
        // Acciones (el recordatorio personal, también para quien solo ve la tarjeta)
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (reminder == null && !card.isTemplate) {
                    AssistChip(onClick = { dialog = "reminder" }, label = { Text(stringResource(R.string.remind_me)) }, leadingIcon = { Icon(Icons.Outlined.Alarm, null) })
                }
                if (editable) {
                    if (!card.inbox) {
                        AssistChip(onClick = { dialog = "labels" }, label = { Text(stringResource(R.string.labels)) }, leadingIcon = { Icon(Icons.Outlined.Label, null) })
                    }
                    AssistChip(onClick = { dialog = "dates" }, label = { Text(stringResource(R.string.dates)) }, leadingIcon = { Icon(Icons.Outlined.Schedule, null) })
                    AssistChip(onClick = { dialog = "checklist" }, label = { Text(stringResource(R.string.checklist)) }, leadingIcon = { Icon(Icons.Outlined.CheckBox, null) })
                    if (!card.inbox) {
                        AssistChip(onClick = { dialog = "members" }, label = { Text(stringResource(R.string.members)) }, leadingIcon = { Icon(Icons.Outlined.People, null) })
                    }
                    AssistChip(onClick = { dialog = "cover" }, label = { Text(stringResource(R.string.cover)) }, leadingIcon = { Icon(Icons.Outlined.Palette, null) })
                    AssistChip(onClick = { dialog = "move" }, label = { Text(stringResource(R.string.move)) }, leadingIcon = { Icon(Icons.Outlined.DriveFileMove, null) })
                }
            }
        }
        // Etiquetas, miembros y vencimiento
        if (labels.isNotEmpty() || members.isNotEmpty() || card.dueAt != null || reminder != null) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (labels.isNotEmpty()) InfoBlock(stringResource(R.string.labels)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            labels.forEach { LabelChip(it, showName = true) }
                        }
                    }
                    if (members.isNotEmpty()) InfoBlock(stringResource(R.string.members)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { members.forEach { UserAvatar(it, size = 32.dp) } }
                    }
                    if (card.dueAt != null) InfoBlock(stringResource(R.string.due_date)) {
                        val state = dueState(card)
                        val (fg, bg) = when (state) {
                            DueState.Done -> Color.White to Color(0xFF2E7D32)
                            DueState.Overdue -> MaterialTheme.colorScheme.onError to MaterialTheme.colorScheme.error
                            DueState.Soon -> Color.Black to Color(0xFFF2C94C)
                            else -> MaterialTheme.colorScheme.onSurface to MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(color = bg, shape = RoundedCornerShape(8.dp), modifier = Modifier.clickable(enabled = editable) { dialog = "dates" }) {
                                Text(dueLabel(card.dueAt), color = fg, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                            if (editable && !card.isCompleted && !card.isTemplate) SnoozeButton(session, card) { notice = it }
                        }
                    }
                    reminder?.let { at ->
                        InfoBlock(stringResource(R.string.reminder_personal)) { ReminderChip(session, card.id, at) { dialog = "reminder" } }
                    }
                }
            }
        }
        // Dependencias (docs/personalizacion.md#dependencias)
        if (card.boardId != null && mirror == null) {
            item { DependenciesBlock(session, card, revision, editable && !card.isTemplate) { dialog = "blocker" } }
        }
        // Campos personalizados
        if (fields.isNotEmpty()) {
            item { CardFieldsBlock(session, card, fields, editable) }
        }
        // Descripción
        item {
            Description(session, card, editable, numberLinks, imageIds, textEditor, onHistory = { dialog = "history" }) { editing ->
                editingField = if (editing) "description" else editingField.takeIf { it != "description" }
            }
        }
        // Checklists
        for ((checklist, items) in checklists) {
            item(key = "checklist-" + checklist.id) { ChecklistBlock(session, checklist, items, editable) }
        }
        // Adjuntos
        item {
            var attachMenu by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.attachments), Modifier.weight(1f))
                if (editable) {
                    Box {
                        IconButton(onClick = { attachMenu = true }) { Icon(Icons.Filled.Add, stringResource(R.string.attach)) }
                        DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.attach_photo)) }, onClick = {
                                attachMenu = false
                                pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.take_photo)) }, onClick = { attachMenu = false; takePhoto.launch(null) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.attach_file)) }, onClick = { attachMenu = false; pickFile.launch(arrayOf("*/*")) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.attach_link)) }, onClick = { attachMenu = false; dialog = "link" })
                        }
                    }
                }
            }
            when {
                attachmentsFailed -> Text(stringResource(R.string.attachments_need_connection), style = MaterialTheme.typography.bodyMedium)
                attachments?.isEmpty() == true -> Text(stringResource(R.string.no_attachments), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            attachments.orEmpty().forEach { attachment ->
                val isCover = attachment.id == card.coverAttachmentId
                // Las imágenes (las que tienen miniatura) pueden ser la portada
                val toggleCover = if (editable && attachment.thumbnailUrl != null) {
                    {
                        val cover = if (isCover) JsonNull else buildJsonObject { put("attachment_id", attachment.id); put("size", card.coverSize) }
                        session.apply { updateCard(card.id, mapOf("cover" to cover)) }
                    }
                } else {
                    null
                }
                // Lo que ha subido otra persona se puede denunciar
                val report = if (attachment.userId != me?.id) {
                    { moderation.report(ReportSubject(ReportSubject.Type.Attachment, attachment.id)) }
                } else {
                    null
                }
                AttachmentRow(session, attachment, editable, isCover, toggleCover, report) {
                    scope.launch {
                        try {
                            session.api.deleteAttachment(attachment.id)
                            loadAttachments()
                            session.sync()
                        } catch (e: ApiException) {
                            actions.showMessage(e.message ?: "", null)
                        }
                    }
                }
            }
        }
        // Comentarios: el fijado arriba y los demás en hilos (docs/personalizacion.md#comentarios)
        val canComment = card.inbox || board?.canComment == true
        val pinned = comments?.let { CommentThreads.pinned(it) }
        val replyingTo = replyTo?.let { id -> comments?.firstOrNull { it.id == id } }
        item {
            SectionTitle(stringResource(R.string.comments))
            if (canComment) {
                CommentComposer(session, card.id, replyingTo, textEditor, onCancelReply = { replyTo = null }) { body ->
                    session.apply { createComment(card.id, body, replyingTo?.let { it.parentId ?: it.id }) }
                    replyTo = null
                }
            }
        }
        pinned?.let { comment ->
            item(key = "pinned") {
                PinnedComment {
                    CommentRow(
                        session, comment, me?.id, editable, imageIds, numberLinks, moderation,
                        blocked = comment.user?.id in blockedIds,
                        onReply = if (canComment) ({ replyTo = comment.id }) else null,
                    )
                }
            }
        }
        when {
            comments == null -> item { Text(stringResource(R.string.loading_comments), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            comments.isEmpty() -> item { Text(stringResource(R.string.no_comments), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else -> for (thread in CommentThreads.group(comments)) {
                item(key = "comment-" + thread.root.id) {
                    CommentRow(
                        session, thread.root, me?.id, editable, imageIds, numberLinks, moderation,
                        blocked = thread.root.user?.id in blockedIds,
                        onReply = if (canComment) ({ replyTo = thread.root.id }) else null,
                    )
                }
                items(thread.replies, key = { "comment-" + it.id }) { reply ->
                    Box(Modifier.padding(start = 48.dp)) {
                        CommentRow(
                            session, reply, me?.id, editable, imageIds, numberLinks, moderation,
                            blocked = reply.user?.id in blockedIds,
                            onReply = if (canComment) ({ replyTo = thread.root.id }) else null,
                            replyTo = thread.root.user?.name ?: stringResource(R.string.deleted_user),
                        )
                    }
                }
            }
        }
        // Actividad
        item { ActivityBlock(session, card.id) }
    }
    CardNoticeBar(notice, onDone = { notice = null }, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).navigationBarsPadding())
    }

    // El resultado se dice dentro de la tarjeta: el aviso de la pantalla queda detrás de la hoja
    ModerationDialogs(session, moderation) { notice = CardNotice(it) }
    when (dialog) {
        "labels" -> LabelsDialog(session, card) { dialog = null }
        "reminder" -> ReminderDialog(session, card) { dialog = null }
        "history" -> DescriptionHistoryDialog(session, card, editable, onNotice = { notice = it }) { dialog = null }
        "dates" -> DatesDialog(session, card) { dialog = null }
        "checklist" -> TextDialog(
            title = stringResource(R.string.add_checklist),
            label = stringResource(R.string.checklist_title),
            initial = stringResource(R.string.checklist),
            confirm = stringResource(R.string.add),
            onConfirm = { title -> session.apply { createChecklist(card.id, title) } },
            onDismiss = { dialog = null },
        )
        "members" -> MembersPicker(session, card) { dialog = null }
        "blocker" -> BlockerPickerDialog(session, card) { dialog = null }
        "cover" -> CoverDialog(session, card, if (attachmentsFailed) null else attachments.orEmpty().filter { it.thumbnailUrl != null }) { dialog = null }
        "move" -> MoveCardDialog(session, card) { dialog = null }
        "copy" -> MoveCardDialog(session, card, CardDestination.Copy) { dialog = null }
        "template" -> MoveCardDialog(session, card, CardDestination.Template) { dialog = null }
        "mirror" -> MoveCardDialog(session, card, CardDestination.Mirror) { dialog = null }
        "link" -> LinkDialog(onDismiss = { dialog = null }) { name, url ->
            scope.launch {
                try {
                    session.api.uploadAttachment(card.id, null, name to url, Replica.newId())
                    session.sync()
                    loadAttachments()
                } catch (e: ApiException) {
                    actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message ?: "", null)
                }
            }
        }
        "delete" -> ConfirmDialog(
            title = stringResource(R.string.delete_card_question),
            text = stringResource(R.string.delete_card_description),
            confirm = stringResource(R.string.delete),
            onConfirm = { session.apply { deleteCard(card.id) }; onDismiss() },
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.semantics { heading() })
}

@Composable
private fun InfoBlock(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/** Lo que necesita un editor para insertar imágenes adjuntas: las que ya tiene la tarjeta y cómo adjuntar otra. */
class TextEditorImages(
    val images: List<Attachment>?,
    val request: (ImageSource, (String) -> Unit) -> Unit,
    /** Adjuntar exige poder editar la tarjeta: quien solo observa (y comenta) usa las ya adjuntas. */
    val canUpload: Boolean = true,
)

/** Inserta [ref] en el campo, en una línea propia, donde está el cursor. */
private fun TextFieldValue.withImage(ref: String): TextFieldValue {
    val (text, cursor) = TextImages.insert(text, selection.start, ref)
    return TextFieldValue(text, TextRange(cursor))
}

@Composable
private fun Description(
    session: Session,
    card: Card,
    editable: Boolean,
    numberLinks: CardNumberLinks,
    images: Set<String>?,
    editor: TextEditorImages,
    onHistory: () -> Unit,
    onEditing: (Boolean) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(editing) { onEditing(editing) }
    var text by rememberSaveable(card.id, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(card.description.orEmpty())) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.description), Modifier.weight(1f))
            if (!editing && card.descriptionVersion > 0) {
                IconButton(onClick = onHistory) { Icon(Icons.Outlined.History, stringResource(R.string.description_history)) }
            }
            if (editable && !editing) {
                IconButton(onClick = {
                    // Con el cursor al final: lo que se inserte (una imagen) va detrás del texto
                    val current = card.description.orEmpty()
                    text = TextFieldValue(current, TextRange(current.length))
                    editing = true
                }) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit_description)) }
            }
        }
        when {
            editing -> {
                MarkdownField(value = text, onValueChange = { text = it }, minLines = 4)
                Text(stringResource(R.string.markdown_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InsertImageButton(
                        editor.images,
                        onExisting = { image -> text = text.withImage(TextImages.markdown(image.id, image.name)) },
                        onNew = if (editor.canUpload) ({ source -> editor.request(source) { ref -> text = text.withImage(ref) } }) else null,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { editing = false }) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = {
                        val value = text.text.trim()
                        if (value != card.description.orEmpty().trim()) {
                            session.apply { updateCard(card.id, mapOf("description" to (if (value.isEmpty()) JsonNull else JsonPrimitive(value)))) }
                        }
                        editing = false
                    }) { Text(stringResource(R.string.save)) }
                }
            }
            card.hasDescription -> MarkdownText(session, card.id, card.description.orEmpty(), images, numberLinks, MaterialTheme.typography.bodyLarge)
            editable -> Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().clickable { text = TextFieldValue(""); editing = true },
            ) {
                Text(
                    stringResource(R.string.add_description),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ChecklistBlock(session: Session, checklist: Checklist, items: List<ChecklistItem>, editable: Boolean) {
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var editingItem by rememberSaveable { mutableStateOf<String?>(null) }
    var convertingItem by rememberSaveable { mutableStateOf<String?>(null) }
    var itemMenu by remember { mutableStateOf<String?>(null) }
    var newItem by rememberSaveable { mutableStateOf("") }
    val done = items.count { it.checked }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(checklist.title, Modifier.weight(1f))
            Text(stringResource(R.string.checklist_progress, done, items.size), style = MaterialTheme.typography.labelLarge)
            if (editable) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.checklist_menu_named, checklist.title)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menu = false; renaming = true })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            onClick = {
                                menu = false
                                // Sin elementos no hay nada que perder; con ellos, se pregunta antes
                                if (items.isEmpty()) session.apply { deleteChecklist(checklist.id) } else deleting = true
                            },
                        )
                    }
                }
            }
        }
        if (items.isNotEmpty()) LinearProgressIndicator(progress = { done.toFloat() / items.size }, modifier = Modifier.fillMaxWidth())
        items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = item.checked,
                    enabled = editable,
                    onCheckedChange = { checked -> session.apply { updateItem(item.id, checked = checked) } },
                    modifier = Modifier.semantics { contentDescription = item.text },
                )
                Text(
                    item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                    color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).clickable(enabled = editable) { editingItem = item.id },
                )
                if (editable) {
                    Box {
                        IconButton(onClick = { itemMenu = item.id }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.item_menu, item.text)) }
                        DropdownMenu(expanded = itemMenu == item.id, onDismissRequest = { itemMenu = null }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.convert_to_card)) },
                                onClick = { itemMenu = null; convertingItem = item.id },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete_item)) },
                                onClick = { itemMenu = null; session.apply { deleteItem(item.id) } },
                            )
                        }
                    }
                }
            }
        }
        if (editable) {
            fun add() {
                if (newItem.isBlank()) return
                session.apply { createItem(checklist.id, newItem.trim()) }
                newItem = ""
            }
            OutlinedTextField(
                value = newItem,
                onValueChange = { newItem = it },
                placeholder = { Text(stringResource(R.string.add_item)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                trailingIcon = { IconButton(onClick = ::add, enabled = newItem.isNotBlank()) { Icon(Icons.Filled.Add, stringResource(R.string.add_item)) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (renaming) {
        TextDialog(
            title = stringResource(R.string.rename_checklist),
            label = stringResource(R.string.checklist_title),
            initial = checklist.title,
            confirm = stringResource(R.string.save),
            onConfirm = { session.apply { updateChecklist(checklist.id, it) } },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.delete_checklist_question, checklist.title),
            text = pluralStringResource(R.plurals.delete_checklist_description, items.size, items.size),
            confirm = stringResource(R.string.delete),
            onConfirm = { session.apply { deleteChecklist(checklist.id) } },
            onDismiss = { deleting = false },
        )
    }
    convertingItem?.let { id ->
        val item = items.firstOrNull { it.id == id }
        if (item == null) convertingItem = null else ConvertItemDialog(session, item, checklist.cardId) { convertingItem = null }
    }
    editingItem?.let { id ->
        val item = items.firstOrNull { it.id == id }
        if (item != null) {
            TextDialog(
                title = stringResource(R.string.edit_item),
                label = stringResource(R.string.item),
                initial = item.text,
                confirm = stringResource(R.string.save),
                onConfirm = { session.apply { updateItem(id, text = it) } },
                onDismiss = { editingItem = null },
            )
        }
    }
}

@Composable
private fun AttachmentRow(
    session: Session,
    attachment: Attachment,
    editable: Boolean,
    isCover: Boolean,
    onToggleCover: (() -> Unit)?,
    /** «Denunciar…», si el adjunto es de otra persona. */
    onReport: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val isLink = attachment.type == "link"
    var menu by remember { mutableStateOf(false) }
    var viewing by rememberSaveable(attachment.id) { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(attachment.name) },
        supportingContent = {
            val details = if (isLink) {
                attachment.url.orEmpty()
            } else {
                listOfNotNull(
                    stringResource(R.string.cover).takeIf { isCover },
                    attachment.size?.let(::fileSize),
                    relativeTime(attachment.createdAt).takeIf { it.isNotEmpty() },
                ).joinToString(" · ")
            }
            Text(details)
        },
        leadingContent = {
            // Las imágenes, con su miniatura (URL firmada de la API, sin el token)
            if (attachment.thumbnailUrl != null) {
                AsyncImage(
                    model = attachment.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                )
            } else {
                Icon(if (isLink) Icons.Outlined.Link else Icons.Outlined.AttachFile, null)
            }
        },
        trailingContent = {
            if (editable || onReport != null) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.attachment_options_named, attachment.name)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (editable) {
                            onToggleCover?.let { toggle ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (isCover) R.string.remove_cover else R.string.use_as_cover)) },
                                    onClick = { menu = false; toggle() },
                                )
                            }
                            DropdownMenuItem(text = { Text(stringResource(R.string.delete_attachment)) }, onClick = { menu = false; onDelete() })
                        }
                        onReport?.let { report -> ReportMenuItem { menu = false; report() } }
                    }
                }
            }
        },
        modifier = Modifier.clickable {
            if (isLink) {
                // Solo http(s), en el navegador
                val target = attachment.url?.let(Markdown::safeLink) ?: return@clickable
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, target.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) }
            } else {
                viewing = true
            }
        },
    )
    if (viewing) AttachmentViewer(session, attachment) { viewing = false }
}

/**
 * Escribir un comentario o una respuesta ([replyTo]). Lo escrito a medio terminar se guarda en el
 * dispositivo por tarjeta y se recupera al volver (se borra al enviarlo o al cerrar sesión).
 */
@Composable
private fun CommentComposer(
    session: Session,
    cardId: String,
    replyTo: Comment?,
    editor: TextEditorImages,
    onCancelReply: () -> Unit,
    onSend: (String) -> Unit,
) {
    val key = "draft:$cardId"
    var text by rememberSaveable(cardId, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(session.replica.viewPref(key).orEmpty()))
    }
    // Se guarda poco después de dejar de escribir
    LaunchedEffect(text.text) {
        delay(400)
        if (text.text != session.replica.viewPref(key).orEmpty()) session.replica.setViewPref(key, text.text.takeIf { it.isNotBlank() })
    }
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        replyTo?.let { parent ->
            InputChip(
                selected = true,
                onClick = onCancelReply,
                label = { Text(stringResource(R.string.replying_to, parent.user?.name ?: stringResource(R.string.deleted_user))) },
                trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.cancel_reply), Modifier.size(18.dp)) },
            )
        }
        MarkdownField(
            value = text,
            onValueChange = { text = it },
            toolbarWhileWriting = true,
            placeholder = { Text(stringResource(if (replyTo != null) R.string.write_reply else R.string.write_comment)) },
            leadingIcon = {
                InsertImageButton(
                    editor.images,
                    onExisting = { image -> text = text.withImage(TextImages.markdown(image.id, image.name)) },
                    onNew = if (editor.canUpload) ({ source -> editor.request(source) { ref -> text = text.withImage(ref) } }) else null,
                )
            },
            trailingIcon = {
                IconButton(enabled = text.text.isNotBlank(), onClick = {
                    onSend(text.text.trim())
                    text = TextFieldValue("")
                    session.replica.setViewPref(key, null)
                }) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(if (replyTo != null) R.string.reply else R.string.comment))
                }
            },
        )
    }
}

/** El comentario fijado, arriba de los demás. */
@Composable
private fun PinnedComment(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.PushPin, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(stringResource(R.string.pinned_comment), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentRow(
    session: Session,
    comment: Comment,
    meId: String?,
    canPin: Boolean,
    images: Set<String>?,
    numberLinks: CardNumberLinks?,
    moderation: ModerationState,
    /** De una persona bloqueada: se muestra plegado hasta que se pide verlo. */
    blocked: Boolean,
    onReply: (() -> Unit)? = null,
    replyTo: String? = null,
) {
    // Desplegado a mano: vale mientras el comentario siga a la vista
    var revealed by remember(comment.id) { mutableStateOf(false) }
    if (blocked && !revealed) {
        BlockedComment(onShow = { revealed = true })
        return
    }
    val own = comment.user?.id == meId
    // Los ajenos se pueden denunciar, y a quien los escribió, bloquear
    val reportable = remember(comment.id, comment.user?.id, meId) { ReportSubject.comment(comment, meId) }
    val replyState = replyTo?.let { stringResource(R.string.comment_is_reply, it) }
    var menu by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    // Autor, hora y texto se leen juntos (los botones siguen siendo elementos propios); las
    // respuestas lo dicen, además de ir sangradas
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { replyState?.let { stateDescription = it } },
    ) {
        comment.user?.let { UserAvatar(it, size = 36.dp, decorative = true) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(comment.user?.name ?: stringResource(R.string.deleted_user), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.size(8.dp))
                Text(
                    relativeTime(comment.createdAt) + if (comment.editedAt != null) " · " + stringResource(R.string.edited) else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (comment.pinnedAt != null) {
                    Icon(Icons.Outlined.PushPin, stringResource(R.string.pinned_comment), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (own || canPin || reportable != null) {
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.MoreVert, stringResource(R.string.comment_menu_named, comment.user?.name ?: stringResource(R.string.deleted_user)))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (canPin) {
                                val pinned = comment.pinnedAt != null
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (pinned) R.string.unpin_comment else R.string.pin_comment)) },
                                    onClick = { menu = false; session.apply { pinComment(comment.id, !pinned) } },
                                )
                            }
                            if (own) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.edit)) }, onClick = { menu = false; editing = true })
                                DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menu = false; deleting = true })
                            }
                            reportable?.let { subject ->
                                ReportMenuItem { menu = false; moderation.report(subject) }
                                subject.author?.let { author -> BlockMenuItem(session, author, moderation) { menu = false } }
                            }
                        }
                    }
                }
            }
            MarkdownText(session, comment.cardId, comment.body, images, numberLinks, MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                comment.reactions.forEach { reaction ->
                    val mine = meId in reaction.userIds
                    FilterChip(
                        selected = mine,
                        onClick = { session.apply { react(comment.id, reaction.emoji, !mine) } },
                        label = { Text("${reaction.emoji} ${reaction.count}") },
                    )
                }
                Box {
                    IconButton(onClick = { picker = true }) { Icon(Icons.Outlined.AddReaction, stringResource(R.string.add_reaction)) }
                    DropdownMenu(expanded = picker, onDismissRequest = { picker = false }) {
                        Row {
                            REACTIONS.forEach { emoji ->
                                TextButton(onClick = {
                                    picker = false
                                    val already = comment.reactions.any { it.emoji == emoji && meId in it.userIds }
                                    session.apply { react(comment.id, emoji, !already) }
                                }) { Text(emoji) }
                            }
                        }
                    }
                }
                onReply?.let { reply ->
                    // «Responder» a secas no dice a quién: hay uno por comentario
                    val replyLabel = stringResource(R.string.reply_to, comment.user?.name ?: stringResource(R.string.deleted_user))
                    TextButton(onClick = reply, modifier = Modifier.semantics { contentDescription = replyLabel }) { Text(stringResource(R.string.reply)) }
                }
            }
        }
    }
    if (editing) {
        MarkdownDialog(
            title = stringResource(R.string.edit_comment),
            label = stringResource(R.string.comment),
            initial = comment.body,
            confirm = stringResource(R.string.save),
            onConfirm = { session.apply { updateComment(comment.id, it) } },
            onDismiss = { editing = false },
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.delete_comment_question),
            text = stringResource(R.string.delete_comment_description),
            confirm = stringResource(R.string.delete),
            onConfirm = { session.apply { deleteComment(comment.id) } },
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun ActivityBlock(session: Session, cardId: String) {
    val resources = LocalResources.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<com.jamonete.aediles.core.Activity>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded && entries == null) {
            try {
                entries = session.api.cardActivity(cardId)
            } catch (_: ApiException) {
                failed = true
            }
        }
    }
    Column {
        HorizontalDivider()
        OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(top = 12.dp)) {
            Text(stringResource(if (expanded) R.string.hide_activity else R.string.show_activity))
        }
        if (expanded) {
            when {
                failed -> Text(stringResource(R.string.activity_needs_connection))
                entries == null -> Text(stringResource(R.string.loading))
                entries!!.isEmpty() -> Text(stringResource(R.string.no_activity))
                else -> entries!!.take(50).forEach { entry ->
                    ListItem(
                        // Lo que hizo una regla lo firma la automatización (docs/automatizaciones.md)
                        headlineContent = {
                            val who = entry.user?.name ?: entry.automation?.let { stringResource(R.string.automation_by, it.name.orEmpty()) }.orEmpty()
                            Text("$who ${activityText(resources, entry)}")
                        },
                        supportingContent = { Text(relativeTime(entry.createdAt)) },
                        leadingContent = {
                            when {
                                entry.user != null -> UserAvatar(entry.user, size = 32.dp, decorative = true)
                                entry.automation != null -> Box(
                                    Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.Outlined.SmartToy, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer) }
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Copia un texto al portapapeles (enlace o número de la tarjeta). */
private fun copyText(context: android.content.Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Aediles", text))
}

