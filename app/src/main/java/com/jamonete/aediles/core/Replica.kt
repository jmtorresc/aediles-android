package com.jamonete.aediles.core

import java.time.Instant
import java.util.UUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Réplica local de lo que el usuario puede ver y cola de operaciones pendientes
 * (docs/sincronizacion.md). Misma lógica que la web y el escritorio, persistida en Room
 * para trabajar sin conexión:
 *
 * - Cada entidad se aplica solo si su `version` es más reciente que la local.
 * - Cada acción del usuario se aplica al momento (optimista) y se encola; si el servidor la
 *   rechaza, se vuelve a su estado (o se deshace la creación).
 * - Mientras una entidad tiene operaciones pendientes, los cambios que llegan del servidor
 *   para ella se aplazan: aplicarlos pisaría la edición local.
 *
 * Vive en el hilo principal; la red la gestiona [com.jamonete.aediles.data.Session].
 */
class Replica(private val store: ReplicaStore = ReplicaStore.None) {

    /** Lo que ha cambiado desde la última consulta, para refrescar solo lo necesario. */
    data class Changes(
        var structure: Boolean = false,
        val boards: MutableSet<String> = mutableSetOf(),
        val cards: MutableSet<String> = mutableSetOf(),
        val comments: MutableSet<String> = mutableSetOf(),
        var inbox: Boolean = false,
        var notifications: Boolean = false,
        var queue: Boolean = false,
        val purged: MutableSet<String> = mutableSetOf(),
        /** Han cambiado los recordatorios personales (se ven en las tarjetas de los tableros). */
        var reminders: Boolean = false,
    ) {
        val isEmpty: Boolean
            get() = !structure && boards.isEmpty() && cards.isEmpty() && comments.isEmpty() && !inbox &&
                !notifications && !queue && purged.isEmpty() && !reminders
    }

    sealed interface Notice {
        /** El servidor rechazó un cambio y se ha deshecho; el mensaje viene traducido de la API. */
        data class Rejected(val message: String?) : Notice
        /** Otra persona editó la descripción a la vez. */
        data object Conflict : Notice
    }

    sealed interface Followup {
        data object Sync : Followup
        data class LoadBoard(val boardId: String) : Followup
    }

    /** Destino de una tarjeta: una lista o la bandeja de entrada propia. */
    sealed interface Place {
        data class InList(val listId: String) : Place
        data object Inbox : Place
    }

    @Serializable
    data class PendingOp(
        val opId: String,
        val type: String,
        val entityId: String? = null,
        val data: JsonObject,
        val entity: String,
        val target: String,
        val before: JsonObject? = null,
        val clientTs: String,
        val attempts: Int = 0,
    ) {
        fun wire() = WireOp(opId, type, entityId, data, clientTs)
    }

    var me: Me? = null; private set
    var cursor: Long = 0; private set
    val workspaces = mutableMapOf<String, Workspace>()
    val workspaceMembers = mutableMapOf<String, WorkspaceMember>()
    val boards = mutableMapOf<String, Board>()
    val boardMembers = mutableMapOf<String, BoardMember>()
    val stars = mutableMapOf<String, Star>()
    val lists = mutableMapOf<String, BoardList>()
    val cards = mutableMapOf<String, Card>()
    val labels = mutableMapOf<String, Label>()
    val customFields = mutableMapOf<String, CustomField>()
    val checklists = mutableMapOf<String, Checklist>()
    val items = mutableMapOf<String, ChecklistItem>()
    val watches = mutableSetOf<String>()
    /** Recordatorios personales: tarjeta → cuándo avisar (ISO 8601). */
    val reminders = mutableMapOf<String, String>()
    val comments = mutableMapOf<String, MutableMap<String, Comment>>()
    val notifications = mutableMapOf<String, AppNotification>()
    val loadedBoards = mutableSetOf<String>()
    private val queue = ArrayDeque<PendingOp>()
    private val deferred = mutableMapOf<Pair<String, String>, ChangeItem>()
    /** Preferencias de vista de este dispositivo (filtro de cada tablero, listas plegadas). */
    private val view = mutableMapOf<String, String>()
    private var changes = Changes()

    fun takeChanges(): Changes = changes.also { changes = Changes() }

    // ---- Carga desde Room --------------------------------------------------------------

    fun load(entities: List<Triple<String, String, String>>, ops: List<String>, meta: Map<String, String>) {
        cursor = meta["cursor"]?.toLongOrNull() ?: 0
        me = meta["me"]?.let { runCatching { AppJson.decodeFromString(Me.serializer(), it) }.getOrNull() }
        savedSearchesPending = meta["saved_searches_pending"] != null
        meta[READS_PENDING]?.split(',')?.filterTo(pendingReads) { it.isNotEmpty() }
        meta.forEach { (key, value) -> if (key.startsWith(VIEW_PREFIX)) view[key.removePrefix(VIEW_PREFIX)] = value }
        for ((kind, id, data) in entities) {
            runCatching { loadEntity(kind, id, data) }
        }
        for (op in ops) runCatching { queue.addLast(AppJson.decodeFromString(PendingOp.serializer(), op)) }
    }

    private fun loadEntity(kind: String, id: String, data: String) {
        when (kind) {
            "workspace" -> workspaces[id] = AppJson.decodeFromString(Workspace.serializer(), data)
            "workspace_member" -> workspaceMembers[id] = AppJson.decodeFromString(WorkspaceMember.serializer(), data)
            "board" -> boards[id] = AppJson.decodeFromString(Board.serializer(), data)
            "board_member" -> boardMembers[id] = AppJson.decodeFromString(BoardMember.serializer(), data)
            "star" -> stars[id] = AppJson.decodeFromString(Star.serializer(), data)
            "list" -> lists[id] = AppJson.decodeFromString(BoardList.serializer(), data)
            "card" -> cards[id] = AppJson.decodeFromString(Card.serializer(), data)
            "label" -> labels[id] = AppJson.decodeFromString(Label.serializer(), data)
            "custom_field" -> customFields[id] = AppJson.decodeFromString(CustomField.serializer(), data)
            "checklist" -> checklists[id] = AppJson.decodeFromString(Checklist.serializer(), data)
            "checklist_item" -> items[id] = AppJson.decodeFromString(ChecklistItem.serializer(), data)
            "watch" -> watches += id
            "reminder" -> reminders[id] = data
            "loaded_board" -> loadedBoards += id
            "notification" -> notifications[id] = AppJson.decodeFromString(AppNotification.serializer(), data)
            "comment" -> {
                val comment = AppJson.decodeFromString(Comment.serializer(), data)
                comments.getOrPut(comment.cardId) { mutableMapOf() }[id] = comment
            }
        }
    }

    // ---- Cuenta -----------------------------------------------------------------------

    /** Olvida todo: réplica, cola y cursor (cerrar sesión o cambiar de cuenta). */
    fun reset() {
        store.clear()
        me = null
        savedSearchesPending = false
        cursor = 0
        listOf(workspaces, workspaceMembers, boards, boardMembers, stars, lists, cards, labels, customFields, checklists, items, comments, notifications)
            .forEach { it.clear() }
        watches.clear()
        reminders.clear()
        loadedBoards.clear()
        view.clear()
        pendingReads.clear()
        dismissing.clear()
        queue.clear()
        deferred.clear()
        changes = Changes(structure = true, inbox = true, notifications = true, queue = true)
    }

    /**
     * Preferencia de vista de este dispositivo ([key] como `filter:<tablero>` o `collapsed:<lista>`).
     * Va con la réplica: se guarda en Room y se olvida al cerrar sesión.
     */
    fun viewPref(key: String): String? = view[key]

    fun setViewPref(key: String, value: String?) {
        if (value.isNullOrEmpty()) view.remove(key) else view[key] = value
        store.setMeta(VIEW_PREFIX + key, value?.takeIf { it.isNotEmpty() })
    }

    fun setCursor(value: Long) {
        cursor = value
        store.setMeta("cursor", value.toString())
    }

    fun setMe(value: Me) {
        // Búsquedas guardadas sin conexión que aún no ha recibido el servidor: mandan las locales
        val kept = if (savedSearchesPending) value.copy(savedSearches = me?.savedSearches ?: value.savedSearches) else value
        me = kept
        store.setMeta("me", AppJson.encodeToString(Me.serializer(), kept))
        changes.structure = true
    }

    /**
     * Búsquedas guardadas cambiadas aquí y aún sin enviar (docs/busqueda.md): se conservan aunque
     * llegue la cuenta del servidor, hasta que [savedSearchesSent] confirme que se guardaron.
     */
    var savedSearchesPending: Boolean = false
        private set

    fun setSavedSearches(value: List<SavedSearch>) {
        val current = me ?: return
        savedSearchesPending = true
        store.setMeta("saved_searches_pending", "1")
        me = current.copy(savedSearches = value)
        store.setMeta("me", AppJson.encodeToString(Me.serializer(), me!!))
        changes.structure = true
    }

