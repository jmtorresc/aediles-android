package com.jamonete.aediles.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Board
import com.jamonete.aediles.core.BoardTemplate
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.common.BackgroundPicker
import com.jamonete.aediles.ui.common.BoardImage
import com.jamonete.aediles.ui.common.ImageChoice
import com.jamonete.aediles.ui.common.LocalBackgroundImages
import com.jamonete.aediles.ui.common.Palette
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Marca del selector de fondo: el de la plantilla o el tablero de partida (lo pone el servidor). */
private const val KEEP_IMAGE = "image"

/**
 * Con qué empieza un tablero nuevo, como texto para guardarlo al girar la pantalla:
 * `blank`, `builtin:<clave>` (plantilla incluida) o `board:<id>` (plantilla propia o copia).
 */
internal object StartChoice {
    const val BLANK = "blank"
    fun builtin(key: String) = "builtin:$key"
    fun board(id: String) = "board:$id"
    fun builtinKey(choice: String): String? = choice.removePrefix("builtin:").takeIf { choice.startsWith("builtin:") }
    fun boardId(choice: String): String? = choice.removePrefix("board:").takeIf { choice.startsWith("board:") }
}

/**
 * Plantillas propias que se ofrecen en un espacio: las suyas y, si se parte de un tablero de
 * otro sitio (copiar o «Crear un tablero a partir de esta plantilla»), ese también, primero.
 */
internal fun offeredTemplates(workspaceTemplates: List<Board>, from: Board?): List<Board> =
    listOfNotNull(from) + workspaceTemplates.filter { it.id != from?.id }

