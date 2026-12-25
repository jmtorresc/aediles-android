package com.jamonete.aediles

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.AedilesDatabase
import com.jamonete.aediles.data.AppLock
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Notifier
import com.jamonete.aediles.data.RoomReplicaStore
import com.jamonete.aediles.data.SecureStore
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.data.Settings
import com.jamonete.aediles.data.StoredSession
import com.jamonete.aediles.data.SyncWorker
import com.jamonete.aediles.data.httpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Dependencias de la aplicación (inyección manual: un solo módulo, sin procesadores extra) y
 * estado global de la sesión. Todo se usa desde el hilo principal.
 */
class AppGraph(val app: Application) {
    // Red de seguridad: un fallo inesperado en segundo plano (sincronización, tiempo real) no
    // cierra la aplicación. Se registra sin su mensaje, que puede llevar datos de la respuesta
    private val unexpected = CoroutineExceptionHandler { _, error -> logUnexpected(error) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + unexpected)
    val http = httpClient()
    val secure = SecureStore(app)
    val settings = Settings(app)
    val appLock = AppLock(app)
    private val store = RoomReplicaStore(AedilesDatabase.open(app))
    val replica = Replica(store)
    private var replicaLoaded = false
    private val startLock = Mutex()

    sealed interface State {
        data object Loading : State
        /** Sin sesión: bienvenida e inicio de sesión (con un motivo si la anterior terminó). */
        data class SignedOut(val reason: Reason? = null) : State
        data class Ready(val session: Session) : State
        /** Primera vez sin conexión: no hay datos que mostrar todavía. */
        data class Failed(val message: String?) : State
    }