    /** El servidor ya tiene las búsquedas guardadas: [value] es la cuenta que devolvió. */
    fun savedSearchesSent(value: Me, sent: List<SavedSearch>) {
        // Si entretanto se cambiaron otra vez, siguen pendientes
        if (me?.savedSearches == sent) {
            savedSearchesPending = false
            store.setMeta("saved_searches_pending", null)
        }
        setMe(value)
    }

    // ---- Lecturas ------------------------------------------------------------------------

    fun sortedWorkspaces(): List<Workspace> = workspaces.values.sortedBy { it.name.lowercase() }

    /**
     * Tableros abiertos de un espacio, sin las plantillas: van aparte, en su sección
     * (docs/personalizacion.md#plantillas-de-tablero).
     */
    fun boardsOf(workspaceId: String): List<Board> = allBoardsOf(workspaceId).filter { !it.isTemplate }

    /** Plantillas de tablero abiertas de un espacio, por nombre. */
    fun templatesOf(workspaceId: String): List<Board> = allBoardsOf(workspaceId).filter { it.isTemplate }

    /** Todos los tableros abiertos de un espacio, también las plantillas (los que se borran con él). */
    fun allBoardsOf(workspaceId: String): List<Board> =
        boards.values.filter { it.workspaceId == workspaceId && it.closedAt == null }.sortedBy { it.name.lowercase() }

    fun starredBoards(): List<Board> = stars.values.sortedBy { it.position }
        .mapNotNull { boards[it.boardId] }.filter { it.closedAt == null }

    fun listsOf(boardId: String): List<BoardList> = lists.values
        .filter { it.boardId == boardId && it.archivedAt == null }
        .sortedWith { a, b -> FractionalIndex.compare(a.position, a.id, b.position, b.id) }

    fun cardsOfList(listId: String): List<Card> = cards.values
        .filter { it.listId == listId && it.archivedAt == null }
        .sortedWith { a, b -> FractionalIndex.compare(a.position, a.id, b.position, b.id) }

    fun inboxCards(): List<Card> = cards.values.filter { it.inbox && it.archivedAt == null }
        .sortedWith { a, b -> FractionalIndex.compare(a.position, a.id, b.position, b.id) }

    /** Campos personalizados de un tablero, en su orden. */
    fun fieldsOf(boardId: String): List<CustomField> = customFields.values.filter { it.boardId == boardId }
        .sortedWith { a, b -> FractionalIndex.compare(a.position, a.id, b.position, b.id) }

    /** Plantillas de tablero que el usuario puede usar (abiertas), por nombre. */
    fun boardTemplates(): List<Board> = boards.values.filter { it.isTemplate && it.closedAt == null }.sortedBy { it.name.lowercase() }

    /**
     * Original de una tarjeta espejo si está disponible: en la réplica (con acceso), en un
     * tablero y sin archivar (docs/personalizacion.md#tarjetas-espejo).
     */
    fun mirrorOriginal(card: Card): Card? =
        card.mirrorOfId?.let { cards[it] }?.takeIf { it.boardId != null && it.archivedAt == null }

    // ---- Dependencias (docs/personalizacion.md#dependencias) ----

    /**
     * Si alguna de las que la bloquean sigue pendiente. Las que están en la réplica se miran ahí
     * (así cuenta al momento lo hecho sin conexión); las demás, con lo que dijo el servidor.
     */
    fun isBlocked(card: Card): Boolean = card.blockedBy.any { !blockerDone(it) }

    /** Si una dependencia ya no cuenta: completada, archivada o que ya no existe en la réplica. */
    fun blockerDone(ref: BlockerRef): Boolean {
        val blocker = cards[ref.id] ?: return ref.done
        return blocker.isCompleted || blocker.archivedAt != null
    }

    /** Si [cardId] depende, directa o indirectamente, de [blockerId] (en lo que se ve). */
    fun dependsOn(cardId: String, blockerId: String): Boolean {
        val seen = mutableSetOf<String>()
        val pending = ArrayDeque(listOf(cardId))
        while (pending.isNotEmpty() && seen.size < 1000) {
            val id = pending.removeFirst()
            if (!seen.add(id)) continue
            for (ref in cards[id]?.blockedBy.orEmpty()) {
                if (ref.id == blockerId) return true
                pending.addLast(ref.id)
            }
        }
        return false
    }

    /** Motivo por el que [blockerId] no puede bloquear a [cardId], o null si puede. */
    fun blockProblem(cardId: String, blockerId: String): BlockProblem? {
        val card = cards[cardId] ?: return BlockProblem.NotFound
        val blocker = cards[blockerId] ?: return BlockProblem.NotFound
        return when {
            card.boardId == null || blocker.boardId == null || blocker.id == card.id || blocker.mirrorOfId != null -> BlockProblem.Invalid
            card.blockedBy.any { it.id == blockerId } -> BlockProblem.Already
            card.blockedBy.size >= MAX_BLOCKERS -> BlockProblem.TooMany
            dependsOn(blockerId, cardId) -> BlockProblem.Cycle
            else -> null
        }
    }

    enum class BlockProblem { NotFound, Invalid, Already, TooMany, Cycle }

    /** Tableros abiertos de todos los espacios, sin plantillas, por nombre. */
    fun openBoards(): List<Board> =
        boards.values.filter { it.closedAt == null && !it.isTemplate }.sortedBy { it.name.lowercase() }

    /**
     * Tarjetas que se pueden elegir para bloquear a [card], de cualquier tablero abierto o solo de
     * [boardId]: primero las de su tablero y, en cada uno, las que siguen sin completar. Un número
     * (`#42`) es el de una tarjeta del tablero elegido o, sin elegir, del suyo.
     */
    fun blockerCandidates(card: Card, query: String, boardId: String? = null): List<Card> {
        val normal = SearchQuery.normalize(query)
        val number = Regex("^#?(\\d+)$").find(query.trim())?.groupValues?.get(1)?.toIntOrNull()
        return cards.values.asSequence()
            .filter { it.id != card.id && it.boardId != null && it.archivedAt == null && it.mirrorOfId == null && !it.isTemplate }
            .filter { boardId == null || it.boardId == boardId }
            .filter { boards[it.boardId]?.closedAt == null }
            .filter { other -> card.blockedBy.none { it.id == other.id } }
            .filter {
                normal.isEmpty() || (number != null && it.number == number && it.boardId == (boardId ?: card.boardId)) ||
                    normal in SearchQuery.normalize(it.title)
            }
            .sortedWith(compareBy({ it.boardId != card.boardId }, { it.isCompleted }, { it.title.lowercase() }))
            .toList()
    }

    fun labelsOf(boardId: String): List<Label> = labels.values.filter { it.boardId == boardId }
        .sortedWith { a, b -> FractionalIndex.compare(a.position, a.id, b.position, b.id) }

    fun membersOf(boardId: String): List<BoardMember> =
        boardMembers.values.filter { it.boardId == boardId }.sortedBy { it.user.name.lowercase() }

    fun checklistsOf(cardId: String): List<Checklist> = checklists.values.filter { it.cardId == cardId }
        .sortedWith { a, b -> FractionalIndex.compare(a.position, a.id, b.position, b.id) }

    fun itemsOf(checklistId: String): List<ChecklistItem> = items.values.filter { it.checklistId == checklistId }
        .sortedWith { a, b -> FractionalIndex.compare(a.position, a.id, b.position, b.id) }

    /** Comentarios del más reciente al más antiguo (`null` si no se han descargado). */
    fun commentsOf(cardId: String): List<Comment>? =
        comments[cardId]?.values?.sortedWith(compareByDescending<Comment> { it.createdAt }.thenByDescending { it.id })

    fun notificationsSorted(): List<AppNotification> = notifications.values.sortedByDescending { it.createdAt }

    fun unreadCount(): Int = notifications.values.count { it.readAt == null }

    fun userById(id: String): UserSummary? {
        me?.takeIf { it.id == id }?.let { return it.summary() }
        return boardMembers.values.firstOrNull { it.user.id == id }?.user
            ?: workspaceMembers.values.firstOrNull { it.user.id == id }?.user
    }

    fun isWatching(cardId: String) = cardId in watches

    /** Recordatorio personal pendiente de una tarjeta (ISO 8601), o null. */
    fun reminderOf(cardId: String): String? = reminders[cardId]

    /** Comentario de una tarjeta cualquiera de la caché. */
    fun comment(commentId: String): Comment? = comments.values.firstNotNullOfOrNull { it[commentId] }

    val pendingCount: Int get() = queue.size

    /** Tableros abiertos aún sin descargar (para tenerlos disponibles sin conexión). */
    fun boardsToLoad(): List<String> =
        boards.values.filter { it.closedAt == null && it.id !in loadedBoards }.map { it.id }.sorted()