/**
 * Tablero nuevo (docs/personalizacion.md#plantillas-incluidas): en blanco, con una de las
 * plantillas incluidas del servidor, con una plantilla propia del espacio o como copia de
 * [source]. Necesita conexión: sin ella solo se ofrece «En blanco» (y crearlo esperará a tenerla).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewBoardDialog(session: Session, source: String? = null, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val workspaces = remember { session.replica.sortedWorkspaces() }
    val from = remember { source?.let { session.replica.boards[it] } }
    val connection by session.connection.collectAsStateWithLifecycle()
    val online = connection == Session.Connection.Online
    var workspace by rememberSaveable { mutableStateOf(from?.workspaceId ?: workspaces.first().id) }
    val own = remember(workspace) { offeredTemplates(session.replica.templatesOf(workspace), from) }
    // Al copiar un tablero normal, el nombre propuesto es «X (copia)»
    val copyName = from?.takeIf { !it.isTemplate }?.let { resources.getString(R.string.board_copy_name, it.name) }
    var name by rememberSaveable { mutableStateOf(copyName ?: from?.name.orEmpty()) }
    // El último nombre que puso la elección: si nadie lo ha cambiado, la siguiente lo sustituye
    var autoName by rememberSaveable { mutableStateOf(name) }
    var choice by rememberSaveable { mutableStateOf(from?.let { StartChoice.board(it.id) } ?: StartChoice.BLANK) }
    var keepCards by rememberSaveable { mutableStateOf(true) }

    // Catálogo de plantillas incluidas y miniaturas de la galería, con conexión
    var catalog by remember { mutableStateOf<List<BoardTemplate>?>(null) }
    var thumbnails by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(online) {
        if (!online || catalog != null) return@LaunchedEffect
        loading = true
        try {
            coroutineScope {
                val templates = async { session.api.boardTemplates() }
                val gallery = async { runCatching { session.api.gallery() }.getOrDefault(emptyList()) }
                catalog = templates.await()
                thumbnails = gallery.await().associate { it.id to it.thumbnailUrl }
            }
        } catch (_: ApiException) {
            // Sin catálogo se puede seguir creando en blanco o con una plantilla propia
        } finally {
            loading = false
        }
    }

    val builtin = StartChoice.builtinKey(choice)?.let { key -> catalog?.firstOrNull { it.key == key } }
    val board = StartChoice.boardId(choice)?.let { id -> own.firstOrNull { it.id == id } }
    // La elección deja de valer si cambia el espacio (las plantillas propias son de cada uno)
    LaunchedEffect(workspace) {
        if (StartChoice.boardId(choice) != null && own.none { StartChoice.board(it.id) == choice }) choice = StartChoice.BLANK
    }

    fun pick(next: String, templateName: String?) {
        choice = next
        if (templateName != null && (name.isBlank() || name == autoName)) {
            name = templateName
            autoName = templateName
        }
    }

    // Fondo: el de la plantilla o del tablero de partida, salvo que se elija otro
    val sourceImage = board?.background?.image
    val keepsImage = builtin?.gallery != null || sourceImage != null
    val defaultBackground = when {
        keepsImage -> KEEP_IMAGE
        board != null -> board.background.value
        else -> "blue"
    }
    var background by rememberSaveable(choice) { mutableStateOf(defaultBackground) }
    val images = LocalBackgroundImages.current
    val boardPreview by produceState<File?>(null, board?.id, sourceImage) {
        value = if (board != null && sourceImage != null && images != null) images.file(board.id, sourceImage, thumbnail = true) else null
    }
    var busy by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_board)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = workspaces.firstOrNull { it.id == workspace }?.name.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.workspace)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        workspaces.forEach {
                            DropdownMenuItem(text = { Text(it.name) }, onClick = { workspace = it.id; expanded = false })
                        }
                    }
                }

                Heading(stringResource(R.string.start_with))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = StartChoice.BLANK) {
                        ChoiceTile(
                            title = stringResource(R.string.blank_board),
                            selected = choice == StartChoice.BLANK,
                            fill = SolidColor(MaterialTheme.colorScheme.surfaceContainerHighest),
                            onClick = { pick(StartChoice.BLANK, null) },
                        ) {
                            // Elegido, lo marca la señal de selección
                            if (choice != StartChoice.BLANK) Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (online) {
                        items(catalog.orEmpty(), key = { "t" + it.key }) { template ->
                            ChoiceTile(
                                title = template.name,
                                selected = builtin?.key == template.key,
                                fill = SolidColor(template.color?.let(Palette::hex) ?: MaterialTheme.colorScheme.surfaceContainerHighest),
                                onClick = { pick(StartChoice.builtin(template.key), template.name) },
                            ) {
                                thumbnails[template.gallery]?.let { url ->
                                    AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                                }
                            }
                        }
                    }
                }
                if (online && loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!online) {
                    Text(stringResource(R.string.templates_need_connection), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                builtin?.let { template ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        template.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        if (template.lists.isNotEmpty()) {
                            Text(
                                stringResource(R.string.template_lists, template.lists.joinToString(" · ")),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (template.customFields.isNotEmpty()) {
                            Text(
                                stringResource(R.string.template_fields, template.customFields.joinToString(" · ")),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (own.isNotEmpty() && online) {
                    Heading(stringResource(if (from != null && !from.isTemplate) R.string.from_your_boards else R.string.your_templates))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(own, key = { "b" + it.id }) { template ->
                            ChoiceTile(
                                title = template.name,
                                selected = board?.id == template.id,
                                fill = Palette.background(template.background),
                                onClick = { pick(StartChoice.board(template.id), if (template.isTemplate) template.name else copyName) },
                            ) { BoardImage(template, thumbnail = true) }
                        }
                    }
                    if (board != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(value = keepCards, role = Role.Switch) { keepCards = it }) {
                            Text(stringResource(R.string.also_copy_cards), modifier = Modifier.weight(1f))
                            Switch(checked = keepCards, onCheckedChange = null)
                        }
                    }
                }

                Heading(stringResource(R.string.background))
                BackgroundPicker(
                    selected = background,
                    image = when {
                        builtin?.gallery != null -> ImageChoice(thumbnails[builtin.gallery], selected = background == KEEP_IMAGE, busy = false) { background = KEEP_IMAGE }
                        sourceImage != null -> ImageChoice(boardPreview, selected = background == KEEP_IMAGE, busy = false) { background = KEEP_IMAGE }
                        else -> null
                    },
                ) { background = it }
                if (source == null) {
                    TextButton(onClick = { onDismiss(); actions.importBoard(workspace) }, modifier = Modifier.padding(top = 4.dp)) {
                        Text(stringResource(R.string.import_a_board_instead))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            // El fondo de la plantilla o del tablero de partida se conserva salvo que se elija otro
                            val bg = background.takeIf { it != KEEP_IMAGE && (choice == StartChoice.BLANK || it != defaultBackground) }
                            val created = session.api.createBoard(
                                workspace,
                                name.trim(),
                                bg,
                                source = board?.let { it.id to keepCards },
                                template = builtin?.key,
                            )
                            session.apply { upsert("board", created) }
                            onDismiss()
                            created["id"]?.toString()?.trim('"')?.let { id ->
                                // Con plantilla trae listas y tarjetas: se descarga ya para abrirlo completo
                                if (builtin != null || board != null) session.loadBoardInBackground(id)
                                actions.openBoard(id)
                            }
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

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

/** Una opción de «Empezar con»: miniatura (imagen o color) con su nombre debajo. */
@Composable
private fun ChoiceTile(title: String, selected: Boolean, fill: Brush, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .width(112.dp)
            .clip(shape)
            // Un solo elemento con su nombre y si está elegido (antes, el nombre y el estado iban en un
            // nodo aparte del pulsable y TalkBack no decía cuál estaba elegido)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .clearAndSetSemantics { contentDescription = title }
            .padding(2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .size(width = 108.dp, height = 64.dp)
                .clip(shape)
                .background(fill)
                .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            content()
            if (selected) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
        Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
