package com.jamonete.aediles.ui.board

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.jamonete.aediles.R
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Board
import com.jamonete.aediles.core.BoardMember
import com.jamonete.aediles.core.GalleryBackground
import com.jamonete.aediles.core.Invitee
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.ui.moderation.BlockMenuItem
import com.jamonete.aediles.ui.moderation.ModerationDialogs
import com.jamonete.aediles.ui.moderation.ReportMenuItem
import com.jamonete.aediles.ui.moderation.personName
import com.jamonete.aediles.ui.moderation.rememberModeration
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.data.SharedFiles
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.common.BackgroundPicker
import com.jamonete.aediles.ui.common.ConfirmDialog
import com.jamonete.aediles.ui.common.ImageChoice
import com.jamonete.aediles.ui.common.LocalBackgroundImages
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.common.uploadErrorMessage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.text.Normalizer
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Marca del selector: el fondo es (o será, al guardar) una imagen. */
private const val IMAGE = "image"

/** Elección de una ilustración de la galería: `gallery:<id>` (docs/personalizacion.md#galería-de-fondos). */
private const val GALLERY = "gallery:"

/**
 * Nombre, descripción y fondo del tablero (administradores). Funciona sin conexión salvo la
 * imagen de fondo, que se sube al guardar (docs/personalizacion.md#fondos-de-tablero), y los
 * ajustes que van por REST: visibilidad, permisos, portadas y plantilla. Esos se envían en el
 * ámbito de [screenScope] (la pantalla del tablero), que sigue vivo al cerrarse el diálogo.
 */