    // ---- Aplicación de entidades ---------------------------------------------------------

    private fun <T> putIn(
        map: MutableMap<String, T>,
        serializer: KSerializer<T>,
        kind: String,
        data: JsonObject,
        force: Boolean,
        version: (T) -> Long,
    ): Pair<T?, T>? {
        val id = data["id"]?.jsonPrimitive?.contentOrNull ?: return null
        var merged = data
        val current = map[id]
        if (current != null) {
            val incoming = data["version"]?.jsonPrimitive?.longOrNull ?: 0
            if (!force && version(current) > incoming) return null
            // Los campos propios de quien mira no llegan en la difusión: se conservan los locales
            val local = AppJson.encodeToJsonElement(serializer, current).jsonObject
            val missing = VIEWER_FIELDS.filter { (data[it] == null || data[it] is JsonNull) && local[it] != null }
            if (missing.isNotEmpty()) merged = JsonObject(data + missing.associateWith { local.getValue(it) })
        }
        val value = runCatching { AppJson.decodeFromJsonElement(serializer, merged) }.getOrNull() ?: return null
        store.put(kind, id, AppJson.encodeToString(serializer, value))
        val previous = map.put(id, value)
        return previous to value
    }

    /** Aplica una entidad recibida del servidor (si es más reciente que la local). */
    fun upsert(entity: String, data: JsonObject, force: Boolean = false) {
        when (entity) {
            "workspace" -> putIn(workspaces, Workspace.serializer(), "workspace", data, force) { it.version }
                ?.let { changes.structure = true }
            "board" -> putIn(boards, Board.serializer(), "board", data, force) { it.version }?.let { (_, board) ->
                changes.structure = true
                changes.boards += board.id
            }
            "list" -> putIn(lists, BoardList.serializer(), "list", data, force) { it.version }?.let { (previous, list) ->
                previous?.let { changes.boards += it.boardId }
                changes.boards += list.boardId
            }
            "card" -> putIn(cards, Card.serializer(), "card", data, force) { it.version }?.let { (previous, card) ->
                for (c in listOfNotNull(previous, card)) {
                    c.boardId?.let { changes.boards += it }
                    if (c.inbox) changes.inbox = true
                }
                changes.cards += card.id
            }
            "label" -> putIn(labels, Label.serializer(), "label", data, force) { it.version }
                ?.let { (_, label) -> changes.boards += label.boardId }
            "custom_field" -> putIn(customFields, CustomField.serializer(), "custom_field", data, force) { it.version }
                ?.let { (_, field) -> changes.boards += field.boardId }
            "checklist" -> putIn(checklists, Checklist.serializer(), "checklist", data, force) { it.version }
                ?.let { (_, checklist) -> changes.cards += checklist.cardId }
            "checklist_item" -> putIn(items, ChecklistItem.serializer(), "checklist_item", data, force) { it.version }
                ?.let { (_, item) -> checklists[item.checklistId]?.let { changes.cards += it.cardId } }
            "comment" -> {
                val cardId = data["card_id"]?.jsonPrimitive?.contentOrNull ?: return
                // Solo si los comentarios de esa tarjeta están en caché
                val byCard = comments[cardId] ?: return
                putIn(byCard, Comment.serializer(), "comment", data, force) { it.version }?.let { changes.comments += cardId }
            }
            "notification" -> putIn(notifications, AppNotification.serializer(), "notification", data, true) { 0 }
                ?.let { changes.notifications = true }
            "board_member" -> runCatching { AppJson.decodeFromJsonElement(BoardMember.serializer(), data) }.getOrNull()?.let {
                val key = "${it.boardId}|${it.user.id}"
                store.put("board_member", key, AppJson.encodeToString(BoardMember.serializer(), it))
                boardMembers[key] = it
                changes.boards += it.boardId
            }
            "workspace_member" -> runCatching { AppJson.decodeFromJsonElement(WorkspaceMember.serializer(), data) }.getOrNull()?.let {
                val key = "${it.workspaceId}|${it.user.id}"
                store.put("workspace_member", key, AppJson.encodeToString(WorkspaceMember.serializer(), it))
                workspaceMembers[key] = it
                changes.structure = true
            }
            "board_star" -> runCatching { AppJson.decodeFromJsonElement(Star.serializer(), data) }.getOrNull()?.let {
                store.put("star", it.boardId, AppJson.encodeToString(Star.serializer(), it))
                setStarred(it.boardId, true)
                stars[it.boardId] = it
                changes.structure = true
            }
            "card_watch" -> data["card_id"]?.jsonPrimitive?.contentOrNull?.let {
                store.put("watch", it, "true")
                watches += it
                changes.cards += it
            }
            "card_reminder" -> {
                val cardId = data["card_id"]?.jsonPrimitive?.contentOrNull ?: return
                val at = data["remind_at"]?.jsonPrimitive?.contentOrNull ?: return
                store.put("reminder", cardId, at)
                reminders[cardId] = at
                changes.cards += cardId
                changes.reminders = true
            }
        }
    }

    private fun setStarred(boardId: String, starred: Boolean) {
        val board = boards[boardId] ?: return
        val updated = board.copy(starred = starred)
        boards[boardId] = updated
        store.put("board", boardId, AppJson.encodeToString(Board.serializer(), updated))
    }

    /** Quita una entidad borrada en el servidor (o fuera del alcance del usuario). */
    fun remove(entity: String, id: String, scopeId: String? = null) {
        when (entity) {
            "workspace" -> workspaces.remove(id)?.let { store.delete("workspace", id); changes.structure = true }
            "board" -> boards.remove(id)?.let { store.delete("board", id); changes.structure = true; changes.boards += id }
            "list" -> lists.remove(id)?.let { store.delete("list", id); changes.boards += it.boardId }
            "card" -> cards.remove(id)?.let {
                store.delete("card", id)
                it.boardId?.let { b -> changes.boards += b }
                if (it.inbox) changes.inbox = true
                changes.cards += id
            }
            "label" -> labels.remove(id)?.let { store.delete("label", id); changes.boards += it.boardId }
            "custom_field" -> customFields.remove(id)?.let { store.delete("custom_field", id); changes.boards += it.boardId }
            "checklist" -> checklists.remove(id)?.let { store.delete("checklist", id); changes.cards += it.cardId }
            "checklist_item" -> items.remove(id)?.let {
                store.delete("checklist_item", id)
                checklists[it.checklistId]?.let { c -> changes.cards += c.cardId }
            }
            "comment" -> for ((cardId, byCard) in comments) {
                if (byCard.remove(id) != null) {
                    store.delete("comment", id)
                    changes.comments += cardId
                }
            }
            "notification" -> notifications.remove(id)?.let { store.delete("notification", id); changes.notifications = true }
            "board_member" -> scopeId?.let { boardId ->
                val key = "$boardId|$id"
                if (boardMembers.remove(key) != null) { store.delete("board_member", key); changes.boards += boardId }
            }
            "workspace_member" -> scopeId?.let { workspaceId ->
                val key = "$workspaceId|$id"
                if (workspaceMembers.remove(key) != null) { store.delete("workspace_member", key); changes.structure = true }
            }
            "board_star" -> {
                if (stars.remove(id) != null) store.delete("star", id)
                setStarred(id, false)
                changes.structure = true
            }
            "card_watch" -> if (watches.remove(id)) { store.delete("watch", id); changes.cards += id }
            "card_reminder" -> if (reminders.remove(id) != null) {
                store.delete("reminder", id)
                changes.cards += id
                changes.reminders = true
            }
        }
    }

    /** Pérdida de acceso a un tablero: se borran sus datos locales y sus operaciones pendientes. */
    fun purgeBoard(boardId: String) {
        val cardIds = cards.values.filter { it.boardId == boardId }.map { it.id }.toSet()
        val checklistIds = checklists.values.filter { it.cardId in cardIds }.map { it.id }.toSet()
        val itemIds = items.values.filter { it.checklistId in checklistIds }.map { it.id }
        val listIds = lists.values.filter { it.boardId == boardId }.map { it.id }
        val labelIds = labels.values.filter { it.boardId == boardId }.map { it.id }
        val fieldIds = customFields.values.filter { it.boardId == boardId }.map { it.id }
        val memberKeys = boardMembers.filterValues { it.boardId == boardId }.keys.toList()
        val targets = cardIds + checklistIds + itemIds + listIds + labelIds + fieldIds + boardId
        val dropped = queue.filter { it.target in targets }.map { it.opId }

        store.batch {
            itemIds.forEach { items.remove(it); store.delete("checklist_item", it) }
            checklistIds.forEach { checklists.remove(it); store.delete("checklist", it) }
            cardIds.forEach { id ->
                cards.remove(id); store.delete("card", id)
                comments.remove(id)?.keys?.forEach { store.delete("comment", it) }
                watches.remove(id); store.delete("watch", id)
                if (reminders.remove(id) != null) store.delete("reminder", id)
            }
            listIds.forEach { lists.remove(it); store.delete("list", it) }
            labelIds.forEach { labels.remove(it); store.delete("label", it) }
            fieldIds.forEach { customFields.remove(it); store.delete("custom_field", it) }
            memberKeys.forEach { boardMembers.remove(it); store.delete("board_member", it) }
            stars.remove(boardId); store.delete("star", boardId)
            boards.remove(boardId); store.delete("board", boardId)
            loadedBoards.remove(boardId); store.delete("loaded_board", boardId)
            dropped.forEach(::dropOp)
        }
        changes.structure = true
        changes.purged += boardId
        changes.boards += boardId
    }

