package com.jamonete.aediles.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/* Entidades del contrato de la API (Api/openapi/v1.json). */

@Serializable
data class UserSummary(
    val id: String,
    val name: String = "",
    val username: String = "",
    val avatarUrl: String? = null,
)

@Serializable
data class Me(
    val id: String,
    val name: String = "",
    val username: String = "",
    val email: String = "",
    val emailVerified: Boolean = false,
    val bio: String? = null,
    val avatarUrl: String? = null,
    val locale: String = "",
    val timezone: String = "",
    val theme: String = "system",
    val colorblindMode: Boolean = false,
    val emailNotifications: String = "periodic",
    val twoFactorEnabled: Boolean = false,
    /** Búsquedas guardadas de la cuenta (docs/busqueda.md#búsquedas-guardadas). */
    val savedSearches: List<SavedSearch> = emptyList(),
    /**
     * Si ha aceptado los términos de uso vigentes (docs/moderacion.md). `null`: no se sabe (un
     * servidor anterior, o una cuenta guardada antes de que existieran), y entonces no se piden.
     */
    val termsAccepted: Boolean? = null,
    /** Cuentas que ha bloqueado: sus comentarios se muestran plegados. */
    val blockedUserIds: List<String> = emptyList(),
) {
    fun summary() = UserSummary(id, name, username, avatarUrl)
}

/** Búsqueda guardada: nombre y consulta, con un id que elige el cliente. */
@Serializable
data class SavedSearch(val id: String, val name: String, val query: String)

@Serializable
data class Workspace(
    val id: String,
    val name: String,
    val slug: String = "",
    val description: String? = null,
    val visibility: String = "",
    val myRole: String? = null,
    val version: Long = 0,
)

/**
 * Fondo del tablero (docs/personalizacion.md#fondos-de-tablero): una clave de la paleta, un color
 * `#rrggbb` o una imagen propia, que se descarga por su nombre ([value]) y tiene [color] de tono medio.
 */
@Serializable
data class Background(val type: String = "color", val value: String = "blue", val color: String? = null) {
    /** Nombre de la imagen, si el fondo es una imagen válida. */
    val image: String? get() = value.takeIf { type == "image" && IMAGE_NAME.matches(it) }

    companion object {
        /** Los nombres de imagen los genera el servidor: 32 hexadecimales. */
        val IMAGE_NAME = Regex("[0-9a-f]{32}")
    }
}

@Serializable
data class Board(
    val id: String,
    val workspaceId: String,
    val name: String,
    val description: String? = null,
    val visibility: String = "",
    val background: Background = Background(),
    val isTemplate: Boolean = false,
    val closedAt: String? = null,
    val myRole: String? = null,
    val starred: Boolean = false,
    /** Ajustes del tablero (solo los que usa la aplicación). */
    val settings: BoardSettings = BoardSettings(),
    val version: Long = 0,
) {
    /** Puede editar el contenido (administrador o miembro; no observador). */
    val canEdit: Boolean get() = myRole == "admin" || myRole == "member"
    val isAdmin: Boolean get() = myRole == "admin"
    /** Puede comentar: quien edita y, si el tablero lo permite, quien observa. */
    val canComment: Boolean get() = canEdit || (myRole == "observer" && settings.observersCanComment)
}

/**
 * Ajustes de un tablero: si las tarjetas enseñan su portada (`show_covers`), si sus miembros
 * pueden invitar y si quienes observan pueden comentar. Se cambian por REST (con conexión).
 */
@Serializable
data class BoardSettings(
    val showCovers: Boolean = true,
    val membersCanInvite: Boolean = true,
    val observersCanComment: Boolean = true,
)

@Serializable
data class BoardList(
    val id: String,
    val boardId: String,
    val name: String,
    val position: String,
    val archivedAt: String? = null,
    /** Límite de tarjetas (WIP, docs/personalizacion.md): solo avisa, no impide añadir más. */
    val cardLimit: Int? = null,
    val version: Long = 0,
)

