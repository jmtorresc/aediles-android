package com.jamonete.aediles

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.core.UserSummary
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.data.StoredSession
import com.jamonete.aediles.data.Tokens
import com.jamonete.aediles.ui.moderation.BlockDialog
import com.jamonete.aediles.ui.moderation.BlockedComment
import com.jamonete.aediles.ui.moderation.ReportDialog
import com.jamonete.aediles.ui.terms.TermsScreen
import com.jamonete.aediles.ui.theme.AedilesTheme
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Moderación en pantalla (docs/moderacion.md): la puerta de los términos, denunciar y bloquear. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class ModerationUiTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var server: MockWebServer
    private val requests = CopyOnWriteArrayList<String>()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val berta = UserSummary("019b0000-0000-7000-8000-000000000002", "Berta", "berta")
    private val comment = "019b0000-0000-7000-8000-000000000005"

    @Before fun start() {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.url.encodedPath
                    requests += request.method + " " + path + " " + (request.body?.utf8() ?: "")
                    return when {
                        path == "/api/v1/config" -> MockResponse(body = """{"realtime":{"key":"k","host":"localhost","port":1,"scheme":"http"},"terms_version":"2026-12-25","terms_url":"https://a.example/terminos","privacy_url":"https://a.example/privacidad"}""")
                        path == "/api/v1/me/terms" -> MockResponse(body = """{"data":{"id":"u1","name":"Ana","terms_accepted":true,"blocked_user_ids":[]}}""")
                        path == "/api/v1/reports" -> MockResponse(code = 201, body = """{"data":{"id":"r1","created_at":"2026-12-25T10:00:00+00:00"}}""")
                        path.startsWith("/api/v1/me/blocks/") -> MockResponse(body = """{"data":{"id":"${berta.id}","name":"Berta","username":"berta","avatar_url":null}}""")
                        else -> MockResponse(code = 404, body = """{"message":"Not found"}""")
                    }
                }
            }
            start()
        }
    }

    @After fun stop() {
        scope.cancel()
        server.close()
    }

    private fun session(): Session {
        val replica = Replica().apply {
            load(emptyList(), emptyList(), mapOf("cursor" to "5", "me" to """{"id":"u1","name":"Ana","terms_accepted":false}"""))
        }
        val stored = StoredSession(server.url("/").toString(), "android-client", Tokens("a1", "r1", System.currentTimeMillis() / 1000 + 3600))
        return Session(ApplicationProvider.getApplicationContext<Context>(), stored, replica, OkHttpClient(), scope) { }
    }

    @Test
    fun `la puerta de los términos enseña las reglas y, al aceptar, deja pasar`() {
        val session = session()
        compose.setContent { AedilesTheme("light") { TermsScreen(session, onSignOut = {}) } }
        compose.onNodeWithText("Before you start").assertExists()
        compose.onNodeWithText("What you write is yours, and only the people you share it with can see it.").assertExists()
        compose.onNodeWithText("No harassment, hate, sexual content or illegal activity.").assertExists()
        compose.onNodeWithText("You can report anything that breaks the rules and block anyone who bothers you.").assertExists()
        compose.onNodeWithText("Sign out").assertExists()
        compose.onNodeWithText("Accept and continue").performScrollTo().performClick()
        compose.waitUntil(10_000) { session.me?.termsAccepted == true }
        // Con la versión que da la configuración del servidor
        assertTrue(requests.toString(), """POST /api/v1/me/terms {"version":"2026-12-25"}""" in requests)
        // Ya con la configuración, los enlaces a las páginas del servidor
        compose.onNodeWithText("Read the terms of use").assertExists()
        compose.onNodeWithText("Privacy policy").assertExists()
    }

    @Test
    fun `denunciar un comentario pide un motivo y puede bloquear a quien lo escribió`() {
        val session = session()
        var sent: String? = null
        var closed = false
        compose.setContent {
            AedilesTheme("light") {
                ReportDialog(session, ReportSubject(ReportSubject.Type.Comment, comment, berta), onSent = { sent = it }, onDismiss = { closed = true })
            }
        }
        compose.onNodeWithText("Report comment").assertExists()
        compose.onNodeWithText("What's wrong?").assertExists()
        // Sin motivo no se puede enviar
        compose.onNodeWithText("Report").assertIsNotEnabled()
        compose.onNodeWithText("Harassment or threats").performClick()
        compose.onNodeWithText("Also block Berta").performScrollTo().performClick()
        compose.onNodeWithText("Report").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { closed }
        assertEquals("Report sent. Thanks for letting us know.", sent)
        assertTrue(requests.toString(), """POST /api/v1/reports {"subject_type":"comment","subject_id":"$comment","reason":"harassment"}""" in requests)
        assertTrue(requests.toString(), requests.any { it.startsWith("PUT /api/v1/me/blocks/${berta.id}") })
        // Y queda apuntada en la cuenta: sus comentarios se pliegan
        assertEquals(listOf(berta.id), session.me?.blockedUserIds)
    }

    @Test
    fun `bloquear pide confirmación y lo dice`() {
        val session = session()
        var message: String? = null
        compose.setContent { AedilesTheme("light") { BlockDialog(session, berta, onBlocked = { message = it }, onDismiss = {}) } }
        compose.onNodeWithText("Block Berta?").assertExists()
        compose.onNodeWithText("Block").performClick()
        compose.waitUntil(10_000) { message != null }
        assertEquals("You blocked Berta.", message)
        assertEquals(listOf(berta.id), session.me?.blockedUserIds)
    }

    @Test
    fun `el comentario de una persona bloqueada sale plegado hasta pedir verlo`() {
        var shown = false
        compose.setContent { AedilesTheme("light") { BlockedComment(onShow = { shown = true }) } }
        compose.onNodeWithText("Comment from a blocked person").assertExists()
        compose.onNodeWithContentDescription("Show the comment from a blocked person").performClick()
        assertTrue(shown)
    }
}