    fun purgeWorkspace(workspaceId: String) {
        boards.values.filter { it.workspaceId == workspaceId }.map { it.id }.forEach(::purgeBoard)
        workspaceMembers.filterValues { it.workspaceId == workspaceId }.keys.toList().forEach {
            workspaceMembers.remove(it); store.delete("workspace_member", it)
        }
        workspaces.remove(workspaceId)
        store.delete("workspace", workspaceId)
        changes.structure = true
    }

    /** Aplica un cambio de `/sync` o del tiempo real. */
    fun applyChange(item: ChangeItem): List<Followup> {
        when (item.op) {
            "purge" -> {
                when (item.entity) {
                    "board" -> purgeBoard(item.id)
                    "workspace" -> purgeWorkspace(item.id)
                }
                return emptyList()
            }
            "delete" -> {
                remove(item.entity, item.id, item.scope.id)
                return emptyList()
            }
        }
        if (defer(item)) return emptyList()
        val data = item.data ?: return listOf(Followup.Sync)
        upsert(item.entity, data)
        // Acceso nuevo a un tablero: se descarga su contenido
        if (item.entity == "board" && item.scope.type == "user" && item.id !in loadedBoards) {
            return listOf(Followup.LoadBoard(item.id))
        }
        return emptyList()
    }

    // ---- Arranque y descargas --------------------------------------------------------------

    /** Arranque completo (`/sync/bootstrap`): sustituye la réplica salvo la cola pendiente. */
    fun applyBootstrap(data: Bootstrap) {
        store.batch {
            store.deleteKinds(
                listOf(
                    "workspace", "workspace_member", "board", "board_member", "star", "list", "card", "label",
                    "custom_field", "checklist", "checklist_item", "watch", "reminder", "comment", "loaded_board",
                ),
            )
            listOf(workspaces, workspaceMembers, boards, boardMembers, stars, lists, cards, labels, customFields, checklists, items, comments)
                .forEach { it.clear() }
            watches.clear()
            reminders.clear()
            loadedBoards.clear()
            runCatching { AppJson.decodeFromJsonElement(Me.serializer(), data.me) }.getOrNull()?.let(::setMe)
            data.workspaces.forEach { upsert("workspace", it, true) }
            data.workspaceMembers.forEach { upsert("workspace_member", it, true) }
            data.boards.forEach { upsert("board", it, true) }
            data.boardStars.forEach { upsert("board_star", AppJson.encodeToJsonElement(Star.serializer(), it).jsonObject, true) }
            data.cardWatches.forEach { upsert("card_watch", buildJsonObject { put("card_id", it) }, true) }
            data.cardReminders.forEach { upsert("card_reminder", buildJsonObject { put("card_id", it.cardId); put("remind_at", it.remindAt) }, true) }
            data.inbox.cards.forEach { upsert("card", it, true) }
            data.inbox.checklists.forEach { upsert("checklist", it, true) }
            data.inbox.checklistItems.forEach { upsert("checklist_item", it, true) }
            setCursor(data.cursor)
        }
        changes = Changes(structure = true, inbox = true, notifications = true, queue = true)
    }

    /** Contenido de un tablero: sustituye el local, salvo lo que tiene operaciones pendientes. */
    fun applyBoard(data: BoardBootstrap) {
        val boardId = data.board["id"]?.jsonPrimitive?.contentOrNull ?: return
        fun ids(values: List<JsonObject>) = values.mapNotNull { it["id"]?.jsonPrimitive?.contentOrNull }.toSet()
        val (listIds, labelIds, cardIds) = Triple(ids(data.lists), ids(data.labels), ids(data.cards))
        val pending = queue.map { it.target }.toSet()
        val staleLists = lists.values.filter { it.boardId == boardId && it.id !in listIds && it.id !in pending }.map { it.id }
        val staleLabels = labels.values.filter { it.boardId == boardId && it.id !in labelIds && it.id !in pending }.map { it.id }
        val fieldIds = ids(data.customFields)
        val staleFields = customFields.values.filter { it.boardId == boardId && it.id !in fieldIds && it.id !in pending }.map { it.id }
        val staleCards = cards.values.filter { it.boardId == boardId && it.id !in cardIds && it.id !in pending }.map { it.id }
        val staleMembers = boardMembers.filterValues { it.boardId == boardId }.keys.toList()

        store.batch {
            staleCards.forEach { remove("card", it) }
            staleLists.forEach { remove("list", it) }
            staleLabels.forEach { remove("label", it) }
            staleFields.forEach { remove("custom_field", it) }
            staleMembers.forEach { boardMembers.remove(it); store.delete("board_member", it) }
            upsert("board", data.board, true)
            for (member in data.members) {
                val user = runCatching { AppJson.decodeFromJsonElement(UserSummary.serializer(), member) }.getOrNull() ?: continue
                upsert(
                    "board_member",
                    buildJsonObject {
                        put("board_id", boardId)
                        put("user", AppJson.encodeToJsonElement(UserSummary.serializer(), user))
                        put("role", member["role"] ?: JsonPrimitive("member"))
                        put("joined_at", member["joined_at"] ?: JsonNull)
                    },
                    true,
                )
            }
            for ((entity, values) in listOf(
                "list" to data.lists, "label" to data.labels, "custom_field" to data.customFields, "card" to data.cards,
                "checklist" to data.checklists, "checklist_item" to data.checklistItems,
            )) {
                for (value in values) {
                    val id = value["id"]?.jsonPrimitive?.contentOrNull ?: continue
                    if (!isPending(entity, id)) upsert(entity, value)
                }
            }
            loadedBoards += boardId
            store.put("loaded_board", boardId, "true")
        }
        changes.boards += boardId
        changes.structure = true
    }

    /** Comentarios descargados de una tarjeta (sustituyen la caché, salvo los pendientes). */
    fun setComments(cardId: String, values: List<JsonObject>) {
        val previous = comments.remove(cardId) ?: mutableMapOf()
        val byCard = mutableMapOf<String, Comment>()
        for ((id, comment) in previous) {
            if (isPending("comment", id)) byCard[id] = comment else store.delete("comment", id)
        }
        for (value in values) {
            val comment = runCatching { AppJson.decodeFromJsonElement(Comment.serializer(), value) }.getOrNull() ?: continue
            if (comment.id in byCard) continue
            store.put("comment", comment.id, AppJson.encodeToString(Comment.serializer(), comment))
            byCard[comment.id] = comment
        }
        comments[cardId] = byCard
        changes.comments += cardId
    }

    fun setNotifications(values: List<JsonObject>) {
        store.batch {
            notifications.keys.forEach { store.delete("notification", it) }
            notifications.clear()
            values.forEach { upsert("notification", it, true) }
            // Los leídos aquí que el servidor aún no sabe siguen leídos
            pendingReads.forEach { setRead(it, now()) }
            // Los que se están descartando no vuelven con una lista pedida antes de que el servidor los borre
            dismissing.forEach { id -> notifications.remove(id)?.let { store.delete("notification", id) } }
        }
        changes.notifications = true
    }

    /**
     * Avisos marcados como leídos aquí que el servidor aún no sabe (sin conexión): se guardan para
     * reenviarlos y para que no vuelvan como no leídos con la siguiente lista del servidor.
     */
    val pendingReads = mutableSetOf<String>()

    private fun savePendingReads() = store.setMeta(READS_PENDING, pendingReads.joinToString(",").ifEmpty { null })

    private fun setRead(id: String, stamp: String) {
        val n = notifications[id]?.takeIf { it.readAt == null } ?: return
        val updated = n.copy(readAt = stamp)
        notifications[id] = updated
        store.put("notification", id, AppJson.encodeToString(AppNotification.serializer(), updated))
    }

    /**
     * Marca como leídos un aviso o todos (`null`) y los deja pendientes de decírselo al servidor
     * (la petición la hace quien llama, que confirma con [readsSent]). Devuelve cuáles.
     */
    fun markRead(id: String?): List<String> {
        val stamp = now()
        val ids = if (id != null) listOf(id) else notifications.values.filter { it.readAt == null }.map { it.id }
        ids.forEach { setRead(it, stamp) }
        pendingReads += ids
        savePendingReads()
        changes.notifications = true
        return ids
    }