@Serializable
data class Badges(
    val comments: Int = 0,
    val attachments: Int = 0,
    val checklistItems: Int = 0,
    val checklistItemsChecked: Int = 0,
)

@Serializable
data class Card(
    val id: String,
    val boardId: String? = null,
    /** Número corto en su tablero (#42); null en la bandeja o mientras no lo asigna el servidor. */
    val number: Int? = null,
    val listId: String? = null,
    val inbox: Boolean = false,
    val title: String,
    val description: String? = null,
    val descriptionVersion: Long = 0,
    val position: String,
    val startAt: String? = null,
    val dueAt: String? = null,
    val dueReminderMinutes: Long? = null,
    val recurrence: JsonElement? = null,
    val completedAt: String? = null,
    val cover: JsonElement? = null,
    val isTemplate: Boolean = false,
    val mirrorOfId: String? = null,
    val archivedAt: String? = null,
    val createdBy: String? = null,
    val labelIds: List<String> = emptyList(),
    val memberIds: List<String> = emptyList(),
    val badges: Badges = Badges(),
    /** Valores de los campos personalizados del tablero (docs/personalizacion.md). */
    val customFields: List<FieldValue> = emptyList(),
    /** Tarjetas que la bloquean (docs/personalizacion.md#dependencias), sin títulos. */
    val blockedBy: List<BlockerRef> = emptyList(),
    /** Tarjetas que esta bloquea. */
    val blocks: List<String> = emptyList(),
    val version: Long = 0,
    val createdAt: String? = null,
) {
    val isCompleted: Boolean get() = completedAt != null
    fun fieldValue(fieldId: String): JsonElement? = customFields.firstOrNull { it.fieldId == fieldId }?.value
    val hasDescription: Boolean get() = !description.isNullOrBlank()

    /** Color de portada (`cover.color`), si lo tiene. */
    val coverColor: String?
        get() = (cover as? JsonObject)?.get("color")?.jsonPrimitive?.contentOrNull

    /**
     * Imagen adjunta que hace de portada (`cover.attachment_id`, docs/personalizacion.md#portadas-con-imagen),
     * si es un identificador válido.
     */
    val coverAttachmentId: String?
        get() = (cover as? JsonObject)?.get("attachment_id")?.jsonPrimitive?.contentOrNull?.takeIf { UUID_PATTERN.matches(it) }

    /** Tamaño de la portada: `normal` (encima del título) o `full` (toda la tarjeta). */
    val coverSize: String
        get() = (cover as? JsonObject)?.get("size")?.jsonPrimitive?.contentOrNull?.takeIf { it == "full" } ?: "normal"
}

/** Identificador UUID (en minúsculas o mayúsculas), para no usar en rutas lo que no lo sea. */
val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

/** Tarjeta que bloquea a otra: su id y si ya no cuenta (completada o archivada). */
@Serializable
data class BlockerRef(val id: String, val done: Boolean = false)

/** Valor de un campo en una tarjeta: texto, número, fecha ISO, `true` o el id de una opción. */
@Serializable
data class FieldValue(val fieldId: String, val value: JsonElement)

@Serializable
data class FieldOption(val id: String, val name: String, val color: String? = null)

/** Campo personalizado de un tablero (docs/personalizacion.md). */
@Serializable
data class CustomField(
    val id: String,
    val boardId: String,
    val name: String,
    /** `text`, `number`, `date`, `checkbox` o `list`. */
    val type: String,
    val options: List<FieldOption> = emptyList(),
    val showOnFront: Boolean = false,
    val position: String,
    /** Solo en los de número: se suma en la cabecera de cada lista y en las estadísticas. */
    val sumInLists: Boolean = false,
    /** Unidad que acompaña a la suma («h», «€»…), si la tiene. */
    val unit: String? = null,
    val version: Long = 0,
)

@Serializable
data class Label(
    val id: String,
    val boardId: String,
    val name: String? = null,
    val color: String,
    val position: String,
    val version: Long = 0,
)

