package com.jamonete.aediles.data

import com.jamonete.aediles.BuildConfig
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.ChangeItem
import com.jamonete.aediles.core.PresenceViewer
import com.jamonete.aediles.core.RealtimeConfig
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Tiempo real con Laravel Reverb (protocolo Pusher 7): un único canal privado por usuario,
 * `private-user.{id}`, autorizado con el token de la API (docs/sincronizacion.md#tiempo-real).
 * Se mantiene solo mientras la aplicación está en primer plano; se reconecta con espera
 * creciente y, tras cada reconexión, quien lo usa pide `/sync`.
 */
class Realtime(
    private val http: OkHttpClient,
    private val config: RealtimeConfig,
    private val userId: String,
    private val api: Api,
    private val onEvent: (Event) -> Unit,
) {
    sealed interface Event {
        data class Connected(val reconnected: Boolean) : Event
        data object Disconnected : Event
        data object Unauthorized : Event
        data class Change(val item: ChangeItem) : Event
        /** Quién ve un tablero ahora (docs/sincronizacion.md#presencia). */
        data class Presence(val boardId: String, val viewers: List<PresenceViewer>) : Event
    }

    private sealed interface Frame {
        data class Text(val text: String) : Frame
        data object Closed : Frame
    }

    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch { loop() }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private val url: String
        get() {
            val scheme = if (config.scheme == "https") "wss" else "ws"
            return "$scheme://${config.host}:${config.port}/app/${config.key}?protocol=7&client=aediles-android&version=${BuildConfig.VERSION_NAME}&flash=false"
        }

    private suspend fun CoroutineScope.loop() {
        var connectedBefore = false
        var delayMs = 1_000L
        while (isActive) {
            val outcome = session(connectedBefore) { connectedBefore = true; delayMs = 1_000L }
            onEvent(Event.Disconnected)
            if (outcome == Outcome.Stop) return
            delay(delayMs + Random.nextLong(delayMs / 2 + 1))
            delayMs = (delayMs * 2).coerceAtMost(60_000L)
        }
    }

    private enum class Outcome { Retry, Stop }

    private suspend fun session(connectedBefore: Boolean, onConnected: () -> Unit): Outcome {
        val frames = Channel<Frame>(Channel.UNLIMITED)
        val socket = http.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) { frames.trySend(Frame.Text(text)) }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { frames.trySend(Frame.Closed) }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { frames.trySend(Frame.Closed) }
            },
        )
        var activityTimeout = 30_000L
        var waitingPong = false
        val channel = "private-user.$userId"
        try {
            while (true) {
                val frame = withTimeoutOrNull(activityTimeout) { frames.receive() }
                if (frame == null) {
                    // Sin actividad: se comprueba que el servidor sigue ahí
                    if (waitingPong) return Outcome.Retry
                    waitingPong = true
                    socket.send(buildJsonObject { put("event", "pusher:ping"); put("data", JsonObject(emptyMap())) }.toString())
                    continue
                }
                waitingPong = false
                if (frame is Frame.Closed) return Outcome.Retry
                val json = runCatching { AppJson.parseToJsonElement((frame as Frame.Text).text).jsonObject }.getOrNull() ?: continue
                val event = json["event"]?.jsonPrimitive?.contentOrNull
                // `data` llega como texto JSON dentro del JSON
                val data = json["data"]?.let { element ->
                    if (element is JsonPrimitive && element.isString) runCatching { AppJson.parseToJsonElement(element.content).jsonObject }.getOrNull()
                    else element as? JsonObject
                }
                when (event) {
                    "pusher:connection_established" -> {
                        data?.get("activity_timeout")?.jsonPrimitive?.intOrNull?.let { activityTimeout = it.coerceIn(10, 120) * 1000L }
                        val socketId = data?.get("socket_id")?.jsonPrimitive?.contentOrNull ?: return Outcome.Retry
                        val auth = try {
                            api.broadcastingAuth(socketId, channel)
                        } catch (e: ApiException.Unauthorized) {
                            onEvent(Event.Unauthorized)
                            return Outcome.Stop
                        } catch (e: ApiException) {
                            return Outcome.Retry
                        }
                        socket.send(
                            buildJsonObject {
                                put("event", "pusher:subscribe")
                                put("data", buildJsonObject { put("auth", auth); put("channel", channel) })
                            }.toString(),
                        )
                    }
                    "pusher_internal:subscription_succeeded" -> {
                        onEvent(Event.Connected(reconnected = connectedBefore))
                        onConnected()
                    }
                    "pusher:ping" -> socket.send(buildJsonObject { put("event", "pusher:pong"); put("data", JsonObject(emptyMap())) }.toString())
                    "pusher:error" -> {
                        val code = data?.get("code")?.jsonPrimitive?.intOrNull ?: 0
                        // 4000–4099: no reintentar
                        if (code in 4000..4099) return Outcome.Stop
                        return Outcome.Retry
                    }
                    "change" -> data?.let { runCatching { AppJson.decodeFromJsonElement(ChangeItem.serializer(), it) }.getOrNull() }
                        ?.let { onEvent(Event.Change(it)) }
                    "presence" -> data?.let { presence ->
                        val boardId = presence["board_id"]?.jsonPrimitive?.contentOrNull ?: return@let
                        val viewers = runCatching {
                            AppJson.decodeFromJsonElement(ListSerializer(PresenceViewer.serializer()), presence["viewers"] ?: return@let)
                        }.getOrNull() ?: return@let
                        onEvent(Event.Presence(boardId, viewers))
                    }
                }
            }
        } finally {
            socket.close(1000, null)
        }
    }
}