    /** El servidor ya sabe que esos avisos están leídos (o ya no existen). */
    fun readsSent(ids: Collection<String>) {
        if (pendingReads.removeAll(ids.toSet())) savePendingReads()
    }

    /** Avisos descartados aquí cuya petición al servidor aún no ha terminado. */
    private val dismissing = mutableSetOf<String>()

    /**
     * Quita un aviso o todos (`null`) al descartarlos, antes de que el servidor conteste (la
     * petición la hace quien llama, que termina con [dismissalSent] o [restoreNotifications]).
     * Devuelve los que ha quitado, para poder devolverlos si la petición falla.
     */
    fun dismissNotifications(id: String?): List<AppNotification> {
        val removed = if (id != null) listOfNotNull(notifications[id]) else notifications.values.toList()
        if (removed.isEmpty()) return removed
        store.batch {
            removed.forEach {
                notifications.remove(it.id)
                store.delete("notification", it.id)
            }
        }
        dismissing += removed.map { it.id }
        changes.notifications = true
        return removed
    }

    /** El servidor ya ha borrado esos avisos (o ya no existían): tampoco queda nada que marcar como leído. */
    fun dismissalSent(ids: Collection<String>) {
        dismissing -= ids.toSet()
        readsSent(ids)
    }

    /** Devuelve los avisos que no se han podido descartar. */
    fun restoreNotifications(items: List<AppNotification>) {
        dismissing -= items.map { it.id }.toSet()
        val missing = items.filter { it.id !in notifications }
        if (missing.isEmpty()) return
        store.batch {
            missing.forEach {
                notifications[it.id] = it
                store.put("notification", it.id, AppJson.encodeToString(AppNotification.serializer(), it))
            }
        }
        changes.notifications = true
    }

    // ---- Cola de operaciones -----------------------------------------------------------------

    private fun isPending(entity: String, id: String) = queue.any { it.entity == entity && it.target == id }

    /** Aplaza un cambio del servidor si la entidad tiene operaciones pendientes. */
    private fun defer(item: ChangeItem): Boolean {
        if (item.op != "upsert" || item.data == null || !isPending(item.entity, item.id)) return false
        val key = item.entity to item.id
        fun version(i: ChangeItem) = i.data?.get("version")?.jsonPrimitive?.longOrNull ?: 0
        val previous = deferred[key]
        if (previous == null || version(item) >= version(previous)) deferred[key] = item
        return true
    }

    private fun releaseDeferred(entity: String, id: String) {
        if (isPending(entity, id)) return
        deferred.remove(entity to id)?.let { applyChange(it) }
    }

    private fun snapshot(entity: String, id: String): JsonObject? {
        val element: JsonElement = when (entity) {
            "board" -> AppJson.encodeToJsonElement(Board.serializer(), boards[id] ?: return null)
            "list" -> AppJson.encodeToJsonElement(BoardList.serializer(), lists[id] ?: return null)
            "card" -> AppJson.encodeToJsonElement(Card.serializer(), cards[id] ?: return null)
            "label" -> AppJson.encodeToJsonElement(Label.serializer(), labels[id] ?: return null)
            "custom_field" -> AppJson.encodeToJsonElement(CustomField.serializer(), customFields[id] ?: return null)
            "checklist" -> AppJson.encodeToJsonElement(Checklist.serializer(), checklists[id] ?: return null)
            "checklist_item" -> AppJson.encodeToJsonElement(ChecklistItem.serializer(), items[id] ?: return null)
            "comment" -> AppJson.encodeToJsonElement(
                Comment.serializer(), comments.values.firstNotNullOfOrNull { it[id] } ?: return null,
            )
            "card_reminder" -> buildJsonObject { put("card_id", id); put("remind_at", reminders[id] ?: return null) }
            else -> return null
        }
        return element.jsonObject
    }

    /** Encola una operación tras aplicar su efecto local ([optimistic]). */
    private fun run(
        type: String,
        entityId: String?,
        data: JsonObject,
        target: String,
        entity: String = type.substringBefore('.'),
        optimistic: () -> Unit,
    ) {
        val before = snapshot(entity, target)
        optimistic()
        val op = PendingOp(newId(), type, entityId, data, entity, target, before, now())
        store.pushOp(op.opId, AppJson.encodeToString(PendingOp.serializer(), op))
        queue.addLast(op)
        changes.queue = true
    }

    private fun dropOp(opId: String) {
        queue.removeAll { it.opId == opId }
        store.removeOp(opId)
        changes.queue = true
    }

    /** Siguiente lote para `/sync/ops` (vacío si no hay nada pendiente). */
    fun nextBatch(): List<WireOp> = queue.take(BATCH_SIZE).map { it.wire() }

    /** Procesa la respuesta de `/sync/ops` para el lote enviado. */
    fun settle(sent: List<WireOp>, results: List<OpResult>): List<Notice> {
        val byId = results.associateBy { it.opId }.toMutableMap()
        val notices = mutableListOf<Notice>()
        for (wire in sent) {
            val index = queue.indexOfFirst { it.opId == wire.opId }
            if (index < 0) continue
            val op = queue.removeAt(index)
            store.removeOp(op.opId)
            changes.queue = true
            val result = byId.remove(op.opId)
            when {
                result != null && (result.status == "applied" || result.status == "duplicate") -> {
                    // Si quedan más operaciones sobre la misma entidad, su respuesta traerá un estado más nuevo.
                    // Al convertir un elemento, lo que vuelve es la tarjeta nueva
                    if (op.type == "checklist_item.convert") {
                        result.entity?.takeIf { "list_id" in it }?.let { upsert("card", it) }
                    } else if (result.entity != null && !isPending(op.entity, op.target)) {
                        upsert(op.entity, result.entity)
                    }
                    if (result.conflict) notices += Notice.Conflict
                    releaseDeferred(op.entity, op.target)
                }
                result != null && (result.status == "rejected" || op.attempts + 1 >= MAX_ATTEMPTS) -> {
                    revert(op, result.entity)
                    notices += Notice.Rejected(result.error?.message?.takeIf { it.isNotBlank() })
                    releaseDeferred(op.entity, op.target)
                }
                result == null && op.attempts + 1 >= MAX_ATTEMPTS -> {
                    revert(op, null)
                    notices += Notice.Rejected(null)
                }
                else -> {
                    // Error del servidor al procesarla (o sin respuesta): se reintenta más tarde
                    val retried = op.copy(attempts = op.attempts + 1)
                    store.pushOp(retried.opId, AppJson.encodeToString(PendingOp.serializer(), retried))
                    queue.addLast(retried)
                }
            }
        }
        return notices
    }

    /** Vuelve al estado del servidor tras un rechazo (o deshace la creación). */
    private fun revert(op: PendingOp, server: JsonObject?) {
        // Convertir un elemento en tarjeta: la tarjeta que se creó aquí desaparece y el elemento
        // vuelve (como lo tiene el servidor si lo manda; si no, como estaba)
        if (op.type == "checklist_item.convert") {
            op.data["card_id"]?.jsonPrimitive?.contentOrNull?.let { remove("card", it) }
            (server?.takeIf { "checklist_id" in it } ?: op.before)?.let { upsert("checklist_item", it, true) }
            return
        }
        // Bloqueo rechazado (p. ej. un ciclo con tarjetas que aquí no se ven): también la otra vuelve
        if (op.type == "card.block") {
            val blockerId = op.data["blocked_by_id"]?.jsonPrimitive?.contentOrNull
            val blocked = op.data["blocked"]?.jsonPrimitive?.booleanOrNull ?: false
            if (blockerId != null && cards[blockerId] != null) patchBlocks(blockerId, op.target, !blocked)
        }
        // Recordatorio personal: vuelve el que había (la respuesta de la API es la tarjeta)
        if (op.entity == "card_reminder") {
            if (op.before != null) upsert("card_reminder", op.before, true) else remove("card_reminder", op.target)
            return
        }
        when {
            server != null -> upsert(op.entity, server, true)
            op.before != null -> {
                if (op.entity == "comment") {
                    op.before["card_id"]?.jsonPrimitive?.contentOrNull?.let { comments.getOrPut(it) { mutableMapOf() } }
                }
                upsert(op.entity, op.before, true)
            }
            else -> remove(op.entity, op.target)
        }
    }

    // ---- Acciones del usuario (docs/sincronizacion.md#catálogo-de-operaciones-sincronizables) ----

    private fun patch(entity: String, id: String, changes: Map<String, JsonElement>) {
        val current = snapshot(entity, id) ?: return
        upsert(entity, JsonObject(current + changes), true)
    }

    fun updateBoard(boardId: String, changes: JsonObject) =
        run("board.update", boardId, changes, boardId) { patch("board", boardId, changes) }

