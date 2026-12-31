package com.jamonete.aediles.data

import androidx.core.content.edit
import coil3.SingletonImageLoader
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.AppNotification
import com.jamonete.aediles.core.Me
import com.jamonete.aediles.core.Moderation
import com.jamonete.aediles.core.OpError
import com.jamonete.aediles.core.OpResult
import com.jamonete.aediles.core.PresenceViewer
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReportReason
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.core.SavedSearch
import com.jamonete.aediles.core.ServerConfig
import com.jamonete.aediles.core.TextImages
import com.jamonete.aediles.core.WireOp
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/**
 * Sesión con un servidor: une la réplica local, la API, el tiempo real y la interfaz
 * (la misma lógica que el escritorio, `Desktop/src/session.rs`).
 *
 * - Toda acción del usuario pasa por [apply]: se aplica en la réplica al momento, se encola
 *   y se envía en segundo plano. Sin red, la cola espera (persistida) y se reintenta con
 *   espera creciente, al volver la red y desde WorkManager aunque la app esté cerrada.
 * - Los cambios del servidor llegan por el tiempo real (en primer plano) y por `/sync`.
 * - Vive en el hilo principal, como la réplica.
 */
class Session(
    private val context: Context,
    val stored: StoredSession,
    val replica: Replica,
    http: OkHttpClient,
    /** Vive lo que la sesión: para lo que debe acabar aunque se cierre la pantalla que lo pidió. */
    val scope: CoroutineScope,
    /**
     * Sesión recién iniciada cuya cuenta aún no se ha comparado con la de la réplica: hasta
     * hacerlo ([connectToServer]) no se envía la cola, ni se sincroniza, ni se abre el tiempo real.
     * Lo que hay guardado puede ser de otra persona.
     */
    unverified: Boolean = false,
    onTokens: (Tokens?) -> Unit,
) {
    enum class Connection { Online, Connecting, Offline }

    sealed interface Event {
        data class Changed(val changes: Replica.Changes) : Event
        data class Notice(val notice: Replica.Notice) : Event
        /** Aviso nuevo recibido en este momento (para la notificación del sistema). */
        data class Notification(val notification: AppNotification) : Event
        /** La sesión ya no es válida (revocada o cerrada). */
        data object SignedOut : Event
    }

    private val httpClient = http
    val api = Api(http, stored.server.toHttpUrl(), stored.clientId, stored.tokens, onTokens).also {
        // Una escritura rechazada por los términos (han cambiado): se comprueba la cuenta y sale la puerta
        it.onTermsRequired = { scope.launch { checkTerms() } }
    }

    /** Imágenes de fondo de los tableros, guardadas en la caché de la aplicación. */
    val backgrounds = BackgroundImages(File(context.cacheDir, "board-backgrounds")) { boardId, name, thumbnail ->
        api.backgroundImage(boardId, name, thumbnail)
    }

    /** Portadas de imagen de las tarjetas, guardadas en la caché de la aplicación. */
    val covers = CoverImages(File(context.cacheDir, "card-covers")) { cardId, attachmentId ->
        api.coverImage(cardId, attachmentId)
    }

    /** Imágenes adjuntas que se ven dentro de las descripciones y los comentarios (misma caché por adjunto). */
    val textImages = CoverImages(File(context.cacheDir, "card-images")) { cardId, attachmentId ->
        api.cardImage(cardId, attachmentId)
    }

    /** Adjuntos descargados para verlos o abrirlos (docs/personalizacion.md#vista-previa-de-adjuntos). */
    val openedFiles = OpenedFiles(File(context.cacheDir, "opened-files")) { attachment, target -> api.downloadAttachment(attachment, target) }

    private val _revision = MutableStateFlow(0L)
    /** Sube con cada cambio de la réplica: las pantallas recalculan lo que muestran. */
    val revision: StateFlow<Long> = _revision
    private val _connection = MutableStateFlow(Connection.Connecting)
    val connection: StateFlow<Connection> = _connection
    private val _pending = MutableStateFlow(replica.pendingCount)
    val pending: StateFlow<Int> = _pending
    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 64)
    val events: SharedFlow<Event> = _events

    private val _config = MutableStateFlow<ServerConfig?>(null)
    /** Configuración pública del servidor (versiones, alta de cuentas…), cuando se ha leído. */
    val configState: StateFlow<ServerConfig?> = _config
    val config: ServerConfig? get() = _config.value
    private val _termsPending = MutableStateFlow(Moderation.termsPending(null, replica.me))
    /**
     * Hay que aceptar los términos de uso antes de seguir (docs/moderacion.md): la aplicación
     * enseña la puerta y la cola espera, porque el servidor rechazaría cualquier escritura.
     */
    val termsPending: StateFlow<Boolean> = _termsPending
    private var checkingTerms = false
    private val _presence = MutableStateFlow<Map<String, List<PresenceViewer>>>(emptyMap())
    /** Quién más ve cada tablero abierto (sin contarse a sí mismo), por tablero. */
    val presence: StateFlow<Map<String, List<PresenceViewer>>> = _presence
    private var presenceBoard: String? = null
    private var presenceCard: String? = null
    private var presenceEditing: String? = null
    private var presenceJob: Job? = null
    private var flushing = false
    private var syncing = false
    private var syncAgain = false
    private var retryDelay = 1_000L
    private var retryJob: Job? = null
    private var periodicJob: Job? = null
    private var realtime: Realtime? = null
    private var foreground = false
    @Volatile private var signedOut = false
    private var unverified = unverified
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    val me: Me? get() = replica.me
    val hasLocalData: Boolean get() = replica.me != null && replica.cursor > 0

    private fun emit(event: Event) {
        _events.tryEmit(event)
    }

    private fun publish(changes: Replica.Changes) {
        if (!changes.isEmpty) {
            _revision.value++
            emit(Event.Changed(changes))
        }
        _pending.value = replica.pendingCount
        _termsPending.value = Moderation.termsPending(config, replica.me)
    }

    private fun setConnection(value: Connection) {
        _connection.value = value
    }

    /** Aplica una acción del usuario en la réplica y envía lo encolado. */
    fun <R> apply(block: Replica.() -> R): R {
        val result = replica.block()
        val changes = replica.takeChanges()
        val queued = changes.queue
        publish(changes)
        if (queued) flush()
        return result
    }

    // ---- Arranque ------------------------------------------------------------------------

    /**
     * Conecta con el servidor: comprueba la cuenta (tras iniciar sesión), sincroniza y envía
     * la cola pendiente. Lanza [ApiException] si no lo consigue.
     */
    suspend fun connectToServer(freshLogin: Boolean) {
        var account: Me? = null
        if (freshLogin) {
            val me = AppJson.decodeFromJsonElement(Me.serializer(), api.me())
            account = me
            // Lo guardado solo vale para la misma cuenta del mismo servidor: otro servidor puede
            // repetir el id de una cuenta ajena para quedarse con su réplica y su cola
            if (replica.me?.id != me.id || origin.getString(KEY_SERVER, null) != stored.server) {
                apply { reset() }
                clearCaches()
            }
        }
        origin.edit { putString(KEY_SERVER, stored.server) }
        unverified = false
        openedFiles.clear()
        loadConfig()
        if (replica.cursor == 0L) {
            bootstrap()
        } else {
            // La cuenta solo viene entera en la descarga inicial: aquí se pide, para saber si ha
            // aceptado los términos vigentes y a quién tiene bloqueado
            val me = account ?: AppJson.decodeFromJsonElement(Me.serializer(), api.me())
            apply { setMe(me) }
            syncNow()
        }
        setConnection(Connection.Online)
        startBackground()
        sendSavedSearches()
        // Las imágenes de los fondos que han cambiado ya no se van a ver
        val inUse = replica.boards.values.mapNotNull { it.background.image }.toSet()
        scope.launch { backgrounds.keepOnly(inUse) }
        // Y las portadas que ya no son de ninguna tarjeta
        val coversInUse = replica.cards.values.mapNotNull { it.coverAttachmentId }.toSet()
        scope.launch { covers.keepOnly(coversInUse) }
        // Y las imágenes del texto que ya no cita ninguna descripción ni comentario guardado
        val texts = replica.cards.values.mapNotNull { it.description } + replica.comments.values.flatMap { byCard -> byCard.values.map { it.body } }
        scope.launch {
            val cited = withContext(Dispatchers.Default) {
                texts.flatMapTo(mutableSetOf()) { text -> TextImages.split(text).filterIsInstance<TextImages.Part.Image>().map { it.attachmentId } }
            }
            textImages.keepOnly(cited)
        }
    }

    private suspend fun loadConfig() {
        _config.value = runCatching { serverConfig(httpClient, api.server) }.getOrNull() ?: config
        _termsPending.value = Moderation.termsPending(config, replica.me)
    }

    // ---- Moderación (docs/moderacion.md) ---------------------------------------------------

    /**
     * Vuelve a pedir la configuración y la cuenta: si los términos han cambiado o se han aceptado
     * en otro dispositivo, [termsPending] lo refleja. También pone al día a quién se tiene bloqueado.
     */
    private suspend fun checkTerms() {
        if (checkingTerms || signedOut || unverified) return
        checkingTerms = true
        val wasPending = termsPending.value
        try {
            loadConfig()
            val me = AppJson.decodeFromJsonElement(Me.serializer(), api.me())
            apply { setMe(me) }
            // Aceptados en otro sitio: sale lo que esperaba
            if (wasPending && !termsPending.value) {
                flush()
                sendSavedSearches()
            }
        } catch (e: ApiException.Unauthorized) {
            signedOutByServer()
        } catch (_: ApiException) {
            // Sin conexión se queda como estaba: se vuelve a mirar al volver a primer plano
        } finally {
            checkingTerms = false
        }
    }

    /**
     * Acepta los términos de uso vigentes y envía lo que esperaba en la cola. Lanza
     * [ApiException] si no se puede (sin conexión…): la puerta sigue y se puede reintentar.
     */
    suspend fun acceptTerms() {
        // Sin la configuración (se arrancó sin conexión) no se sabe qué versión se acepta: se pide, y si falla, se dice
        if (config == null) _config.value = serverConfig(httpClient, api.server)
        val version = config?.termsVersion?.takeIf { it.isNotBlank() }
        if (version == null) {
            // El servidor ya no tiene términos que aceptar
            _termsPending.value = Moderation.termsPending(config, replica.me)
            return
        }
        val data = try {
            api.acceptTerms(version)
        } catch (e: ApiException.Http) {
            if (e.status != 422) throw e
            // Han cambiado mientras se leían: se aceptan los de ahora
            _config.value = serverConfig(httpClient, api.server)
            api.acceptTerms(config?.termsVersion ?: throw e)
        }
        val me = AppJson.decodeFromJsonElement(Me.serializer(), data)
        apply { setMe(me) }
        onReachable()
        flush()
        sendSavedSearches()
    }

    /** Bloquea o desbloquea a una persona (necesita conexión) y lo apunta en la cuenta guardada. */
    suspend fun setBlocked(userId: String, blocked: Boolean) {
        if (blocked) api.block(userId) else api.unblock(userId)
        val me = replica.me ?: return
        apply { setMe(Moderation.withBlocked(me, userId, blocked)) }
    }

    /**
     * Envía una denuncia (necesita conexión) y, si se pide, bloquea además a quien hizo lo
     * denunciado. Devuelve `false` si la denuncia se envió pero el bloqueo no se pudo hacer.
     */
    suspend fun report(subject: ReportSubject, reason: ReportReason, details: String?, alsoBlock: Boolean): Boolean {
        api.report(subject, reason, details)
        val author = subject.author?.takeIf { alsoBlock } ?: return true
        return try {
            setBlocked(author.id, true)
            true
        } catch (_: ApiException) {
            false
        }
    }

    /** Sin red al arrancar: se trabaja con la réplica y se reintenta en segundo plano. */
    fun startOffline() {
        setConnection(Connection.Offline)
        startBackground()
        scheduleRetry()
    }

    private fun startBackground() {
        if (periodicJob == null) {
            periodicJob = scope.launch {
                while (true) {
                    delay(PERIODIC_SYNC_MS)
                    if (foreground) sync()
                }
            }
        }
        if (networkCallback == null) {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { retryNow() }
                }
            }
            runCatching { context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback) }
            networkCallback = callback
        }
        if (foreground) startRealtime()
        flush()
        sendPendingReads()
        loadNotifications()
        loadMissingBoards()
    }

    private suspend fun bootstrap() {
        val data = api.bootstrap()
        apply { applyBootstrap(data) }
    }

    /** La aplicación pasa a primer plano: tiempo real y puesta al día. */
    fun onForeground() {
        foreground = true
        if (signedOut || unverified) return
        startRealtime()
        sync()
        flush()
        restartPresence()
        // Los términos pueden haber cambiado, o haberse aceptado en otro dispositivo
        if (config != null) scope.launch { checkTerms() }
    }

    /** La aplicación pasa a segundo plano: se cierra el tiempo real (WorkManager toma el relevo). */
    fun onBackground() {
        foreground = false
        realtime?.stop()
        realtime = null
        // En segundo plano no se está viendo el tablero: los demás dejan de verlo enseguida
        presenceJob?.cancel()
        presenceJob = null
        presenceBoard?.let { board -> scope.launch { runCatching { api.leavePresence(board) } } }
    }

    // ---- Presencia (docs/sincronizacion.md#presencia) ------------------------------------

    /** Se abre un tablero: se avisa al momento y después cada `heartbeat` segundos. */
    fun enterBoard(boardId: String) {
        if (presenceBoard == boardId) return
        presenceBoard?.let(::leaveBoard)
        presenceBoard = boardId
        presenceCard = null
        presenceEditing = null
        restartPresence()
    }

    fun leaveBoard(boardId: String) {
        if (presenceBoard != boardId) return
        presenceBoard = null
        presenceCard = null
        presenceEditing = null
        presenceJob?.cancel()
        presenceJob = null
        _presence.value = _presence.value - boardId
        if (!signedOut) scope.launch { runCatching { api.leavePresence(boardId) } }
    }

    /**
     * Tarjeta abierta del tablero que se ve y qué se edita (`title`, `description` o null). Una
     * tarjeta de otro tablero (desde el planificador o la búsqueda) no cuenta.
     */
    fun setPresenceCard(cardId: String?, editing: String?) {
        val board = presenceBoard ?: return
        val card = cardId?.takeIf { replica.cards[it]?.boardId == board }
        val edit = editing.takeIf { card != null }
        if (card == presenceCard && edit == presenceEditing) return
        presenceCard = card
        presenceEditing = edit
        restartPresence()
    }

    private fun restartPresence() {
        presenceJob?.cancel()
        val board = presenceBoard ?: return
        if (!foreground || signedOut) return
        presenceJob = scope.launch {
            while (isActive && presenceBoard == board) {
                var wait = PRESENCE_RETRY_MS
                try {
                    val (viewers, heartbeat) = api.presence(board, presenceCard, presenceEditing)
                    setViewers(board, viewers)
                    wait = heartbeat.coerceIn(10, 120) * 1000L
                } catch (e: ApiException.Http) {
                    // Sin acceso al tablero: no se insiste
                    if (e.status == 404 || e.status == 403) break
                } catch (_: ApiException) {
                    // Sin conexión no se ve a nadie
                    _presence.value = _presence.value - board
                }
                delay(wait)
            }
        }
    }

    private fun setViewers(boardId: String, viewers: List<PresenceViewer>) {
        if (presenceBoard != boardId) return
        val me = replica.me?.id
        _presence.value = _presence.value + (boardId to viewers.filter { it.userId != me })
    }

    // ---- Búsquedas guardadas (docs/busqueda.md#búsquedas-guardadas) --------------------------

    /** Guarda la lista entera: al momento en la réplica y, en cuanto se pueda, en el servidor. */
    fun saveSearches(searches: List<SavedSearch>) {
        apply { setSavedSearches(searches) }
        sendSavedSearches()
    }

    private fun sendSavedSearches() {
        if (!replica.savedSearchesPending || signedOut || unverified || termsPending.value) return
        val sent = replica.me?.savedSearches ?: return
        scope.launch {
            try {
                val me = AppJson.decodeFromJsonElement(Me.serializer(), api.saveSearches(sent))
                this@Session.apply { savedSearchesSent(me, sent) }
            } catch (e: ApiException) {
                // Sin conexión: se reintenta como la cola, y se envían al volver (onReachable)
                if (e.isTransient) {
                    setConnection(Connection.Offline)
                    scheduleRetry()
                }
            }
        }
    }

    // ---- Envío de la cola --------------------------------------------------------------

    /** Envía las operaciones pendientes en lotes, en orden. */
    fun flush() {
        if (flushing || signedOut || unverified || replica.pendingCount == 0) return
        flushing = true
        scope.launch {
            try {
                flushNow()
            } finally {
                flushing = false
                _pending.value = replica.pendingCount
            }
        }
    }

    /** Envía la cola entera (también desde WorkManager). Devuelve `false` si quedó pendiente por falta de red. */
    suspend fun flushNow(): Boolean {
        while (!signedOut && !unverified) {
            // Sin aceptar los términos el servidor rechaza el lote entero: la cola espera a que se acepten
            if (termsPending.value) return false
            val batch = replica.nextBatch()
            if (batch.isEmpty()) return true
            try {
                val response = api.ops(batch)
                onReachable()
                settle(batch, response.results)
            } catch (e: ApiException.Unauthorized) {
                signedOutByServer()
                return false
            } catch (e: ApiException) {
                if (e.isTransient) {
                    setConnection(Connection.Offline)
                    scheduleRetry()
                    return false
                }
                // Faltan por aceptar los términos (han cambiado): no es un rechazo de estos cambios, que
                // se quedan en la cola; la cuenta ya se está comprobando (Api.onTermsRequired)
                if (e.isTermsRequired) return false
                // El lote entero no es válido (no debería ocurrir): se descarta para no bloquear la cola
                settle(batch, batch.map { OpResult(it.opId, "rejected", error = OpError("validation", e.message ?: "")) })
            }
        }
        return false
    }

    private fun settle(batch: List<WireOp>, results: List<OpResult>) {
        val notices = apply { settle(batch, results) }
        notices.forEach { emit(Event.Notice(it)) }
    }

    // ---- Sincronización ------------------------------------------------------------------

    /** Pide los cambios desde el cursor en segundo plano. */
    fun sync() {
        if (signedOut || unverified) return
        if (syncing) {
            syncAgain = true
            return
        }
        scope.launch {
            try {
                syncNow()
                onReachable()
            } catch (e: ApiException.Unauthorized) {
                signedOutByServer()
            } catch (e: ApiException) {
                if (e.isTransient) {
                    setConnection(Connection.Offline)
                    scheduleRetry()
                }
            }
        }
    }

    suspend fun syncNow() {
        if (syncing) {
            syncAgain = true
            return
        }
        syncing = true
        try {
            syncPages()
        } finally {
            syncing = false
            if (syncAgain) {
                syncAgain = false
                sync()
            }
        }
    }

    private suspend fun syncPages() {
        if (replica.cursor == 0L) return bootstrap()
        while (true) {
            val page = try {
                api.delta(replica.cursor)
            } catch (e: ApiException.Http) {
                if (e.status == 410) return bootstrap()
                throw e
            }
            val boards = mutableListOf<String>()
            val fresh = apply {
                val fresh = mutableListOf<AppNotification>()
                for (item in page.changes) {
                    val isNew = item.entity == "notification" && item.op == "upsert" && item.id !in notifications
                    for (followup in applyChange(item)) {
                        if (followup is Replica.Followup.LoadBoard) boards += followup.boardId
                    }
                    if (isNew) notifications[item.id]?.let { fresh += it }
                }
                setCursor(page.cursor)
                fresh
            }
            fresh.filter { it.readAt == null }.forEach { emit(Event.Notification(it)) }
            boards.forEach(::loadBoardInBackground)
            if (!page.hasMore) break
        }
        loadMissingBoards()
    }

    /** Descarga un tablero (contenido completo) para tenerlo disponible sin conexión. */
    suspend fun loadBoard(boardId: String) {
        val data = api.bootstrapBoard(boardId)
        apply { applyBoard(data) }
    }

    fun loadBoardInBackground(boardId: String) {
        scope.launch {
            try {
                loadBoard(boardId)
            } catch (e: ApiException.Http) {
                if (e.status == 404) this@Session.apply { purgeBoard(boardId) }
            } catch (_: ApiException) {
            }
        }
    }

    /**
     * Descarta en segundo plano una importación de Trello sin confirmar (y su fichero en el
     * servidor), aunque se haya cerrado ya la pantalla. Si falla, el servidor la purga al día.
     */
    fun discardImport(id: String) {
        scope.launch {
            try {
                api.discardImport(id)
            } catch (_: ApiException) {
            }
        }
    }

    private fun loadMissingBoards() {
        val boards = replica.boardsToLoad()
        if (boards.isEmpty()) return
        scope.launch {
            for (board in boards) {
                if (board in replica.loadedBoards) continue
                try {
                    loadBoard(board)
                } catch (e: ApiException) {
                    if (e.isTransient) return@launch
                }
            }
        }
    }

    fun loadNotifications() {
        scope.launch {
            runCatching { api.notifications() }.getOrNull()?.let { items -> this@Session.apply { setNotifications(items) } }
        }
    }

    /** Marca como leídos un aviso o todos (`null`). Sin conexión, se le dice al servidor al volver. */
    fun markRead(id: String?) {
        val ids = apply { markRead(id) }
        if (signedOut || unverified) return
        scope.launch { sendRead(id, ids) }
    }

    /** Dice al servidor que [ids] están leídos ([id] `null`: todos de una vez). `false` si no hay conexión. */
    private suspend fun sendRead(id: String?, ids: List<String>): Boolean {
        try {
            api.readNotification(id)
        } catch (e: ApiException) {
            // Sin conexión quedan pendientes y se reintenta como la cola (onReachable)
            if (e.isTransient) {
                setConnection(Connection.Offline)
                scheduleRetry()
                return false
            }
            // Si el aviso ya no existe, no hay nada que reenviar
        }
        replica.readsSent(ids)
        return true
    }

    /**
     * Descarta un aviso o todos (`null`): desaparecen al momento y se borran en el servidor. Si la
     * petición falla vuelven a aparecer y se lanza el error; hace falta conexión, no se reintenta.
     * Devuelve los ids descartados. La petición va en el ámbito de la sesión, para que los avisos
     * vuelvan aunque quien llama ya no esté.
     */
    suspend fun dismissNotifications(id: String?): List<String> {
        if (signedOut || unverified) return emptyList()
        val removed = apply { dismissNotifications(id) }
        if (removed.isEmpty()) return emptyList()
        val ids = removed.map { it.id }
        val error = scope.async {
            val error = try {
                api.dismissNotification(id)
                null
            } catch (e: ApiException) {
                // Si el aviso ya no existe en el servidor, descartado está
                if (e is ApiException.Http && e.status == 404 && e.fromApi) null else e
            }
            if (error == null) {
                replica.dismissalSent(ids)
            } else {
                this@Session.apply { restoreNotifications(removed) }
                if (error.isTransient) {
                    setConnection(Connection.Offline)
                    scheduleRetry()
                }
            }
            error
        }.await()
        if (error != null) throw error
        return ids
    }

    /** Reenvía los avisos leídos sin conexión. */
    private fun sendPendingReads() {
        val ids = replica.pendingReads.toList()
        if (ids.isEmpty() || signedOut || unverified) return
        scope.launch {
            for (id in ids) {
                if (!sendRead(id, listOf(id))) break
            }
        }
    }

    /**
     * Acepta o rechaza la invitación de un aviso. Al aceptar la de un tablero, devuelve su id, ya
     * en la réplica. El servidor deja el aviso leído y con la respuesta.
     */
    suspend fun answerInvitation(id: String, accept: Boolean): String? {
        val boardId = try {
            api.answerInvitation(id, accept)
        } catch (e: ApiException) {
            // Puede que ya se hubiera respondido desde otro sitio o que la retirasen
            sync()
            throw e
        }
        try {
            syncNow()
            if (boardId != null && boardId !in replica.boards) loadBoard(boardId)
        } catch (e: ApiException) {
            // La respuesta ya está dada: lo que falta llega con la próxima sincronización
            if (!e.isTransient) throw e
            sync()
            return null
        }
        return boardId
    }

    fun loadComments(cardId: String) {
        scope.launch {
            runCatching { api.comments(cardId) }.getOrNull()?.let { comments -> this@Session.apply { setComments(cardId, comments) } }
        }
    }

    // ---- Conexión --------------------------------------------------------------------------

    private fun onReachable() {
        retryDelay = 1_000L
        if (_connection.value != Connection.Online) {
            setConnection(Connection.Online)
            // Si la app arrancó sin llegar al servidor, el tiempo real ni se creó (no había
            // configuración) y el aviso de red disponible no llega si lo que faltaba era el
            // servidor y no la red del dispositivo: se arranca en cuanto el servidor responde
            if (foreground && realtime == null) startRealtime()
            flush()
            sendSavedSearches()
            sendPendingReads()
            restartPresence()
        }
    }

    private fun scheduleRetry() {
        if (retryJob?.isActive == true || signedOut) return
        val wait = retryDelay
        retryDelay = (retryDelay * 2).coerceAtMost(60_000L)
        retryJob = scope.launch {
            delay(wait)
            flush()
            sync()
            sendSavedSearches()
        }
        // Aunque se cierre la app, WorkManager enviará la cola al volver la red
        SyncWorker.enqueueWhenOnline(context)
    }

    /** Reintenta al momento (volvió la red, el usuario lo pide o la app vuelve a primer plano). */
    fun retryNow() {
        retryJob?.cancel()
        retryJob = null
        retryDelay = 1_000L
        if (foreground && realtime == null) startRealtime()
        flush()
        sync()
        sendSavedSearches()
    }

    private fun startRealtime() {
        if (realtime != null || signedOut || unverified) return
        val userId = replica.me?.id ?: return
        scope.launch {
            if (config == null) loadConfig()
            val settings = config?.realtime ?: return@launch
            if (realtime != null || !foreground) return@launch
            realtime = Realtime(httpClient, settings, userId, api) { event -> scope.launch { onRealtime(event) } }
                .also { it.start(scope) }
        }
    }

    private fun onRealtime(event: Realtime.Event) {
        when (event) {
            is Realtime.Event.Change -> {
                val item = event.item
                val isNew = item.entity == "notification" && item.op == "upsert" && item.id !in replica.notifications
                val followups = apply { applyChange(item) }
                for (followup in followups) {
                    when (followup) {
                        Replica.Followup.Sync -> sync()
                        is Replica.Followup.LoadBoard -> loadBoardInBackground(followup.boardId)
                    }
                }
                if (isNew) replica.notifications[item.id]?.takeIf { it.readAt == null }?.let { emit(Event.Notification(it)) }
            }
            is Realtime.Event.Connected -> {
                onReachable()
                setConnection(Connection.Online)
                // Tras (re)conectar se recupera lo que se haya perdido
                sync()
                flush()
            }
            is Realtime.Event.Presence -> setViewers(event.boardId, event.viewers)
            Realtime.Event.Disconnected -> Unit
            Realtime.Event.Unauthorized -> signedOutByServer()
        }
    }

    // ---- Fin de la sesión ----------------------------------------------------------------------

    private fun stop() {
        realtime?.stop()
        realtime = null
        presenceJob?.cancel()
        presenceJob = null
        retryJob?.cancel()
        periodicJob?.cancel()
        networkCallback?.let { runCatching { context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        networkCallback = null
    }

    /** El servidor ya no acepta la sesión (revocada o caducada). */
    private fun signedOutByServer() {
        if (signedOut) return
        signedOut = true
        stop()
        emit(Event.SignedOut)
    }

    /**
     * Cierra la sesión: borra primero los datos locales (no deben quedar aunque falle la red)
     * y después revoca la sesión en el servidor.
     */
    suspend fun logout() {
        signedOut = true
        stop()
        apply { reset() }
        clearCaches()
        emit(Event.SignedOut)
        withTimeoutOrNull(5_000) { runCatching { api.logout() } }
    }

    /** Imágenes y ficheros descargados de la cuenta, también las miniaturas y avatares de Coil. */
    private suspend fun clearCaches() {
        backgrounds.clear()
        covers.clear()
        textImages.clear()
        openedFiles.clear()
        runCatching {
            val loader = SingletonImageLoader.get(context)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
    }

    /** De qué servidor es la réplica guardada (no es secreto: la dirección ya está en los ajustes). */
    private val origin = context.getSharedPreferences("replica_origin", Context.MODE_PRIVATE)

    private companion object {
        const val KEY_SERVER = "server"
        /** Cada cuánto se pide `/sync` en primer plano aunque el tiempo real esté conectado. */
        const val PERIODIC_SYNC_MS = 5 * 60_000L
        /** Sin conexión, cada cuánto se vuelve a avisar de que se ve el tablero. */
        const val PRESENCE_RETRY_MS = 30_000L
    }
}