@Composable
fun BoardSettingsDialog(session: Session, board: Board, screenScope: CoroutineScope, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(board.name) }
    var description by rememberSaveable { mutableStateOf(board.description.orEmpty()) }
    val currentImage = board.background.image
    // Clave de la paleta o #rrggbb elegidos, o IMAGE (la que tiene o la elegida para subir)
    var background by rememberSaveable { mutableStateOf(if (currentImage != null) IMAGE else board.background.value) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var isTemplate by rememberSaveable { mutableStateOf(board.isTemplate) }
    var visibility by rememberSaveable { mutableStateOf(board.visibility.ifEmpty { "private" }) }
    var membersCanInvite by rememberSaveable { mutableStateOf(board.settings.membersCanInvite) }
    var observersCanComment by rememberSaveable { mutableStateOf(board.settings.observersCanComment) }
    var showCovers by rememberSaveable { mutableStateOf(board.settings.showCovers) }
    val connection by session.connection.collectAsStateWithLifecycle()
    val online = connection == Session.Connection.Online
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val actions = LocalActions.current
    val resources = LocalResources.current
    val context = LocalContext.current
    val images = LocalBackgroundImages.current
    val scope = rememberCoroutineScope()
    val currentPreview by produceState<File?>(null, currentImage) {
        if (currentImage != null && images != null) value = images.file(board.id, currentImage, thumbnail = true)
    }
    var gallery by remember { mutableStateOf<List<GalleryBackground>?>(null) }
    var galleryFailed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            gallery = session.api.gallery()
        } catch (_: ApiException) {
            galleryFailed = true
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            picked = uri.toString()
            background = IMAGE
            error = null
        }
    }

    /** Guarda lo que no es la imagen: como operación, también sin conexión. */
    fun saveRest(withBackground: Boolean) {
        val changes = buildJsonObject {
            put("name", name.trim())
            put("description", description.trim().ifEmpty { null })
            if (withBackground) put("background", buildJsonObject { put("type", "color"); put("value", background) })
        }
        session.apply { updateBoard(board.id, changes) }
        // Lo que va por REST, de una vez: solo lo que ha cambiado
        val settings = buildJsonObject {
            if (membersCanInvite != board.settings.membersCanInvite) put("members_can_invite", membersCanInvite)
            if (observersCanComment != board.settings.observersCanComment) put("observers_can_comment", observersCanComment)
            if (showCovers != board.settings.showCovers) put("show_covers", showCovers)
        }
        val rest = buildJsonObject {
            if (settings.isNotEmpty()) put("settings", settings)
            if (visibility != board.visibility) put("visibility", visibility)
            if (isTemplate != board.isTemplate) put("is_template", isTemplate)
        }
        if (rest.isNotEmpty()) {
            screenScope.launch {
                try {
                    val updated = session.api.updateBoard(board.id, rest)
                    session.apply { upsert("board", updated, true) }
                } catch (e: ApiException) {
                    actions.showMessage(
                        if (e.isTransient) resources.getString(R.string.board_permissions_need_connection) else resources.getString(R.string.board_settings_failed, e.message.orEmpty()),
                        null,
                    )
                }
            }
        }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.board_settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text(stringResource(R.string.description)) })
                Text(stringResource(R.string.background), style = MaterialTheme.typography.titleSmall)
                BackgroundPicker(
                    selected = background,
                    image = ImageChoice(
                        preview = picked?.toUri() ?: currentPreview,
                        selected = background == IMAGE,
                        busy = busy,
                        onPick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    ),
                ) {
                    background = it
                    error = null
                }
                Text(stringResource(R.string.gallery), style = MaterialTheme.typography.titleSmall)
                when {
                    gallery != null -> GalleryRow(gallery.orEmpty(), background.removePrefix(GALLERY).takeIf { background.startsWith(GALLERY) }) {
                        background = GALLERY + it.id
                        error = null
                    }
                    galleryFailed -> Text(stringResource(R.string.gallery_needs_connection), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> Text(stringResource(R.string.loading), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    busy -> Text(stringResource(R.string.uploading_background), style = MaterialTheme.typography.bodySmall)
                    picked != null && background == IMAGE -> Text(
                        stringResource(R.string.background_image_on_save),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Visibilidad, permisos, portadas y plantilla: ajustes del tablero por REST (con conexión)
                Text(stringResource(R.string.board_permissions), style = MaterialTheme.typography.titleSmall)
                if (!online) {
                    Text(stringResource(R.string.board_permissions_need_connection), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.selectableGroup()) {
                    listOf(
                        Triple("private", R.string.visibility_private, R.string.visibility_private_hint),
                        Triple("workspace", R.string.visibility_workspace, R.string.visibility_workspace_hint),
                        Triple("public", R.string.visibility_public, R.string.visibility_public_hint),
                    ).forEach { (value, title, hint) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .selectable(selected = visibility == value, enabled = online, role = Role.RadioButton) { visibility = value }
                                .padding(vertical = 4.dp),
                        ) {
                            RadioButton(selected = visibility == value, onClick = null, enabled = online)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(stringResource(title), color = if (online) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                                Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                SettingSwitch(stringResource(R.string.members_can_invite), null, membersCanInvite, online) { membersCanInvite = it }
                SettingSwitch(stringResource(R.string.observers_can_comment), null, observersCanComment, online) { observersCanComment = it }
                SettingSwitch(stringResource(R.string.show_covers), stringResource(R.string.show_covers_description), showCovers, online) { showCovers = it }
                SettingSwitch(stringResource(R.string.use_as_template), stringResource(R.string.use_as_template_description), isTemplate, online) { isTemplate = it }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                if (background.startsWith(GALLERY)) {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val updated = session.api.setGalleryBackground(board.id, background.removePrefix(GALLERY))
                            session.apply { upsert("board", updated, true) }
                            saveRest(withBackground = false)
                        } catch (e: ApiException) {
                            error = uploadErrorMessage(resources, e, R.string.background_image_needs_connection)
                        } finally {
                            busy = false
                        }
                    }
                    return@TextButton
                }
                val uri = picked?.takeIf { background == IMAGE }?.toUri()
                if (uri == null) {
                    // El fondo solo se manda si ha cambiado (una imagen no se puede mandar como color)
                    val current = session.replica.boards[board.id]?.background ?: board.background
                    saveRest(withBackground = background != IMAGE && background != current.value)
                    return@TextButton
                }
                busy = true
                error = null
                scope.launch {
                    try {
                        when (val image = withContext(Dispatchers.IO) { readBackgroundImage(context, uri) }) {
                            PickedImage.TooBig -> error = resources.getString(R.string.background_image_too_big)
                            PickedImage.Unreadable -> error = resources.getString(R.string.background_image_unreadable)
                            is PickedImage.Ready -> {
                                val updated = session.api.uploadBackground(board.id, image.name, image.bytes, image.mime)
                                session.apply { upsert("board", updated, true) }
                                saveRest(withBackground = false)
                            }
                        }
                    } catch (e: ApiException) {
                        error = uploadErrorMessage(resources, e, R.string.background_image_needs_connection)
                    } finally {
                        busy = false
                    }
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Interruptor de un ajuste, con el texto entero como zona táctil. */
@Composable
private fun SettingSwitch(title: String, description: String?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
            description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Miniaturas de la galería de fondos, públicas y en caché para siempre (Coil). */
@Composable
private fun GalleryRow(items: List<GalleryBackground>, selected: String?, onSelect: (GalleryBackground) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items, key = { it.id }) { item ->
            val isSelected = item.id == selected
            Box(
                Modifier
                    .size(width = 96.dp, height = 60.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Palette.hex(item.color) ?: MaterialTheme.colorScheme.surfaceContainerHighest)
                    .then(if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)) else Modifier)
                    .clickable(role = Role.RadioButton) { onSelect(item) }
                    .semantics { contentDescription = item.name; this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(model = item.thumbnailUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                if (isSelected) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private sealed interface PickedImage {
    class Ready(val name: String, val bytes: ByteArray, val mime: String) : PickedImage
    data object TooBig : PickedImage
    data object Unreadable : PickedImage
}

/** Lo que admite la API como imagen de fondo. */
private const val MAX_BACKGROUND_BYTES = 10 * 1024 * 1024
private val SENT_AS_IS = mapOf("image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp", "image/gif" to "gif")

/** Lo más que se lee del fichero elegido antes de reducirlo. */
private const val MAX_READ_BYTES = 64 * 1024 * 1024

/**
 * Lee la imagen elegida (bloquea: fuera del hilo principal). Si la API no la admite tal cual (HEIC,
 * más de 10 MB), se reduce a JPEG de como mucho 2560 px por lado, que es lo que va a guardar.
 */
private fun readBackgroundImage(context: Context, uri: Uri): PickedImage {
    val file = when (val read = SharedFiles.read(context, uri, MAX_READ_BYTES.toLong())) {
        is SharedFiles.Read.Ok -> read.file
        SharedFiles.Read.TooBig -> return PickedImage.TooBig
        SharedFiles.Read.Unreadable -> return PickedImage.Unreadable
    }
    val bytes = file.bytes
    SENT_AS_IS[file.mime]?.let { extension -> if (bytes.size <= MAX_BACKGROUND_BYTES) return PickedImage.Ready("background.$extension", bytes, file.mime) }
    val jpeg = reduceToJpeg(bytes) ?: return PickedImage.Unreadable
    return if (jpeg.size <= MAX_BACKGROUND_BYTES) PickedImage.Ready("background.jpg", jpeg, "image/jpeg") else PickedImage.TooBig
}

private fun reduceToJpeg(bytes: ByteArray, maxSide: Int = 2560): ByteArray? {
    val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        // ImageDecoder aplica la orientación EXIF y decodifica HEIC
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                val scale = min(1.0, maxSide.toDouble() / max(info.size.width, info.size.height))
                decoder.setTargetSize(max(1, (info.size.width * scale).roundToInt()), max(1, (info.size.height * scale).roundToInt()))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

/**
 * Miembros del tablero. Quien puede invitar (los administradores, y los miembros si el tablero lo
 * permite, como comprueba la API) añade aquí a gente del espacio de trabajo o invita por correo o por
 * nombre de usuario; las dos cosas van por REST y necesitan conexión. Los roles se cambian desde la web.
 */
@Composable
fun MembersDialog(session: Session, boardId: String, onDismiss: () -> Unit) {
    val board = remember { session.replica.boards[boardId] }
    var members by remember { mutableStateOf(session.replica.membersOf(boardId)) }
    val canInvite = board != null && (board.isAdmin || (board.myRole == "member" && board.settings.membersCanInvite))
    val candidates = remember(members) {
        session.replica.workspaceMembers.values
            .filter { candidate -> candidate.workspaceId == board?.workspaceId && members.none { it.user.id == candidate.user.id } }
            .sortedBy { it.user.name.lowercase() }
    }
    val connection by session.connection.collectAsStateWithLifecycle()
    val online = connection == Session.Connection.Online
    var who by rememberSaveable { mutableStateOf("") }
    val invitee = remember(who) { Invitee.parse(who) }
    var role by rememberSaveable { mutableStateOf("member") }
    var busy by remember { mutableStateOf(false) }
    // Resultado de lo último (enviada o por qué no): se lee en voz alta al aparecer
    var status by remember { mutableStateOf<String?>(null) }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    // Denunciar o bloquear a alguien del tablero (docs/moderacion.md): a uno mismo, no
    val moderation = rememberModeration()
    val meId = session.me?.id

    fun failure(e: ApiException): String =
        if (e is ApiException.Network) resources.getString(R.string.add_people_needs_connection) else e.message.orEmpty()

    fun added(member: BoardMember) {
        session.apply { upsert("board_member", AppJson.encodeToJsonElement(BoardMember.serializer(), member).jsonObject, true) }
        members = session.replica.membersOf(boardId)
    }

    fun addMember(userId: String) {
        busy = true
        scope.launch {
            try {
                added(session.api.addBoardMember(boardId, userId))
                status = null
            } catch (e: ApiException) {
                status = failure(e)
            } finally {
                busy = false
            }
        }
    }

    fun invite() {
        val to = invitee
        if (to == null || busy) return
        busy = true
        scope.launch {
            try {
                val member = session.api.inviteToBoard(boardId, to, role)
                if (member != null) added(member)
                status = if (member != null) resources.getString(R.string.member_added, member.user.name)
                else resources.getString(R.string.invitation_sent, who.trim())
                who = ""
            } catch (e: ApiException) {
                status = failure(e)
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.members)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (board?.isAdmin == true) {
                    Text(stringResource(R.string.roles_managed_on_web), style = MaterialTheme.typography.bodyMedium)
                }
                members.forEach { member ->
                    val subject = remember(member.user.id, meId) { ReportSubject.user(member.user, meId) }
                    ListItem(
                        headlineContent = { Text(member.user.name) },
                        supportingContent = { Text("@${member.user.username} · ${stringResource(roleName(member.role))}") },
                        leadingContent = { UserAvatar(member.user, size = 40.dp, decorative = true) },
                        trailingContent = subject?.let {
                            {
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { menu = true }) {
                                        Icon(Icons.Filled.MoreVert, stringResource(R.string.person_options_named, personName(member.user)))
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        ReportMenuItem { menu = false; moderation.report(subject) }
                                        BlockMenuItem(session, member.user, moderation) { menu = false }
                                    }
                                }
                            }
                        },
                    )
                }
                if (canInvite) {
                    if (!online) {
                        Text(
                            stringResource(R.string.add_people_needs_connection),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    if (candidates.isNotEmpty()) {
                        Text(
                            stringResource(R.string.from_workspace),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 16.dp).semantics { heading() },
                        )
                        Text(stringResource(R.string.from_workspace_description), style = MaterialTheme.typography.bodyMedium)
                        candidates.forEach { candidate ->
                            val description = stringResource(R.string.add_member_to_board, candidate.user.name)
                            ListItem(
                                headlineContent = { Text(candidate.user.name) },
                                supportingContent = { Text("@${candidate.user.username}") },
                                leadingContent = { UserAvatar(candidate.user, size = 40.dp, decorative = true) },
                                trailingContent = {
                                    TextButton(
                                        onClick = { addMember(candidate.user.id) },
                                        enabled = online && !busy,
                                        modifier = Modifier.semantics { contentDescription = description },
                                    ) { Text(stringResource(R.string.add)) }
                                },
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.invite_people),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 16.dp).semantics { heading() },
                    )
                    Text(stringResource(R.string.invite_people_description), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = who,
                        onValueChange = { who = it; status = null },
                        label = { Text(stringResource(R.string.email_or_username)) },
                        singleLine = true,
                        enabled = online,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { invite() }),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    val roles = buildList<String> {
                        add("member")
                        add("observer")
                        // Invitar como administrador es solo de administradores (la API lo exige)
                        if (board?.isAdmin == true) add("admin")
                    }
                    Column(Modifier.selectableGroup().padding(top = 8.dp)) {
                        roles.forEach { value ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = role == value, enabled = online, role = Role.RadioButton) { role = value }
                                    .padding(vertical = 4.dp),
                            ) {
                                RadioButton(selected = role == value, onClick = null, enabled = online)
                                Text(stringResource(roleName(value)), modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                    Button(
                        onClick = ::invite,
                        enabled = online && !busy && invitee != null,
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text(stringResource(R.string.send_invitation)) }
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
    ModerationDialogs(session, moderation) { status = it }
}

private fun roleName(role: String): Int = when (role) {
    "admin" -> R.string.role_admin
    "observer" -> R.string.role_observer
    else -> R.string.role_member
}

/** Tarjetas y listas archivadas, con opción de restaurarlas (se ven con conexión). */
@Composable
fun ArchivedDialog(session: Session, boardId: String, onDismiss: () -> Unit) {
    var cards by remember { mutableStateOf<List<JsonObject>?>(null) }
    var lists by remember { mutableStateOf<List<JsonObject>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(boardId) {
        try {
            cards = session.api.archived(boardId, "cards")
            lists = session.api.archived(boardId, "lists")
        } catch (_: ApiException) {
            failed = true
        }
    }
    fun restore(entity: String, value: JsonObject) {
        val id = value["id"]?.jsonPrimitive?.contentOrNull ?: return
        session.apply {
            upsert(entity, value)
            if (entity == "card") archiveCard(id, false) else archiveList(id, false)
        }
        if (entity == "card") cards = cards?.minus(value) else lists = lists?.minus(value)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.archived_items)) },
        text = {
            when {
                failed -> Text(stringResource(R.string.archived_needs_connection))
                cards == null -> CircularProgressIndicator()
                else -> LazyColumn(Modifier.heightIn(max = 420.dp).fillMaxWidth()) {
                    item { Text(stringResource(R.string.cards), style = MaterialTheme.typography.titleSmall) }
                    if (cards.orEmpty().isEmpty()) item { Text(stringResource(R.string.no_archived_cards)) }
                    items(cards.orEmpty()) { card ->
                        ListItem(
                            headlineContent = { Text(card["title"]?.jsonPrimitive?.contentOrNull.orEmpty()) },
                            trailingContent = { TextButton(onClick = { restore("card", card) }) { Text(stringResource(R.string.restore)) } },
                        )
                    }
                    item { Text(stringResource(R.string.lists), style = MaterialTheme.typography.titleSmall) }
                    if (lists.orEmpty().isEmpty()) item { Text(stringResource(R.string.no_archived_lists)) }
                    items(lists.orEmpty()) { list ->
                        ListItem(
                            headlineContent = { Text(list["name"]?.jsonPrimitive?.contentOrNull.orEmpty()) },
                            trailingContent = { TextButton(onClick = { restore("list", list) }) { Text(stringResource(R.string.restore)) } },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

/**
 * Confirmación de borrar el tablero. La petición va en el ámbito de [scope] (la pantalla del
 * tablero): el diálogo se cierra al confirmar y con él se cancelaría la suya, de modo que el
 * tablero se borraba en el servidor sin salir de la pantalla.
 */
@Composable
fun DeleteBoardDialog(session: Session, board: Board, scope: CoroutineScope, onDeleted: () -> Unit, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    ConfirmDialog(
        title = stringResource(R.string.delete_board_question),
        text = stringResource(R.string.delete_board_description, board.name),
        confirm = stringResource(R.string.delete),
        onConfirm = {
            scope.launch {
                try {
                    session.api.deleteBoard(board.id, board.name)
                    onDeleted()
                    session.apply { purgeBoard(board.id) }
                    actions.showMessage(resources.getString(R.string.board_deleted), null)
                } catch (e: ApiException) {
                    actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message ?: "", null)
                }
            }
        },
        onDismiss = onDismiss,
    )
}


/**
 * Exportar el tablero (docs/personalizacion.md#exportar-un-tablero): JSON completo o CSV para una
 * hoja de cálculo, guardado donde se elija con el diálogo del sistema, sin permisos de
 * almacenamiento. Se escribe a medida que llega, sin cargar el tablero entero en memoria.
 * Necesita conexión.
 */
@Composable
fun ExportBoardDialog(session: Session, board: Board, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    var format by rememberSaveable { mutableStateOf("json") }
    var busy by remember { mutableStateOf(false) }

    fun save(uri: Uri?) {
        uri ?: return
        busy = true
        scope.launch {
            val resolver = context.contentResolver
            try {
                withContext(Dispatchers.IO) {
                    val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("no output")
                    out.use { session.api.exportBoard(board.id, format, it) }
                }
                actions.showMessage(resources.getString(R.string.board_exported), null)
                onDismiss()
            } catch (e: ApiException) {
                discardDocument(context, uri)
                actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message.orEmpty(), null)
            } catch (_: IOException) {
                discardDocument(context, uri)
                actions.showMessage(resources.getString(R.string.export_failed), null)
            } finally {
                busy = false
            }
        }
    }
    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), ::save)
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), ::save)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.export_board_title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                listOf(
                    Triple("json", R.string.export_json, R.string.export_json_description),
                    Triple("csv", R.string.export_csv, R.string.export_csv_description),
                ).forEach { (value, title, description) ->
                    ListItem(
                        headlineContent = { Text(stringResource(title)) },
                        supportingContent = { Text(stringResource(description)) },
                        leadingContent = { RadioButton(selected = format == value, onClick = null) },
                        modifier = Modifier.selectable(selected = format == value, enabled = !busy, role = Role.RadioButton) { format = value },
                    )
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (session.connection.value == Session.Connection.Offline) {
                    actions.showMessage(resources.getString(R.string.needs_connection), null)
                    return@TextButton
                }
                val name = exportFileName(board.name, format, LocalDate.now())
                if (format == "csv") saveCsv.launch(name) else saveJson.launch(name)
            }) { Text(stringResource(R.string.export)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Nombre propuesto para la exportación: `aediles-<tablero>-<fecha>.<formato>`. */
internal fun exportFileName(board: String, format: String, date: LocalDate): String {
    val slug = Normalizer.normalize(board, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(60).ifEmpty { "tablero" }
    return "aediles-$slug-$date.$format"
}

/** Quita el fichero a medio escribir si la exportación falla (lo mejor posible). */
private suspend fun discardDocument(context: Context, uri: Uri) {
    withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) } }
}