    fun star(boardId: String, starred: Boolean) {
        val last = starredBoards().lastOrNull()?.let { stars[it.id]?.position }
        val position = FractionalIndex.positionBetween(last, null)
        val data = if (starred) buildJsonObject { put("position", position) } else JsonObject(emptyMap())
        run(if (starred) "board.star" else "board.unstar", boardId, data, boardId) {
            if (starred) {
                upsert("board_star", buildJsonObject { put("board_id", boardId); put("position", position) }, true)
            } else {
                remove("board_star", boardId)
            }
        }
    }

    /** Crea una lista al final del tablero (o en [position]), con su límite de tarjetas si lo tiene. */
    fun createList(boardId: String, name: String, position: String? = null, cardLimit: Int? = null): String {
        val id = newId()
        val pos = position ?: FractionalIndex.positionBetween(listsOf(boardId).lastOrNull()?.position, null)
        val data = buildJsonObject {
            put("id", id); put("board_id", boardId); put("name", name); put("position", pos)
            cardLimit?.let { put("card_limit", it) }
        }
        run("list.create", null, data, id) { upsert("list", data, true) }
        return id
    }

    /** Pone o quita (`null`) el límite de tarjetas de una lista (docs/personalizacion.md). */
    fun setListLimit(listId: String, limit: Int?) {
        val data = buildJsonObject { put("card_limit", limit?.let(::JsonPrimitive) ?: JsonNull) }
        run("list.update", listId, data, listId) { patch("list", listId, data) }
    }

    fun updateList(listId: String, name: String? = null, position: String? = null) {
        val data = buildJsonObject {
            name?.let { put("name", it) }
            position?.let { put("position", it) }
        }
        run("list.update", listId, data, listId) { patch("list", listId, data) }
    }

    fun archiveList(listId: String, archived: Boolean) {
        val stamp = if (archived) JsonPrimitive(now()) else JsonNull
        run("list.archive", listId, buildJsonObject { put("archived", archived) }, listId) {
            patch("list", listId, mapOf("archived_at" to stamp))
        }
    }

    /** Crea una tarjeta al final de una lista o de la bandeja (o en [position]). */
    fun createCard(place: Place, title: String, position: String? = null): String {
        val id = newId()
        val siblings = when (place) {
            is Place.InList -> cardsOfList(place.listId)
            Place.Inbox -> inboxCards()
        }
        val pos = position ?: FractionalIndex.positionBetween(siblings.lastOrNull()?.position, null)
        val listId = (place as? Place.InList)?.listId
        val boardId = listId?.let { lists[it]?.boardId }
        val data = buildJsonObject {
            put("id", id); put("title", title); put("position", pos)
            if (listId != null) put("list_id", listId) else put("inbox", true)
        }
        val local = buildJsonObject {
            put("id", id); put("title", title); put("position", pos)
            put("board_id", boardId); put("list_id", listId); put("inbox", place is Place.Inbox)
            put("created_by", me?.id); put("created_at", now()); put("version", 0)
        }
        run("card.create", null, data, id) { upsert("card", local, true) }
        return id
    }

    /** Campos de una tarjeta que cambian (`null` en el mapa = vaciar el campo). */
    fun updateCard(cardId: String, fields: Map<String, JsonElement>) {
        val card = cards[cardId] ?: return
        val data = fields.toMutableMap()
        val local = fields.toMutableMap()
        if ("description" in fields) {
            data["description_base_version"] = JsonPrimitive(card.descriptionVersion)
            local["description_version"] = JsonPrimitive(card.descriptionVersion + 1)
        }
        run("card.update", cardId, JsonObject(data), cardId) { patch("card", cardId, local) }
    }

    fun moveCard(cardId: String, place: Place, position: String) {
        val card = cards[cardId] ?: return
        val listId = (place as? Place.InList)?.listId
        val boardId = listId?.let { lists[it]?.boardId }
        val data = buildJsonObject {
            put("position", position)
            if (listId != null) put("list_id", listId) else put("inbox", true)
        }
        val local = mutableMapOf<String, JsonElement>(
            "position" to JsonPrimitive(position),
            "list_id" to (listId?.let(::JsonPrimitive) ?: JsonNull),
            "board_id" to (boardId?.let(::JsonPrimitive) ?: JsonNull),
            "inbox" to JsonPrimitive(place is Place.Inbox),
        )
        // Las etiquetas y los campos son del tablero: al cambiar de tablero se quitan. El número
        // también es del tablero: el servidor le da el siguiente del nuevo (llega con la respuesta)
        if (boardId != card.boardId) {
            local["label_ids"] = AppJson.encodeToJsonElement(emptyList<String>())
            local["custom_fields"] = JsonArray(emptyList())
            local["number"] = JsonNull
        }
        run("card.move", cardId, data, cardId) { patch("card", cardId, local) }
    }

    fun completeCard(cardId: String, completed: Boolean) {
        val stamp = if (completed) JsonPrimitive(now()) else JsonNull
        run("card.complete", cardId, buildJsonObject { put("completed", completed) }, cardId) {
            patch("card", cardId, mapOf("completed_at" to stamp))
        }
    }

    fun archiveCard(cardId: String, archived: Boolean) {
        val stamp = if (archived) JsonPrimitive(now()) else JsonNull
        run("card.archive", cardId, buildJsonObject { put("archived", archived) }, cardId) {
            patch("card", cardId, mapOf("archived_at" to stamp))
        }
    }

    fun deleteCard(cardId: String) = run("card.delete", cardId, JsonObject(emptyMap()), cardId) {
        remove("card", cardId)
        // Sus espejos se borran con ella
        cards.values.filter { it.mirrorOfId == cardId }.map { it.id }.forEach { remove("card", it) }
    }

    /** Si un campo de número se suma en las listas, y con qué unidad (docs/personalizacion.md). */
    data class FieldSum(val enabled: Boolean, val unit: String? = null)

    /** Qué conserva una copia de tarjeta además de su contenido (docs/personalizacion.md). */
    data class CopyKeep(
        val checklists: Boolean = true,
        val labels: Boolean = true,
        val members: Boolean = true,
        val customFields: Boolean = true,
    ) {
        fun wire(): List<String> = listOfNotNull(
            "checklists".takeIf { checklists },
            "labels".takeIf { labels },
            "members".takeIf { members },
            "custom_fields".takeIf { customFields },
        )
    }

    /** Tarjeta local nueva (optimista) en un destino, con [fields] añadidos. */
    private fun newCard(place: Place, position: String?, fields: Map<String, JsonElement>): Triple<String, String, JsonObject> {
        val id = newId()
        val siblings = when (place) {
            is Place.InList -> cardsOfList(place.listId)
            Place.Inbox -> inboxCards()
        }
        val pos = position ?: FractionalIndex.positionBetween(siblings.lastOrNull()?.position, null)
        val listId = (place as? Place.InList)?.listId
        val local = buildJsonObject {
            put("id", id); put("title", ""); put("position", pos)
            put("board_id", listId?.let { lists[it]?.boardId }); put("list_id", listId); put("inbox", place is Place.Inbox)
            put("created_by", me?.id); put("created_at", now()); put("version", 0)
            fields.forEach { (key, value) -> put(key, value) }
        }
        return Triple(id, pos, local)
    }

    private fun JsonObjectBuilder.putPlace(place: Place) {
        when (place) {
            is Place.InList -> put("list_id", place.listId)
            Place.Inbox -> put("inbox", true)
        }
    }

    /**
     * Tarjeta nueva a partir de otra, plantilla o no. Lo que depende del servidor (checklists,
     * etiquetas de otro tablero…) llega con su respuesta.
     */
    fun copyCard(sourceId: String, place: Place, title: String, keep: CopyKeep = CopyKeep(), position: String? = null): String? {
        val source = cards[sourceId] ?: return null
        val sameBoard = place is Place.InList && lists[place.listId]?.boardId == source.boardId
        val json = AppJson.encodeToJsonElement(Card.serializer(), source).jsonObject
        val cover = source.coverColor?.let { color ->
            buildJsonObject { put("color", color); source.cover?.jsonObject?.get("size")?.let { put("size", it) } }
        }
        val fields = buildMap {
            put("title", JsonPrimitive(title))
            listOf("description", "start_at", "due_at", "due_reminder_minutes", "recurrence").forEach { put(it, json[it] ?: JsonNull) }
            put("description_version", JsonPrimitive(if (source.hasDescription) 1 else 0))
            put("cover", cover ?: JsonNull)
            put("label_ids", if (sameBoard && keep.labels) json.getValue("label_ids") else JsonArray(emptyList()))
            put("member_ids", if (sameBoard && keep.members) json.getValue("member_ids") else JsonArray(emptyList()))
            put("custom_fields", if (sameBoard && keep.customFields) json.getValue("custom_fields") else JsonArray(emptyList()))
        }
        val (id, pos, local) = newCard(place, position, fields)
        val data = buildJsonObject {
            put("id", id); put("source_id", sourceId); put("title", title); put("position", pos)
            put("keep", JsonArray(keep.wire().map(::JsonPrimitive)))
            putPlace(place)
        }
        run("card.copy", null, data, id) { upsert("card", local, true) }
        return id
    }