@Serializable
data class Checklist(
    val id: String,
    val cardId: String,
    val title: String,
    val position: String,
    val version: Long = 0,
)

@Serializable
data class ChecklistItem(
    val id: String,
    val checklistId: String,
    val text: String,
    val checked: Boolean = false,
    val checkedAt: String? = null,
    val dueAt: String? = null,
    val assigneeId: String? = null,
    val position: String,
    val version: Long = 0,
)

@Serializable
data class Reaction(val emoji: String, val count: Int = 0, val userIds: List<String> = emptyList())

@Serializable
data class Comment(
    val id: String,
    val cardId: String,
    val user: UserSummary? = null,
    val body: String,
    val editedAt: String? = null,
    val reactions: List<Reaction> = emptyList(),
    /** Comentario al que responde (la raíz de su hilo: solo hay un nivel), o null. */
    val parentId: String? = null,
    /** Fijado arriba de la tarjeta (como mucho uno por tarjeta) y quién lo fijó. */
    val pinnedAt: String? = null,
    val pinnedBy: String? = null,
    val version: Long = 0,
    val createdAt: String? = null,
)

/** Recordatorio personal de una tarjeta (docs/personalizacion.md#recordatorios-personales): solo de quien lo pone. */
@Serializable
data class CardReminder(val cardId: String, val remindAt: String)

/** Versión anterior de la descripción de una tarjeta (docs/personalizacion.md#historial-de-la-descripción). */
@Serializable
data class DescriptionVersion(
    val id: String,
    val description: String? = null,
    /** Quién la escribió; null en el texto que había antes de empezar a guardar versiones. */
    val user: NamedRef? = null,
    val createdAt: String? = null,
)

