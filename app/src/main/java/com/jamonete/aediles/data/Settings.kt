package com.jamonete.aediles.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

/** Preferencias del dispositivo (no son secretas: la sesión va en [SecureStore]). */
class Settings(private val context: Context) {
    private val serverKey = stringPreferencesKey("server_url")
    private val notificationsKey = booleanPreferencesKey("device_notifications")
    private val tintBoardsKey = booleanPreferencesKey("tint_boards")

    val notifications: Flow<Boolean> = context.dataStore.data.map { it[notificationsKey] ?: true }

    /** Teñir la interfaz con el fondo del tablero que se ve (desactivado por defecto). */
    val tintBoards: Flow<Boolean> = context.dataStore.data.map { it[tintBoardsKey] ?: false }
    suspend fun setTintBoards(value: Boolean) = context.dataStore.edit { it[tintBoardsKey] = value }

    suspend fun server(): String? = context.dataStore.data.first()[serverKey]
    suspend fun setServer(value: String) = context.dataStore.edit { it[serverKey] = value }
    suspend fun notificationsEnabled(): Boolean = notifications.first()
    suspend fun setNotifications(value: Boolean) = context.dataStore.edit { it[notificationsKey] = value }
}