    /** Tarjeta espejo de otra en una lista: no copia nada, apunta a la original. */
    fun mirrorCard(sourceId: String, listId: String, position: String? = null): String? {
        val source = cards[sourceId] ?: return null
        val original = source.mirrorOfId ?: source.id
        val (id, pos, local) = newCard(Place.InList(listId), position, mapOf("mirror_of_id" to JsonPrimitive(original)))
        val data = buildJsonObject { put("id", id); put("source_id", sourceId); put("list_id", listId); put("position", pos) }
        run("card.mirror", null, data, id) { upsert("card", local, true) }
        return id
    }

    // ---- Campos personalizados ----

    /** Crea un campo al final de los del tablero. [options] solo cuenta en los de tipo lista. */
    fun createField(
        boardId: String,
        name: String,
        type: String,
        options: List<FieldOption>,
        showOnFront: Boolean,
        sum: FieldSum? = null,
    ): String {
        val id = newId()
        val position = FractionalIndex.positionBetween(fieldsOf(boardId).lastOrNull()?.position, null)
        val data = buildJsonObject {
            put("id", id); put("board_id", boardId); put("name", name); put("type", type)
            put("show_on_front", showOnFront); put("position", position)
            if (type == "list") put("options", AppJson.encodeToJsonElement(options))
            // La suma solo existe en los de número (la API rechaza el resto)
            if (type == "number" && sum != null) {
                put("sum_in_lists", sum.enabled)
                put("unit", sum.unit?.trim()?.takeIf { it.isNotEmpty() })
            }
        }
        val local = JsonObject(data + ("version" to JsonPrimitive(0)))
        run("custom_field.create", null, data, id) { upsert("custom_field", local, true) }
        return id
    }

    /** Cambia nombre, opciones, si se ve en el frontal, la suma o la posición (el tipo no cambia). */
    fun updateField(
        fieldId: String,
        name: String? = null,
        options: List<FieldOption>? = null,
        showOnFront: Boolean? = null,
        position: String? = null,
        sum: FieldSum? = null,
    ) {
        val field = customFields[fieldId] ?: return
        val data = buildJsonObject {
            name?.let { put("name", it) }
            options?.let { put("options", AppJson.encodeToJsonElement(it)) }
            showOnFront?.let { put("show_on_front", it) }
            position?.let { put("position", it) }
            if (sum != null && field.type == "number") {
                put("sum_in_lists", sum.enabled)
                put("unit", sum.unit?.trim()?.takeIf { it.isNotEmpty() })
            }
        }
        run("custom_field.update", fieldId, data, fieldId) {
            patch("custom_field", fieldId, data)
            // Los valores de las opciones quitadas desaparecen
            if (options != null) {
                val kept = options.map { it.id }.toSet()
                dropValues(field) { value -> (value as? JsonPrimitive)?.contentOrNull !in kept }
            }
        }
    }

    fun deleteField(fieldId: String) {
        val field = customFields[fieldId] ?: return
        run("custom_field.delete", fieldId, JsonObject(emptyMap()), fieldId) {
            remove("custom_field", fieldId)
            dropValues(field) { true }
        }
    }

    private fun dropValues(field: CustomField, drop: (JsonElement) -> Boolean) {
        cards.values.filter { card -> card.boardId == field.boardId && card.customFields.any { it.fieldId == field.id && drop(it.value) } }
            .forEach { card ->
                val kept = card.customFields.filter { it.fieldId != field.id || !drop(it.value) }
                patch("card", card.id, mapOf("custom_fields" to AppJson.encodeToJsonElement(kept)))
            }
    }

    /** Fija o quita (`null`) el valor de un campo. El valor ya va normalizado ([Fields]). */
    fun setFieldValue(cardId: String, fieldId: String, value: JsonElement?) {
        val card = cards[cardId] ?: return
        val values = card.customFields.filter { it.fieldId != fieldId } + listOfNotNull(value?.let { FieldValue(fieldId, it) })
        val data = buildJsonObject { put("field_id", fieldId); put("value", value ?: JsonNull) }
        run("card.field", cardId, data, cardId) { patch("card", cardId, mapOf("custom_fields" to AppJson.encodeToJsonElement(values))) }
    }

    fun toggleLabel(cardId: String, labelId: String, attached: Boolean) {
        val card = cards[cardId] ?: return
        val ids = card.labelIds.filter { it != labelId } + if (attached) listOf(labelId) else emptyList()
        run("card.label", cardId, buildJsonObject { put("label_id", labelId); put("attached", attached) }, cardId) {
            patch("card", cardId, mapOf("label_ids" to AppJson.encodeToJsonElement(ids)))
        }
    }

    fun toggleMember(cardId: String, userId: String, attached: Boolean) {
        val card = cards[cardId] ?: return
        val ids = card.memberIds.filter { it != userId } + if (attached) listOf(userId) else emptyList()
        run("card.member", cardId, buildJsonObject { put("user_id", userId); put("attached", attached) }, cardId) {
            patch("card", cardId, mapOf("member_ids" to AppJson.encodeToJsonElement(ids)))
        }
    }

    /**
     * Marca o desmarca que [cardId] está bloqueada por [blockerId] (operación `card.block`).
     * Devuelve el problema si no se puede (ciclo, demasiadas…) sin encolar nada.
     */
    fun setBlocker(cardId: String, blockerId: String, blocked: Boolean): BlockProblem? {
        val card = cards[cardId] ?: return BlockProblem.NotFound
        if (blocked) blockProblem(cardId, blockerId)?.let { return it }
        else if (card.blockedBy.none { it.id == blockerId }) return null
        val blocker = cards[blockerId]
        val refs = card.blockedBy.filter { it.id != blockerId } +
            if (blocked) listOf(BlockerRef(blockerId, blocker?.let { it.isCompleted || it.archivedAt != null } ?: false)) else emptyList()
        run("card.block", cardId, buildJsonObject { put("blocked_by_id", blockerId); put("blocked", blocked) }, cardId) {
            patch("card", cardId, mapOf("blocked_by" to AppJson.encodeToJsonElement(refs)))
            // La otra también cambia: la lista de las que bloquea
            if (blocker != null) patchBlocks(blockerId, cardId, blocked)
        }
        return null
    }

    private fun patchBlocks(blockerId: String, cardId: String, add: Boolean) {
        val blocker = cards[blockerId] ?: return
        val blocks = blocker.blocks.filter { it != cardId } + if (add) listOf(cardId) else emptyList()
        patch("card", blockerId, mapOf("blocks" to AppJson.encodeToJsonElement(blocks)))
    }

    fun watchCard(cardId: String, watching: Boolean) =
        run("card.watch", cardId, buildJsonObject { put("watching", watching) }, cardId) {
            if (watching) upsert("card_watch", buildJsonObject { put("card_id", cardId) }, true) else remove("card_watch", cardId)
        }

    fun createLabel(boardId: String, color: String, name: String?): String {
        val id = newId()
        val position = FractionalIndex.positionBetween(labelsOf(boardId).lastOrNull()?.position, null)
        val data = buildJsonObject {
            put("id", id); put("board_id", boardId); put("color", color); put("name", name); put("position", position)
        }
        run("label.create", null, data, id) { upsert("label", data, true) }
        return id
    }

    fun updateLabel(labelId: String, name: String?, color: String) {
        val data = buildJsonObject { put("name", name); put("color", color) }
        run("label.update", labelId, data, labelId) { patch("label", labelId, data) }
    }

    fun deleteLabel(labelId: String) = run("label.delete", labelId, JsonObject(emptyMap()), labelId) {
        remove("label", labelId)
        cards.values.filter { labelId in it.labelIds }.forEach { card ->
            patch("card", card.id, mapOf("label_ids" to AppJson.encodeToJsonElement(card.labelIds - labelId)))
        }
    }

    fun createChecklist(cardId: String, title: String): String {
        val id = newId()
        val position = FractionalIndex.positionBetween(checklistsOf(cardId).lastOrNull()?.position, null)
        val data = buildJsonObject { put("id", id); put("card_id", cardId); put("title", title); put("position", position) }
        run("checklist.create", null, data, id) { upsert("checklist", data, true) }
        return id
    }

    fun updateChecklist(checklistId: String, title: String) =
        run("checklist.update", checklistId, buildJsonObject { put("title", title) }, checklistId) {
            patch("checklist", checklistId, mapOf("title" to JsonPrimitive(title)))
        }

