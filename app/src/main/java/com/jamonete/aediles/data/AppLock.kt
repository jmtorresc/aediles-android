package com.jamonete.aediles.data

import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Bloqueo de la aplicación con la huella, la cara o el PIN del dispositivo (Ajustes). Con él
 * activado, Aediles se bloquea al arrancar y al volver tras [LOCK_AFTER_MS] en segundo plano, y no
 * enseña nada hasta desbloquearla. Sin bloqueo de pantalla en el dispositivo no hay con qué
 * desbloquear: entonces no se bloquea.
 *
 * La preferencia va en SharedPreferences (no en DataStore) para leerla al momento al arrancar,
 * antes de que se vea nada.
 */
class AppLock(private val context: Context) {
    private val prefs = context.getSharedPreferences("app_lock", Context.MODE_PRIVATE)
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    val enabled: StateFlow<Boolean> = _enabled
    private val _locked = MutableStateFlow(_enabled.value && available())
    val locked: StateFlow<Boolean> = _locked

    /** Sube cada vez que se bloquea: la actividad pide desbloquear una vez por bloqueo. */
    var lockCount: Int = if (_locked.value) 1 else 0
        private set
    private var backgroundAt: Long? = null

    /** El dispositivo tiene bloqueo de pantalla (PIN, patrón, contraseña o biometría). */
    fun available(): Boolean = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun setEnabled(value: Boolean) {
        prefs.edit { putBoolean(KEY_ENABLED, value) }
        _enabled.value = value
        if (!value) _locked.value = false
    }

    /**
     * Desactivar el bloqueo exige desbloquear antes: la aplicación se bloquea y, si quien la tiene
     * en la mano se identifica, el bloqueo queda desactivado. Si no, sigue como estaba.
     */
    fun requestDisable() {
        if (!_enabled.value || !available()) return setEnabled(false)
        disabling = true
        if (!_locked.value) {
            lockCount++
            _locked.value = true
        }
    }
    private var disabling = false

    fun onBackground() {
        disabling = false
        backgroundAt = SystemClock.elapsedRealtime()
    }

    fun onForeground() {
        val since = backgroundAt ?: return
        backgroundAt = null
        if (shouldLock(_enabled.value && available(), SystemClock.elapsedRealtime() - since) && !_locked.value) {
            lockCount++
            _locked.value = true
        }
    }

    fun unlock() {
        if (disabling) {
            disabling = false
            return setEnabled(false)
        }
        _locked.value = false
    }

    companion object {
        /** Bloqueo activado y con qué desbloquear: lo consultan las notificaciones, sin el grafo. */
        fun protects(context: Context): Boolean =
            context.getSharedPreferences("app_lock", Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false) &&
                context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

        /** Tiempo en segundo plano a partir del cual se vuelve a pedir desbloquear. */
        const val LOCK_AFTER_MS = 3 * 60_000L
        private const val KEY_ENABLED = "enabled"

        /** Si toca bloquear al volver tras [awayMs] en segundo plano. */
        fun shouldLock(active: Boolean, awayMs: Long): Boolean = active && awayMs >= LOCK_AFTER_MS
    }
}
