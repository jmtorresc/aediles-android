package com.jamonete.aediles

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.data.StoredSession
import com.jamonete.aediles.data.Tokens
import com.jamonete.aediles.core.AppJson
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** La sesión: qué sale hacia el servidor y cuándo. */
@RunWith(AndroidJUnit4::class)
class SessionTest {
    private lateinit var server: MockWebServer
    private val requests = CopyOnWriteArrayList<String>()

    @Before fun start() {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: "")
                    return when (request.url.encodedPath) {
                        "/api/v1/me" -> MockResponse(body = """{"data":{"id":"u2","name":"Berta"}}""")
                        "/api/v1/sync/bootstrap" -> MockResponse(body = """{"cursor":7,"me":{"id":"u2","name":"Berta"}}""")
                        "/api/v1/notifications" -> MockResponse(body = """{"data":[]}""")
                        else -> MockResponse(code = 404, body = """{"message":"Not found"}""")
                    }
                }
            }
            start()
        }
    }

    @After fun stop() { server.close() }

    @Test
    fun `tras iniciar sesión con otra cuenta no sale nada de la réplica anterior`() = runBlocking {
        // La réplica de Ana, con un cambio sin enviar, quedó en el dispositivo al caducar su sesión
        val replica = Replica().apply {
            load(emptyList(), emptyList(), mapOf("cursor" to "5", "me" to """{"id":"u1","name":"Ana"}"""))
            createCard(Replica.Place.Inbox, "De Ana")
            takeChanges()
        }
        assertEquals(1, replica.pendingCount)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val stored = StoredSession(server.url("/").toString(), "android-client", Tokens("a2", "r2", System.currentTimeMillis() / 1000 + 3600))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val session = Session(context, stored, replica, OkHttpClient(), scope, unverified = true) { }
        try {
            // La aplicación está en primer plano al volver del navegador: aún no se sabe de quién es la cuenta
            session.onForeground()
            session.flush()
            session.sync()
            assertFalse(session.flushNow())
            delay(300)
            assertEquals(emptyList<String>(), requests.toList())

            session.connectToServer(freshLogin = true)
            assertEquals("/api/v1/me", requests.first())
            assertEquals("u2", replica.me?.id)
            assertEquals(0, replica.pendingCount)
            delay(300)
            // Ni la cola de Ana ni su cursor han llegado al servidor con el token de Berta
            assertTrue(requests.toString(), requests.none { it.startsWith("/api/v1/sync/ops") || "cursor=5" in it })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `un aviso descartado vuelve si el servidor no lo borra`() = runBlocking {
        val refuse = AtomicBoolean(true)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request.method + " " + request.url.encodedPath
                return if (refuse.get()) MockResponse(code = 403, body = """{"message":"No puedes"}""") else MockResponse(code = 204)
            }
        }
        val replica = Replica().apply {
            load(emptyList(), emptyList(), mapOf("cursor" to "5", "me" to """{"id":"u1","name":"Ana"}"""))
            setNotifications(
                listOf("n1", "n2").map { AppJson.parseToJsonElement("""{"id":"$it","type":"card.comment"}""").jsonObject },
            )
            takeChanges()
        }
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val stored = StoredSession(server.url("/").toString(), "android-client", Tokens("a1", "r1", System.currentTimeMillis() / 1000 + 3600))
        val session = Session(ApplicationProvider.getApplicationContext<Context>(), stored, replica, OkHttpClient(), scope) { }
        try {
            try {
                session.dismissNotifications("n1")
                fail("Debería fallar")
            } catch (e: ApiException) {
                assertEquals("No puedes", e.message)
            }
            assertEquals(setOf("n1", "n2"), replica.notifications.keys)
            refuse.set(false)
            assertEquals(listOf("n1"), session.dismissNotifications("n1"))
            assertEquals(listOf("n2"), session.dismissNotifications(null))
            assertTrue(replica.notifications.isEmpty())
            assertEquals(
                listOf("DELETE /api/v1/notifications/n1", "DELETE /api/v1/notifications/n1", "DELETE /api/v1/notifications"),
                requests.toList(),
            )
        } finally {
            scope.cancel()
        }
    }

    /** Espera (como mucho 5 s) a que lo que va en segundo plano llegue a [done]. */
    private suspend fun until(done: () -> Boolean) {
        repeat(100) {
            if (done()) return
            delay(50)
        }
    }

    @Test
    fun `sin aceptar los términos la cola no se descarta y se envía al aceptarlos`() = runBlocking {
        // El servidor: los términos han cambiado y la cuenta aún no ha aceptado los nuevos
        val accepted = AtomicBoolean(true)
        val sent = CopyOnWriteArrayList<String>()
        fun account() = """{"id":"u1","name":"Ana","terms_accepted":${accepted.get()},"blocked_user_ids":[]}"""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                requests += request.method + " " + path
                return when (path) {
                    "/api/v1/config" -> MockResponse(body = """{"realtime":{"key":"k","host":"localhost","port":1,"scheme":"http"},"terms_version":"2026-12-25","terms_url":"https://a.example/terminos"}""")
                    "/api/v1/me" -> MockResponse(body = """{"data":${account()}}""")
                    "/api/v1/me/terms" -> {
                        accepted.set(true)
                        MockResponse(body = """{"data":${account()}}""")
                    }
                    "/api/v1/sync" -> MockResponse(body = """{"changes":[],"cursor":5,"has_more":false}""")
                    "/api/v1/sync/ops" -> if (!accepted.get()) {
                        MockResponse(code = 403, body = """{"code":"terms_required","message":"Acepta los términos de uso."}""")
                    } else {
                        val ops = AppJson.parseToJsonElement(request.body!!.utf8()).jsonObject.getValue("ops").jsonArray
                        val results = ops.joinToString(",") { op ->
                            val id = op.jsonObject.getValue("op_id").jsonPrimitive.content
                            sent += id
                            """{"op_id":"$id","status":"applied"}"""
                        }
                        MockResponse(body = """{"results":[$results],"cursor":6}""")
                    }
                    "/api/v1/notifications" -> MockResponse(body = """{"data":[]}""")
                    else -> MockResponse(code = 404, body = """{"message":"Not found"}""")
                }
            }
        }
        val replica = Replica().apply {
            load(emptyList(), emptyList(), mapOf("cursor" to "5", "me" to """{"id":"u1","name":"Ana"}"""))
        }
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val stored = StoredSession(server.url("/").toString(), "android-client", Tokens("a1", "r1", System.currentTimeMillis() / 1000 + 3600))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val session = Session(context, stored, replica, OkHttpClient(), scope) { }
        try {
            session.connectToServer(freshLogin = false)
            // Con los términos aceptados no hay puerta
            assertEquals(true, replica.me?.termsAccepted)
            assertFalse(session.termsPending.value)

            // Cambian los términos mientras se usa: la siguiente escritura se rechaza
            accepted.set(false)
            session.apply { createCard(Replica.Place.Inbox, "Pendiente") }
            until { session.termsPending.value }
            assertTrue(requests.toString(), "POST /api/v1/sync/ops" in requests)
            // Aparece la puerta y el cambio sigue en la cola, sin avisos de rechazo
            assertTrue(session.termsPending.value)
            assertEquals(false, replica.me?.termsAccepted)
            assertEquals(1, replica.pendingCount)
            assertTrue(replica.cards.values.any { it.title == "Pendiente" })

            // Mientras no se acepten, no se insiste contra el servidor
            val before = requests.count { it == "POST /api/v1/sync/ops" }
            assertFalse(session.flushNow())
            session.flush()
            delay(200)
            assertEquals(before, requests.count { it == "POST /api/v1/sync/ops" })
            assertEquals(1, replica.pendingCount)

            // Al aceptar, con la versión de la configuración, sale lo que esperaba
            session.acceptTerms()
            assertFalse(session.termsPending.value)
            until { replica.pendingCount == 0 }
            assertEquals(0, replica.pendingCount)
            assertEquals(1, sent.size)
            assertTrue(replica.cards.values.any { it.title == "Pendiente" })
        } finally {
            scope.cancel()
        }
    }
}
