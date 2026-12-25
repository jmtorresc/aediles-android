package com.jamonete.aediles.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jamonete.aediles.BuildConfig
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.CustomField
import com.jamonete.aediles.core.Fields
import com.jamonete.aediles.core.Label
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.UserSummary
import com.jamonete.aediles.core.Versions
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.theme.isDark
import com.jamonete.aediles.ui.theme.success

/** Nombre visible de una etiqueta: el suyo o el de su color. */
@Composable
fun labelName(label: Label): String = label.name?.takeIf { it.isNotBlank() } ?: colorName(LocalResources.current, label.color)

/** Píldora de color de una etiqueta; sin nombre (y sin modo daltónicos), una barra compacta. */
@Composable
fun LabelChip(label: Label, showName: Boolean, modifier: Modifier = Modifier) {
    val named = !label.name.isNullOrBlank()
    val text = if (named || showName) {
        if (showName) "${Palette.pattern(label.color)} ${labelName(label)}" else labelName(label)
    } else ""
    val description = labelName(label)
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Palette.label(label.color))
            .then(if (text.isEmpty()) Modifier.size(width = 36.dp, height = 8.dp) else Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
            .semantics { contentDescription = description },
    ) {
        if (text.isNotEmpty()) {
            Text(text, color = Palette.onLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Avatar de una persona: su foto o sus iniciales sobre un color estable. */
@Composable
fun UserAvatar(user: UserSummary, modifier: Modifier = Modifier, size: Dp = 32.dp, decorative: Boolean = false) {
    // Primera y última palabra, como AdwAvatar en el escritorio
    val initials = user.name.split(Regex("\\s+")).filter { it.isNotEmpty() }
        .let { words -> if (words.size > 1) listOf(words.first(), words.last()) else words }
        .joinToString("") { it.take(1).uppercase() }.ifEmpty { "?" }
    Box(
        modifier.size(size).clip(CircleShape).background(Palette.avatar(user.id))
            .clearAndSetSemantics { if (!decorative) contentDescription = user.name },
        contentAlignment = Alignment.Center,
    ) {
        // Proporcional al círculo, que no crece con el tamaño del texto del sistema: si no, las
        // iniciales no caben con el texto grande
        val fontSize = with(LocalDensity.current) { (size * 0.4f).toSp() }
        Text(initials, color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1)
        if (user.avatarUrl != null) {
            AsyncImage(model = user.avatarUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * Avisos bajo la barra superior: que esta versión es demasiado antigua para el servidor (docs/
 * personalizacion.md#versiones-de-las-aplicaciones) y el discreto «Sin conexión · N cambios
 * pendientes».
 */
@Composable
fun StatusBanner(session: Session) {
    val config by session.configState.collectAsState()
    if (Versions.isOutdated(BuildConfig.VERSION_NAME, config?.minAppVersions?.get("android"))) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(12.dp))
                Text(stringResource(R.string.update_required), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            }
        }
    }
    OfflineNotice(session)
}

@Composable
private fun OfflineNotice(session: Session) {
    val connection by session.connection.collectAsState()
    val pending by session.pending.collectAsState()
    if (connection != Session.Connection.Offline) return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(12.dp))
            Text(
                if (pending == 0) stringResource(R.string.offline) else pluralStringResource(R.plurals.offline_pending, pending, pending),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = session::retryNow) { Text(stringResource(R.string.retry)) }
        }
    }
}

/** Estado vacío: icono, frase corta y la acción principal. */
@Composable
fun EmptyState(icon: ImageVector, title: String, description: String? = null, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        description?.let {
            Spacer(Modifier.size(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.let {
            Spacer(Modifier.size(24.dp))
            it()
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
    )
}

/** Confirmación de algo irreversible. */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Contexto común de las tarjetas de un tablero: etiquetas, miembros y modo daltónicos. */
data class TileContext(
    val labels: Map<String, Label> = emptyMap(),
    val members: Map<String, UserSummary> = emptyMap(),
    val showLabelNames: Boolean = false,
    val watches: Set<String> = emptySet(),
    /** Tarjetas con un recordatorio personal de quien mira (docs/personalizacion.md#recordatorios-personales). */
    val reminders: Set<String> = emptySet(),
    /** Campos personalizados del tablero (para los que se ven en el frontal). */
    val fields: List<CustomField> = emptyList(),
    /** Espejos del tablero: id de la espejo → su original (falta si no está disponible). */
    val mirrors: Map<String, MirrorSource> = emptyMap(),
    /** Tarjetas bloqueadas por otras sin terminar (docs/personalizacion.md#dependencias). */
    val blocked: Set<String> = emptySet(),
    /** Si las tarjetas enseñan su portada (ajuste `show_covers` del tablero). */
    val showCovers: Boolean = true,
)

/** Original de una tarjeta espejo, con el contexto de su tablero (docs/personalizacion.md). */
data class MirrorSource(val original: Card, val boardName: String?, val sameBoard: Boolean, val context: TileContext)

/** Espejos de unas tarjetas, con las etiquetas, miembros y campos del tablero de cada original. */
fun mirrorSources(replica: Replica, cards: Collection<Card>, base: TileContext): Map<String, MirrorSource> =
    cards.filter { it.mirrorOfId != null }.mapNotNull { mirror ->
        val original = replica.mirrorOriginal(mirror) ?: return@mapNotNull null
        val boardId = original.boardId ?: return@mapNotNull null
        val context = base.copy(
            labels = replica.labelsOf(boardId).associateBy { it.id },
            members = replica.membersOf(boardId).associate { it.user.id to it.user },
            fields = replica.fieldsOf(boardId),
            mirrors = emptyMap(),
        )
        mirror.id to MirrorSource(original, replica.boards[boardId]?.name, boardId == mirror.boardId, context)
    }.toMap()

@Composable
private fun Badge(icon: ImageVector, text: String?, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, background: Color = Color.Transparent) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).background(background).padding(horizontal = if (background == Color.Transparent) 0.dp else 6.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        text?.let {
            Spacer(Modifier.size(3.dp))
            Text(it, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

/**
 * Tarjeta en una lista o en la bandeja: portada, etiquetas, título e insignias. Su resumen
 * para lectores de pantalla reúne todo en una frase.
 */
@Composable
fun CardTile(card: Card, context: TileContext, modifier: Modifier = Modifier, selected: Boolean = false) {
    if (card.mirrorOfId == null) return CardTileBody(card, context, null, modifier, selected)
    val res = LocalResources.current
    val source = context.mirrors[card.id] ?: return UnavailableTile(modifier)
    val note = if (source.sameBoard) res.getString(R.string.mirror_card) else res.getString(R.string.mirror_of, source.boardName.orEmpty())
    CardTileBody(source.original, source.context, note, modifier, selected)
}

/**
 * Tarjeta con la portada de imagen de fondo (`size: full`), como en Trello: la imagen llena la
 * tarjeta y el título va abajo sobre un velo oscuro, en blanco, para leerse sobre cualquier imagen.
 */
@Composable
private fun FullCoverTile(card: Card) {
    Box(Modifier.fillMaxWidth().height(140.dp)) {
        CoverImageFill(card)
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f)),
            ),
        )
        Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (card.isCompleted) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
            }
            Text(card.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 3)
        }
    }
}

/** Espejo cuya original no está disponible: borrada, archivada o sin acceso. */
@Composable
private fun UnavailableTile(modifier: Modifier) {
    val text = stringResource(R.string.mirror_unavailable)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.run { if (isDark) surfaceContainerHighest else surfaceContainerLowest },
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = text },
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Link, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardTileBody(card: Card, context: TileContext, mirrorNote: String?, modifier: Modifier, selected: Boolean) {
    val res = LocalResources.current
    val decimal = com.jamonete.aediles.ui.card.decimalSeparator()
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val front = Fields.frontFields(card, context.fields).map { (field, value) ->
        Triple(field, com.jamonete.aediles.ui.card.fieldValueText(field, value, decimal, locale), Fields.optionColor(field, value))
    }
    val labels = card.labelIds.mapNotNull { context.labels[it] }
    val members = card.memberIds.mapNotNull { context.members[it] }
    val state = dueState(card)
    val summary = buildList {
        add(card.title)
        if (card.isTemplate) add(res.getString(R.string.template))
        mirrorNote?.let(::add)
        if (labels.isNotEmpty()) add(res.getString(R.string.tile_labels, labels.joinToString { it.name?.takeIf(String::isNotBlank) ?: colorName(res, it.color) }))
        if (card.isCompleted) add(res.getString(R.string.completed))
        if (card.id in context.blocked) add(res.getString(R.string.blocked))
        when (state) {
            DueState.Overdue -> add(res.getString(R.string.tile_overdue, dueLabel(card.dueAt)))
            DueState.Soon -> add(res.getString(R.string.tile_due_soon, dueLabel(card.dueAt)))
            null -> Unit
            else -> add(res.getString(R.string.tile_due, dueLabel(card.dueAt)))
        }
        if (card.id in context.reminders) add(res.getString(R.string.tile_reminder))
        if (card.id in context.watches) add(res.getString(R.string.tile_watching))
        if (card.badges.comments > 0) add(res.getQuantityString(R.plurals.comments, card.badges.comments, card.badges.comments))
        if (card.badges.checklistItems > 0) {
            add(res.getQuantityString(R.plurals.tile_checklist, card.badges.checklistItems, card.badges.checklistItemsChecked, card.badges.checklistItems))
        }
        if (card.badges.attachments > 0) add(res.getQuantityString(R.plurals.attachments, card.badges.attachments, card.badges.attachments))
        if (members.isNotEmpty()) add(res.getString(R.string.tile_members, members.joinToString { it.name }))
        front.forEach { (field, text, _) -> add(if (field.type == "checkbox") text else "${field.name}: $text") }
    }.joinToString(". ")

    Surface(
        shape = RoundedCornerShape(12.dp),
        // Más clara que la lista en ambos temas: blanca en claro, la más alta en oscuro
        color = MaterialTheme.colorScheme.run { if (isDark) surfaceContainerHighest else surfaceContainerLowest },
        shadowElevation = 1.dp,
        // La abierta en el panel lateral (tableta) y las plantillas se distinguen con un borde de acento
        border = when {
            selected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            card.isTemplate -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
            else -> null
        },
        modifier = modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = summary
            if (selected) this.selected = true
        },
    ) {
        // Portada (docs/personalizacion.md#portadas-con-imagen): un color, que se ve siempre, o una
        // imagen encima del título o de fondo de toda la tarjeta, si el tablero las enseña (como en
        // la web y el escritorio, «Mostrar portadas» solo esconde las imágenes)
        val imageCover = context.showCovers && card.coverAttachmentId != null
        if (imageCover && card.coverSize == "full") {
            FullCoverTile(card)
            return@Surface
        }
        Column {
            card.coverColor?.let {
                Box(Modifier.fillMaxWidth().height(8.dp).background(Palette.label(it)))
            }
            if (imageCover) CoverImageBand(card)
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (card.isTemplate) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.ContentCopy, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.template), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (labels.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        labels.forEach { LabelChip(it, context.showLabelNames) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (card.isCompleted) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.success, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                    }
                    Text(
                        card.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (card.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (front.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        front.forEach { (field, text, color) ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = color?.let(Palette::label) ?: MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (color != null) Palette.onLabel else MaterialTheme.colorScheme.onSurfaceVariant,
                            ) {
                                Text(
                                    if (field.type == "checkbox") "✓ $text" else "${field.name}: $text",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                val blocked = card.id in context.blocked
                val hasBadges = state != null || card.hasDescription || card.badges.comments > 0 || card.badges.attachments > 0 ||
                    card.badges.checklistItems > 0 || members.isNotEmpty() || card.id in context.watches || blocked ||
                    card.id in context.reminders
                if (hasBadges) {
                    // Salta de línea si no cabe (texto grande, columnas estrechas) en vez de cortarse
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (blocked) Badge(Icons.Outlined.Lock, stringResource(R.string.blocked), MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
                        if (state != null) {
                            val (fg, bg) = when (state) {
                                DueState.Done -> Color.White to Color(0xFF2E7D32)
                                DueState.Overdue -> MaterialTheme.colorScheme.onError to MaterialTheme.colorScheme.error
                                DueState.Soon -> Color.Black to Color(0xFFF2C94C)
                                DueState.Later -> MaterialTheme.colorScheme.onSurfaceVariant to Color.Transparent
                            }
                            Badge(Icons.Outlined.Schedule, dueLabel(card.dueAt), fg, bg)
                        }
                        if (card.id in context.reminders) Badge(Icons.Outlined.Alarm, null)
                        if (card.id in context.watches) Badge(Icons.Outlined.Visibility, null)
                        if (card.hasDescription) Badge(Icons.AutoMirrored.Outlined.Notes, null)
                        if (card.badges.comments > 0) Badge(Icons.AutoMirrored.Outlined.Comment, card.badges.comments.toString())
                        if (card.badges.attachments > 0) Badge(Icons.Outlined.AttachFile, card.badges.attachments.toString())
                        if (card.badges.checklistItems > 0) {
                            val done = card.badges.checklistItemsChecked == card.badges.checklistItems
                            Badge(
                                Icons.Outlined.CheckBox,
                                "${card.badges.checklistItemsChecked}/${card.badges.checklistItems}",
                                if (done) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                if (done) Color(0xFF2E7D32) else Color.Transparent,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                            members.take(4).forEach { UserAvatar(it, size = 24.dp) }
                        }
                    }
                }
                mirrorNote?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Link, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Ancho de lectura de las listas en pantallas anchas: centradas y como mucho [max]. */
fun Modifier.readableWidth(max: Dp = 840.dp): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/** Contenido centrado con ancho máximo (pantallas anchas). */
@Composable
fun Centered(maxWidth: Dp = 720.dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxWidth()) { content() }
    }
}
