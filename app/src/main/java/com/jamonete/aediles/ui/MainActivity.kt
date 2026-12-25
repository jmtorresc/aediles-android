package com.jamonete.aediles.ui

import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.jamonete.aediles.AedilesApplication
import com.jamonete.aediles.AppGraph
import com.jamonete.aediles.R
import com.jamonete.aediles.data.Notifier
import com.jamonete.aediles.data.SharedFiles
import com.jamonete.aediles.data.isApiId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Actividad única (Compose): pantalla de bienvenida del sistema mientras se abre la sesión,
 * de borde a borde, con gesto atrás predictivo. Recibe también las tarjetas que abren las
 * notificaciones, el texto, las fotos y los ficheros que se comparten con Aediles, pide desbloquear
 * si el bloqueo está activado (AppLock), y los
 * atajos del teclado físico (tabletas con teclado, DeX), que se listan en la ayuda de atajos del
 * sistema (Meta + /).
 */
class MainActivity : ComponentActivity() {
    private val incoming = mutableStateOf<Incoming?>(null)
    private val graph get() = (application as AedilesApplication).graph

    /** Bloqueo por el que ya se pidió desbloquear al volver (una vez por bloqueo). */
    private var promptedFor = 0
    private var prompting = false

    // Android 8 y 9 sin BiometricPrompt con PIN: la pantalla de confirmación del sistema
    private val confirmCredential = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        prompting = false
        if (result.resultCode == RESULT_OK) graph.appLock.unlock()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { graph.state.value == AppGraph.State.Loading }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            AedilesRoot(graph, incoming.value, onIncomingHandled = { incoming.value = null }, onUnlock = ::unlock)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Con el bloqueo activado, la vista previa en «Recientes» no enseña nada
                launch { graph.appLock.enabled.collect(::protectRecents) }
                // Al bloquearse con una sesión abierta, se pide desbloquear (una vez; luego, el botón)
                combine(graph.appLock.locked, graph.state) { locked, state -> locked && state is AppGraph.State.Ready }
                    .distinctUntilChanged()
                    .collect { needed ->
                        if (needed && promptedFor != graph.appLock.lockCount) {
                            promptedFor = graph.appLock.lockCount
                            unlock()
                        }
                    }
            }
        }
    }

    private fun protectRecents(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) {
            setRecentsScreenshotEnabled(!enabled)
        } else if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /** Pide la huella, la cara o el PIN del dispositivo para desbloquear Aediles. */
    private fun unlock() {
        val lock = graph.appLock
        if (prompting || !lock.locked.value) return
        // Sin bloqueo de pantalla no hay con qué desbloquear (AppLock ya no bloquea en ese caso)
        if (!lock.available()) return lock.unlock()
        prompting = true
        val title = getString(R.string.unlock_title)
        if (Build.VERSION.SDK_INT >= 29) {
            val builder = BiometricPrompt.Builder(this).setTitle(title).setSubtitle(getString(R.string.unlock_subtitle))
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            builder.build().authenticate(
                CancellationSignal(), mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        prompting = false
                        lock.unlock()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        // Cancelado o sin intentos: sigue bloqueada; el botón de la pantalla vuelve a pedirlo
                        prompting = false
                    }
                },
            )
        } else {
            @Suppress("DEPRECATION")
            val intent = getSystemService(KeyguardManager::class.java)?.createConfirmDeviceCredentialIntent(title, getString(R.string.unlock_subtitle))
            if (intent == null) {
                prompting = false
                lock.unlock()
            } else {
                confirmCredential.launch(intent)
            }
        }
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        val graph = (application as AedilesApplication).graph
        if (!event.isCtrlPressed || graph.state.value !is AppGraph.State.Ready) return super.onKeyShortcut(keyCode, event)
        incoming.value = when (keyCode) {
            KeyEvent.KEYCODE_F -> Incoming.Search
            KeyEvent.KEYCODE_N -> Incoming.QuickCapture
            KeyEvent.KEYCODE_COMMA -> Incoming.Settings
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_4 -> Incoming.Tab(keyCode - KeyEvent.KEYCODE_1)
            else -> return super.onKeyShortcut(keyCode, event)
        }
        return true
    }

    // Esc del teclado físico equivale a Atrás (cierra el panel de la tarjeta, vuelve atrás…), lo
    // traduzca o no el teclado: se atiende la pulsación entera para que no llegue repetida
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_ESCAPE) return super.onKeyDown(keyCode, event)
        event.startTracking()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_ESCAPE) return super.onKeyUp(keyCode, event)
        if (event.isTracking && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
        return true
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        fun ctrl(label: Int, key: Int) = KeyboardShortcutInfo(getString(label), key, KeyEvent.META_CTRL_ON)
        data += KeyboardShortcutGroup(
            getString(R.string.app_name),
            listOf(
                ctrl(R.string.search, KeyEvent.KEYCODE_F),
                ctrl(R.string.shortcut_new_card_long, KeyEvent.KEYCODE_N),
                ctrl(R.string.boards, KeyEvent.KEYCODE_1),
                ctrl(R.string.inbox, KeyEvent.KEYCODE_2),
                ctrl(R.string.planner, KeyEvent.KEYCODE_3),
                ctrl(R.string.notifications, KeyEvent.KEYCODE_4),
                ctrl(R.string.settings, KeyEvent.KEYCODE_COMMA),
            ),
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        // La actividad está exportada (lanzador y «Compartir»): cualquier aplicación puede
        // enviarle estos extras. Solo valen identificadores con forma de UUID; la tarjeta,
        // además, tiene que estar en la réplica (MainScreen) antes de abrirse
        val card = intent.getStringExtra(Notifier.EXTRA_CARD)?.takeIf(::isApiId)
        val notification = intent.getStringExtra(Notifier.EXTRA_NOTIFICATION)?.takeIf(::isApiId)
        notification?.let { Notifier.cancel(this, it) }
        val shared = if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            listOf(subject, text).filter { it.isNotBlank() }.joinToString("\n").take(2000)
        } else {
            ""
        }
        // Fotos y ficheros: solo direcciones content:// de otras aplicaciones (SharedFiles)
        val files = SharedFiles.fromIntent(this, intent)
        incoming.value = when {
            files.isNotEmpty() -> Incoming.ShareFiles(files.map(Uri::toString), shared)
            intent.action == Intent.ACTION_SEND && intent.type == "text/plain" -> Incoming.Share(shared)
            intent.action == ACTION_NEW_CARD -> Incoming.NewCard
            card != null -> Incoming.OpenCard(card, notification)
            notification != null && intent.getBooleanExtra(Notifier.EXTRA_INVITATION, false) -> Incoming.Tab(HomeTab.Notifications.ordinal)
            else -> incoming.value
        }
    }

    sealed interface Incoming {
        data class OpenCard(val cardId: String, val notificationId: String?) : Incoming
        data class Share(val text: String) : Incoming
        /** Fotos o ficheros compartidos (direcciones ya comprobadas) y el texto que los acompañe. */
        data class ShareFiles(val uris: List<String>, val text: String) : Incoming
        data object NewCard : Incoming
        data object QuickCapture : Incoming
        data object Search : Incoming
        data object Settings : Incoming
        /** Pestaña de la pantalla principal, por orden (MainScreen.HomeTab). */
        data class Tab(val index: Int) : Incoming
    }

    companion object {
        const val ACTION_NEW_CARD = "com.jamonete.aediles.NEW_CARD"
    }
}