@Serializable
data class Attachment(
    val id: String,
    val cardId: String,
    val userId: String? = null,
    val type: String,
    val name: String,
    val url: String? = null,
    val mime: String? = null,
    val size: Long? = null,
    val downloadUrl: String? = null,
    val thumbnailUrl: String? = null,
    val version: Long = 0,
    val createdAt: String? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class NamedRef(val id: String, @JsonNames("title") val name: String = "")

@Serializable
data class AppNotification(
    val id: String,
    val type: String,
    val actor: UserSummary? = null,
    val board: NamedRef? = null,
    val card: NamedRef? = null,
    /** Solo en las invitaciones. */
    val invitation: InvitationRef? = null,
    /** Solo en los comunicados del servidor (`server.announcement`): trae ya su texto. */
    val announcement: Announcement? = null,
    val excerpt: String? = null,
    val dueAt: String? = null,
    /** Comentario del aviso (menciones, comentarios y respuestas). */
    val commentId: String? = null,
    val readAt: String? = null,
    val createdAt: String? = null,
) {
    /** Tipo con guion bajo (`card.mention` → `card_mention`), como lo usan los textos. */
    val kind: String get() = type.replace('.', '_')

    /** Lo que se lee debajo del título: el comunicado entero o el principio del comentario. */
    val body: String? get() = (announcement?.message ?: excerpt)?.takeIf { it.isNotBlank() }
}

/** Comunicado de quien administra el servidor. */
@Serializable
data class Announcement(val title: String, val message: String = "")

@Serializable
data class BoardMember(val boardId: String, val user: UserSummary, val role: String, val joinedAt: String? = null)

@Serializable
data class WorkspaceMember(val workspaceId: String, val user: UserSummary, val role: String, val joinedAt: String? = null)

@Serializable
data class Star(val boardId: String, val position: String)

@Serializable
data class Device(
    val id: String,
    val name: String? = null,
    val platform: String? = null,
    val lastSeenAt: String? = null,
    val createdAt: String? = null,
    val current: Boolean = false,
)

// ---- Automatizaciones (docs/automatizaciones.md) ----

@Serializable
data class ActivityAutomation(val id: String, val name: String? = null)

/** Resumen de una regla ya traducido por la API. */
@Serializable
data class AutomationSummary(
    val trigger: String = "",
    val conditions: List<String> = emptyList(),
    val actions: List<String> = emptyList(),
)

@Serializable
data class AutomationRunCard(val id: String, val title: String)

/** Una ejecución del registro de una regla. */
@Serializable
data class AutomationRun(
    val id: String,
    val card: AutomationRunCard? = null,
    /** `running`, `done`, `failed` o `throttled`. */
    val status: String,
    val error: String? = null,
    val startedAt: String? = null,
)

/** Regla de un tablero. Aquí solo se muestra, se activa o se borra; se edita en la web. */
@Serializable
data class Automation(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val trigger: JsonObject = JsonObject(emptyMap()),
    val summary: AutomationSummary = AutomationSummary(),
    val lastRun: AutomationRun? = null,
    val createdBy: UserSummary? = null,
) {
    private fun triggerField(key: String) = trigger[key]?.jsonPrimitive?.contentOrNull

    /** Botón (docs/automatizaciones.md#botones): `card`, `board` o null si no es un botón. */
    val buttonScope: String?
        get() = if (triggerField("type") == "button") triggerField("scope") ?: "card" else null
    val isCardButton: Boolean get() = enabled && buttonScope == "card"
    val isBoardButton: Boolean get() = enabled && buttonScope == "board"
}

// ---- Importación de tableros: Trello, Aediles o CSV (docs/importacion.md) ----

@Serializable
data class ImportMember(
    val id: String,
    val name: String = "",
    val username: String = "",
    val suggestedUserId: String? = null,
)

/** Resumen del fichero (Trello, Aediles o CSV), para confirmar antes de importar. */
@Serializable
data class ImportPreview(
    val name: String = "",
    val lists: Int = 0,
    val cards: Int = 0,
    val archivedCards: Int = 0,
    val checklists: Int = 0,
    val comments: Int = 0,
    val attachments: Int = 0,
    val labels: Int = 0,
    val customFields: Int = 0,
    val members: List<ImportMember> = emptyList(),
)

/** Informe de una importación terminada. */
@Serializable
data class ImportResult(
    val boardId: String,
    val lists: Int = 0,
    val cards: Int = 0,
    val checklists: Int = 0,
    val comments: Int = 0,
    val attachments: Int = 0,
    val labels: Int = 0,
    val customFields: Int = 0,
    /** Solo en la exportación de Aediles: las tarjetas que esperan a otras. */
    val dependencies: Int = 0,
    val warnings: List<String> = emptyList(),
)

@Serializable
data class ImportJob(
    val id: String,
    /** `pending`, `queued`, `running`, `done` o `failed`. */
    val status: String,
    /** Formato que detectó el servidor por el contenido: [ImportSource]. */
    val source: String? = null,
    val preview: ImportPreview? = null,
    val result: ImportResult? = null,
    val error: String? = null,
) {
    val isRunning: Boolean get() = status == "queued" || status == "running"
}

@Serializable
data class Activity(
    val id: String,
    val type: String,
    val user: UserSummary? = null,
    /** Regla que lo hizo, si no fue una persona (docs/automatizaciones.md). */
    val automation: ActivityAutomation? = null,
    val data: JsonObject = JsonObject(emptyMap()),
    val createdAt: String? = null,
) {
    /** Tipo con guion bajo (`card.mention` → `card_mention`), como lo usan los textos. */
    val kind: String get() = type.replace('.', '_')
}

// ---- Protocolo de sincronización (docs/sincronizacion.md) ----------------------------

@Serializable
data class Scope(val type: String, val id: String)

/** Elemento de `/sync` y del evento de tiempo real `change`. */
@Serializable
data class ChangeItem(
    val seq: Long = 0,
    val scope: Scope,
    val entity: String,
    val id: String,
    val op: String,
    val data: JsonObject? = null,
    val partial: Boolean = false,
)

@Serializable
data class Delta(val changes: List<ChangeItem> = emptyList(), val cursor: Long, val hasMore: Boolean = false)

@Serializable
data class InboxData(
    val cards: List<JsonObject> = emptyList(),
    val checklists: List<JsonObject> = emptyList(),
    val checklistItems: List<JsonObject> = emptyList(),
)

@Serializable
data class Bootstrap(
    val cursor: Long,
    val me: JsonObject,
    val workspaces: List<JsonObject> = emptyList(),
    val workspaceMembers: List<JsonObject> = emptyList(),
    val boards: List<JsonObject> = emptyList(),
    val boardStars: List<Star> = emptyList(),
    val cardWatches: List<String> = emptyList(),
    /** Recordatorios personales pendientes de la cuenta. */
    val cardReminders: List<CardReminder> = emptyList(),
    val inbox: InboxData = InboxData(),
)

@Serializable
data class BoardBootstrap(
    val board: JsonObject,
    /** Usuario y rol en el mismo nivel. */
    val members: List<JsonObject> = emptyList(),
    val lists: List<JsonObject> = emptyList(),
    val labels: List<JsonObject> = emptyList(),
    val customFields: List<JsonObject> = emptyList(),
    val cards: List<JsonObject> = emptyList(),
    val checklists: List<JsonObject> = emptyList(),
    val checklistItems: List<JsonObject> = emptyList(),
)

/** Operación tal como se envía a `POST /sync/ops`. */
@Serializable
data class WireOp(
    val opId: String,
    val type: String,
    val entityId: String? = null,
    val data: JsonObject,
    val clientTs: String,
)

@Serializable
data class OpError(val code: String = "", val message: String = "")

@Serializable
data class OpResult(
    val opId: String,
    val status: String,
    val entity: JsonObject? = null,
    val error: OpError? = null,
    val conflict: Boolean = false,
)

@Serializable
data class OpsResponse(val results: List<OpResult> = emptyList(), val cursor: Long = 0)

// ---- Configuración pública del servidor (`GET /api/v1/config`) -------------------------

@Serializable
data class RealtimeConfig(val key: String, val host: String, val port: Int, val scheme: String)

@Serializable
data class OAuthClients(val desktop: String? = null, val android: String? = null)

@Serializable
data class ServerConfig(
    val apiVersion: String? = null,
    val realtime: RealtimeConfig,
    val oauthClients: OAuthClients = OAuthClients(),
    val accountUrl: String? = null,
    val registerUrl: String? = null,
    /** La aplicación web, para lo que aquí no se hace (editar automatizaciones). */
    val webUrl: String? = null,
    /** Quién puede crear una cuenta: `open`, `invitation` o `closed` (sin página de alta). */
    val registration: String? = null,
    /** Versión del servidor y la mínima de cada aplicación que admite (docs/personalizacion.md). */
    val serverVersion: String? = null,
    val minAppVersions: Map<String, String> = emptyMap(),
    /**
     * Términos de uso y política de privacidad del servidor (páginas públicas) y la versión
     * vigente de los términos. Un servidor anterior no los trae: ni se piden ni se enlazan.
     */
    val termsUrl: String? = null,
    val privacyUrl: String? = null,
    val termsVersion: String? = null,
) {
    val registrationClosed: Boolean get() = registration == "closed"
}

/** Tablero borrado que la cuenta puede restaurar (docs/personalizacion.md#papelera-de-tableros). */
@Serializable
data class DeletedBoard(
    val id: String,
    val workspaceId: String,
    val name: String,
    val background: Background = Background(),
    val deletedAt: String? = null,
    /** Cuándo se borra del todo. */
    val purgeAt: String? = null,
)

/** Quien ve un tablero ahora (docs/sincronizacion.md#presencia). */
@Serializable
data class PresenceViewer(
    val userId: String,
    val name: String = "",
    val avatarUrl: String? = null,
    val cardId: String? = null,
    /** `title`, `description` o null. */
    val editing: String? = null,
    val seenAt: String? = null,
) {
    fun summary() = UserSummary(userId, name, "", avatarUrl)
}

/** Formatos que reconoce la importación (docs/importacion.md). */
object ImportSource {
    const val TRELLO = "trello_json"
    const val AEDILES = "aediles_json"
    const val CSV = "csv"
}

// ---- Plantillas de tablero incluidas (docs/personalizacion.md#plantillas-incluidas) ----

@Serializable
data class TemplateLabel(val name: String? = null, val color: String = "")

/** Una plantilla del catálogo del servidor, en el idioma de la cuenta (`GET /board-templates`). */
@Serializable
data class BoardTemplate(
    val key: String,
    val name: String,
    val description: String? = null,
    /** Ilustración de la galería de fondos que estrena el tablero, con su tono medio. */
    val gallery: String? = null,
    val color: String? = null,
    val lists: List<String> = emptyList(),
    val labels: List<TemplateLabel> = emptyList(),
    val customFields: List<String> = emptyList(),
    val cards: Int = 0,
)

/** Ilustración de la galería de fondos (docs/personalizacion.md#galería-de-fondos). */
@Serializable
data class GalleryBackground(
    val id: String,
    val name: String,
    val color: String,
    val imageUrl: String,
    val thumbnailUrl: String,
)

// ---- Estadísticas del tablero (docs/personalizacion.md#estadísticas) ----

@Serializable
data class StatsTotals(
    val open: Int = 0,
    val completed: Int = 0,
    val archived: Int = 0,
    val overdue: Int = 0,
    val dueWeek: Int = 0,
    val noDue: Int = 0,
    val blocked: Int = 0,
)

@Serializable
data class StatsList(
    val id: String,
    val name: String,
    val open: Int = 0,
    val completed: Int = 0,
    val overdue: Int = 0,
    /** Días que llevan de media en la lista las abiertas; null si no hay. */
    val avgDaysInList: Double? = null,
)

@Serializable
data class StatsLabel(val id: String, val name: String? = null, val color: String, val count: Int = 0)

@Serializable
data class StatsMember(val id: String, val name: String = "", val count: Int = 0)

@Serializable
data class StatsWeek(val week: String, val created: Int = 0, val completed: Int = 0)

/** Total de un campo sumado en una lista o para una persona. */
@Serializable
data class SumEntry(val id: String, val total: Double = 0.0)

/** Suma de un campo de número marcado «Sumar en las listas», sobre las tarjetas sin archivar. */
@Serializable
data class StatsSum(
    val id: String,
    val name: String = "",
    val unit: String? = null,
    val total: Double = 0.0,
    val lists: List<SumEntry> = emptyList(),
    val members: List<SumEntry> = emptyList(),
)

@Serializable
data class BoardStats(
    val generatedAt: String? = null,
    val totals: StatsTotals = StatsTotals(),
    val lists: List<StatsList> = emptyList(),
    val labels: List<StatsLabel> = emptyList(),
    val members: List<StatsMember> = emptyList(),
    val weekly: List<StatsWeek> = emptyList(),
    val sums: List<StatsSum> = emptyList(),
)

/**
 * Tarjeta borrada de un tablero, en su papelera (docs/personalizacion.md#papelera-de-tarjetas):
 * vuelve a su lista si sigue abierta ([listOpen]) o, si no, a la primera abierta.
 */
@Serializable
data class DeletedCard(
    val id: String,
    val number: Int? = null,
    val title: String = "",
    val listId: String? = null,
    val listName: String? = null,
    val listOpen: Boolean = true,
    val deletedAt: String? = null,
    val deletedBy: NamedRef? = null,
    /** Cuándo se borra del todo. */
    val purgeAt: String? = null,
    val canRestore: Boolean = false,
)

/** Una página de la papelera y el cursor de la siguiente (null si no hay más). */
data class DeletedCardsPage(val cards: List<DeletedCard>, val nextCursor: String?)