    fun deleteChecklist(checklistId: String) = run("checklist.delete", checklistId, JsonObject(emptyMap()), checklistId) {
        itemsOf(checklistId).forEach { remove("checklist_item", it.id) }
        remove("checklist", checklistId)
    }

    fun createItem(checklistId: String, text: String): String {
        val id = newId()
        val position = FractionalIndex.positionBetween(itemsOf(checklistId).lastOrNull()?.position, null)
        val data = buildJsonObject { put("id", id); put("checklist_id", checklistId); put("text", text); put("position", position) }
        run("checklist_item.create", null, data, id) { upsert("checklist_item", JsonObject(data + ("checked" to JsonPrimitive(false))), true) }
        return id
    }

    fun updateItem(itemId: String, text: String? = null, checked: Boolean? = null) {
        val data = buildJsonObject {
            text?.let { put("text", it) }
            checked?.let { put("checked", it) }
        }
        val local = data.toMutableMap()
        if (checked != null) local["checked_at"] = if (checked) JsonPrimitive(now()) else JsonNull
        run("checklist_item.update", itemId, data, itemId) { patch("checklist_item", itemId, local) }
    }

    fun deleteItem(itemId: String) =
        run("checklist_item.delete", itemId, JsonObject(emptyMap()), itemId) { remove("checklist_item", itemId) }

    /**
     * Convierte un elemento de checklist en una tarjeta de [listId] (docs/personalizacion.md):
     * lleva su texto y su vencimiento, y su responsable como miembro si es del tablero de destino;
     * el elemento desaparece. Sin [position], si va a la lista de la tarjeta de origen queda
     * justo detrás de ella; si no, al final. Devuelve la tarjeta nueva.
     */
    fun convertItem(itemId: String, listId: String, position: String? = null): String? {
        val item = items[itemId] ?: return null
        val list = lists[listId] ?: return null
        val source = checklists[item.checklistId]?.let { cards[it.cardId] }
        val after = position ?: source?.takeIf { it.listId == listId && it.archivedAt == null }?.let { origin ->
            val next = cardsOfList(listId).firstOrNull { FractionalIndex.compare(it.position, it.id, origin.position, origin.id) > 0 }
            FractionalIndex.positionBetween(origin.position, next?.position)
        }
        val member = item.assigneeId?.takeIf { id -> id == me?.id || membersOf(list.boardId).any { it.user.id == id } }
        val (id, pos, local) = newCard(
            Place.InList(listId), after,
            mapOf(
                "title" to JsonPrimitive(item.text.take(512)),
                "due_at" to (item.dueAt?.let(::JsonPrimitive) ?: JsonNull),
                "member_ids" to AppJson.encodeToJsonElement(listOfNotNull(member)),
            ),
        )
        val data = buildJsonObject { put("card_id", id); put("list_id", listId); put("position", pos) }
        // La operación es del elemento (así la deshace el servidor si la rechaza); la tarjeta va aparte
        run("checklist_item.convert", itemId, data, itemId) {
            upsert("card", local, true)
            remove("checklist_item", itemId)
        }
        return id
    }

    /**
     * Pone (o quita con `null`) el recordatorio personal de una tarjeta (docs/personalizacion.md#recordatorios-personales):
     * solo para quien lo pone, sin cambiar el vencimiento ni avisar a nadie más.
     */
    fun setReminder(cardId: String, remindAt: String?) {
        val data = buildJsonObject { put("remind_at", remindAt?.let(::JsonPrimitive) ?: JsonNull) }
        run("card.remind", cardId, data, cardId, entity = "card_reminder") {
            if (remindAt != null) {
                upsert("card_reminder", buildJsonObject { put("card_id", cardId); put("remind_at", remindAt) }, true)
            } else {
                remove("card_reminder", cardId)
            }
        }
    }

    /**
     * Comenta en una tarjeta; con [parentId], en respuesta a otro comentario. Solo hay un nivel:
     * la respuesta a una respuesta cuelga de la raíz de su hilo (como hace la API).
     */
    fun createComment(cardId: String, body: String, parentId: String? = null): String {
        val id = newId()
        val root = parentId?.let { comment(it)?.parentId ?: it }
        val local = buildJsonObject {
            put("id", id); put("card_id", cardId); put("body", body); put("created_at", now()); put("version", 0)
            root?.let { put("parent_id", it) }
            me?.let { put("user", AppJson.encodeToJsonElement(UserSummary.serializer(), it.summary())) }
        }
        val data = buildJsonObject {
            put("id", id); put("card_id", cardId); put("body", body)
            root?.let { put("parent_id", it) }
        }
        run("comment.create", null, data, id) {
            comments.getOrPut(cardId) { mutableMapOf() }
            upsert("comment", local, true)
        }
        return id
    }

    /** Fija un comentario arriba de su tarjeta o lo suelta; fijar otro suelta el anterior. */
    fun pinComment(commentId: String, pinned: Boolean) {
        val comment = comment(commentId) ?: return
        run("comment.pin", commentId, buildJsonObject { put("pinned", pinned) }, commentId) {
            if (pinned) {
                comments[comment.cardId].orEmpty().values.filter { it.id != commentId && it.pinnedAt != null }.forEach {
                    patch("comment", it.id, mapOf("pinned_at" to JsonNull, "pinned_by" to JsonNull))
                }
            }
            patch(
                "comment", commentId,
                mapOf(
                    "pinned_at" to (if (pinned) JsonPrimitive(now()) else JsonNull),
                    "pinned_by" to (if (pinned) me?.id?.let(::JsonPrimitive) ?: JsonNull else JsonNull),
                ),
            )
        }
    }

    fun updateComment(commentId: String, body: String) =
        run("comment.update", commentId, buildJsonObject { put("body", body) }, commentId) {
            patch("comment", commentId, mapOf("body" to JsonPrimitive(body), "edited_at" to JsonPrimitive(now())))
        }

    fun deleteComment(commentId: String) =
        run("comment.delete", commentId, JsonObject(emptyMap()), commentId) { remove("comment", commentId) }

    fun react(commentId: String, emoji: String, reacted: Boolean) {
        val meId = me?.id ?: ""
        run("comment.reaction", commentId, buildJsonObject { put("emoji", emoji); put("reacted", reacted) }, commentId) {
            val comment = comments.values.firstNotNullOfOrNull { it[commentId] } ?: return@run
            val reactions = comment.reactions.toMutableList()
            val index = reactions.indexOfFirst { it.emoji == emoji }
            if (index >= 0) {
                val users = reactions[index].userIds.filter { it != meId } + if (reacted) listOf(meId) else emptyList()
                if (users.isEmpty()) reactions.removeAt(index) else reactions[index] = Reaction(emoji, users.size, users)
            } else if (reacted) {
                reactions += Reaction(emoji, 1, listOf(meId))
            }
            patch("comment", commentId, mapOf("reactions" to AppJson.encodeToJsonElement(reactions)))
        }
    }

    companion object {
        /** Campos propios de quien mira: no llegan en la difusión y se conservan los locales. */
        private val VIEWER_FIELDS = listOf("my_role", "starred", "watching")
        /** Operaciones por lote de `/sync/ops` (la API admite 200): las acciones en bloque se trocean. */
        const val BATCH_SIZE = 50
        private const val VIEW_PREFIX = "view:"
        private const val READS_PENDING = "reads_pending"
        /** Reintentos de una operación que el servidor no pudo procesar (`status: error`). */
        const val MAX_ATTEMPTS = 5
        /** Tarjetas que pueden bloquear a una, como en la API. */
        const val MAX_BLOCKERS = 20

        fun now(): String = Instant.now().toString()

        /** Identificador UUIDv7 (ordenable por tiempo y generado en el cliente). */
        fun newId(): String {
            val millis = System.currentTimeMillis()
            val random = UUID.randomUUID()
            val high = (millis shl 16) or (0x7000L) or (random.mostSignificantBits and 0x0FFFL)
            val low = (random.leastSignificantBits and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE
            return UUID(high, low).toString()
        }
    }
}

/** Persistencia de la réplica (Room en la app; nada en las pruebas). */
interface ReplicaStore {
    fun put(kind: String, id: String, json: String)
    fun delete(kind: String, id: String)
    fun deleteKinds(kinds: List<String>)
    fun setMeta(key: String, value: String?)
    fun pushOp(opId: String, json: String)
    fun removeOp(opId: String)
    fun clear()

    /** Agrupa las escrituras de [block] en una sola transacción. */
    fun batch(block: () -> Unit)

    object None : ReplicaStore {
        override fun put(kind: String, id: String, json: String) = Unit
        override fun delete(kind: String, id: String) = Unit
        override fun deleteKinds(kinds: List<String>) = Unit
        override fun setMeta(key: String, value: String?) = Unit
        override fun pushOp(opId: String, json: String) = Unit
        override fun removeOp(opId: String) = Unit
        override fun clear() = Unit
        override fun batch(block: () -> Unit) = block()
    }
}