    enum class Reason { Expired, Explicit }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state
    private var eventsJob: Job? = null
    @Volatile var inForeground = false; private set

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                inForeground = true
                appLock.onForeground()
                (state.value as? State.Ready)?.session?.onForeground()
            }

            override fun onStop(owner: LifecycleOwner) {
                inForeground = false
                appLock.onBackground()
                (state.value as? State.Ready)?.session?.onBackground()
            }
        })
    }

    private fun storedSession(): StoredSession? =
        secure.read(SESSION)?.let { runCatching { AppJson.decodeFromString(StoredSession.serializer(), it) }.getOrNull() }

    private fun saveSession(session: StoredSession?) =
        secure.write(SESSION, session?.let { AppJson.encodeToString(StoredSession.serializer(), it) })

    /** Arranque: carga la réplica guardada y, si hay sesión, la abre. */
    fun start() {
        scope.launch {
            ensureSession()
            if (_state.value == State.Loading) _state.value = State.SignedOut()
        }
    }

    /** La sesión actual, abriéndola si hace falta (también desde WorkManager y notificaciones). */
    suspend fun ensureSession(): Session? = startLock.withLock {
        (state.value as? State.Ready)?.let { return it.session }
        if (!replicaLoaded) {
            val (entities, ops, meta) = store.load()
            replica.load(entities, ops, meta)
            replicaLoaded = true
        }
        val stored = storedSession() ?: return null
        // Si la aplicación se cerró antes de comprobar la cuenta, se comprueba ahora
        open(stored, freshLogin = secure.read(UNVERIFIED) != null)
    }

    /** La sesión ya abierta, sin esperar a la red (null si aún no lo está). */
    fun readySession(): Session? = (state.value as? State.Ready)?.session

    /** Espera a que la réplica y la cola estén guardadas en Room. */
    suspend fun awaitStored() = store.awaitIdle()

    /** Tras iniciar sesión en el navegador. */
    fun signedIn(stored: StoredSession) {
        saveSession(stored)
        secure.write(UNVERIFIED, "1")
        scope.launch { startLock.withLock { open(stored, freshLogin = true) } }
    }

    private suspend fun open(stored: StoredSession, freshLogin: Boolean): Session? {
        // Tras iniciar sesión, la réplica y la cola que hubiera pueden ser de otra cuenta: la sesión
        // no envía ni pide nada hasta comprobarlo (Session.connectToServer)
        val session = Session(app, stored, replica, http, scope, unverified = freshLogin) { tokens ->
            // Cada rotación de tokens se guarda cifrada; sin tokens, la sesión ya no vale
            scope.launch { saveSession(tokens?.let { stored.copy(tokens = it) }) }
        }
        session.api.language = language()
        eventsJob?.cancel()
        eventsJob = scope.launch {
            session.events.collect { event ->
                when (event) {
                    is Session.Event.Notification -> if (!inForeground && settings.notificationsEnabled()) {
                        Notifier.post(app, event.notification)
                    }
                    Session.Event.SignedOut -> onSignedOut(session)
                    else -> Unit
                }
            }
        }
        val hasData = session.hasLocalData && !freshLogin
        if (hasData) _state.value = State.Ready(session)
        if (inForeground) session.onForeground()
        try {
            session.connectToServer(freshLogin)
            _state.value = State.Ready(session)
            SyncWorker.schedulePeriodic(app)
            if (freshLogin) {
                secure.write(UNVERIFIED, null)
                runCatching { session.api.registerDevice(deviceLabel()) }
            }
        } catch (e: ApiException.Unauthorized) {
            saveSession(null)
            _state.value = State.SignedOut(Reason.Expired)
            return null
        } catch (e: ApiException) {
            // Sin comprobar la cuenta no se trabaja con la réplica que había: se reintenta
            if (e.isTransient && session.hasLocalData && !freshLogin) {
                _state.value = State.Ready(session)
                session.startOffline()
            } else {
                _state.value = State.Failed(e.message)
                return null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // Un fallo inesperado al abrir no deja la pantalla de bienvenida para siempre: como sin
            // conexión, se trabaja con lo guardado (y se reintenta) o se ofrece reintentar
            logUnexpected(e)
            if (session.hasLocalData && !freshLogin) {
                _state.value = State.Ready(session)
                session.startOffline()
            } else {
                _state.value = State.Failed(null)
                return null
            }
        }
        return session
    }

    private fun onSignedOut(session: Session) {
        val current = (state.value as? State.Ready)?.session
        if (current != null && current !== session) return
        val explicit = explicitSignOut
        explicitSignOut = false
        saveSession(null)
        SyncWorker.cancelAll(app)
        Notifier.cancelAll(app)
        _state.value = State.SignedOut(if (explicit) Reason.Explicit else Reason.Expired)
    }

    private var explicitSignOut = false

    /** Cierra la sesión: borra los datos locales y revoca la sesión en el servidor. */
    fun signOut() {
        val session = (state.value as? State.Ready)?.session
        if (session == null) {
            // Desde la pantalla de «no se ha podido conectar» no hay sesión abierta que cerrar: se
            // olvidan sus tokens. Lo guardado se queda, como al caducar, por si vuelve a entrar la
            // misma cuenta; si entra otra, se borra antes de usarlo (Session.connectToServer)
            if (state.value is State.Failed) {
                saveSession(null)
                SyncWorker.cancelAll(app)
                _state.value = State.SignedOut(Reason.Explicit)
            }
            return
        }
        explicitSignOut = true
        scope.launch { session.logout() }
    }

    /** Reintenta abrir la sesión (tras un fallo la primera vez). */
    fun retry() {
        _state.value = State.Loading
        start()
    }

    fun language(): String = if (app.resources.configuration.locales[0].language == "es") "es" else "en"

    private fun deviceLabel() = app.getString(R.string.device_name, "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")

    private fun logUnexpected(error: Throwable) {
        val where = error.stackTrace.take(8).joinToString("\n") { "    at $it" }
        android.util.Log.e("Aediles", "Fallo inesperado: ${error.javaClass.name}\n$where")
    }

    private companion object {
        const val SESSION = "session"
        /** Marca de que la cuenta de la sesión guardada aún no se ha comprobado con la réplica. */
        const val UNVERIFIED = "unverified"
    }
}
