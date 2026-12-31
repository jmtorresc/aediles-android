package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Attachment
import com.jamonete.aediles.core.Invitee
import com.jamonete.aediles.core.ReportReason
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.data.Api
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Tokens
import com.jamonete.aediles.data.isApiId
import com.jamonete.aediles.data.normalizeServer
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Cliente de la API: renovación de tokens (rotados por el servidor) y errores. */
class ApiTest {
    private lateinit var server: MockWebServer
    private val http = OkHttpClient()
    private val saved = mutableListOf<Tokens?>()

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.close() }

    private fun now() = System.currentTimeMillis() / 1000
    private fun api(tokens: Tokens) = Api(http, server.url("/"), "android-client", tokens) { saved += it }
    private fun tokenJson(access: String, refresh: String) =
        """{"token_type":"Bearer","expires_in":900,"access_token":"$access","refresh_token":"$refresh"}"""
    private val me = """{"data":{"id":"u1","name":"Ana"}}"""

    @Test
    fun `renueva antes de caducar y usa el token nuevo`() = runBlocking {
        server.enqueue(MockResponse(body = tokenJson("a2", "r2")))
        server.enqueue(MockResponse(body = me))
        val user = api(Tokens("a1", "r1", now() - 10)).me()
        assertEquals("Ana", user["name"]?.jsonPrimitive?.content)
        val refresh = server.takeRequest()
        assertEquals("/oauth/token", refresh.url.encodedPath)
        val form = refresh.body!!.utf8()
        assertTrue(form, "grant_type=refresh_token" in form && "refresh_token=r1" in form && "client_id=android-client" in form)
        assertEquals("Bearer a2", server.takeRequest().headers["Authorization"])
        // Los tokens nuevos se entregan para guardarlos (el servidor ya revocó los anteriores)
        assertEquals("a2" to "r2", saved.single()?.let { it.accessToken to it.refreshToken })
    }

    @Test
    fun `ante un 401 renueva una vez y repite la petición`() = runBlocking {
        server.enqueue(MockResponse(code = 401, body = """{"message":"Unauthenticated."}"""))
        server.enqueue(MockResponse(body = tokenJson("a2", "r2")))
        server.enqueue(MockResponse(body = me))
        api(Tokens("a1", "r1", now() + 3600)).me()
        assertEquals("Bearer a1", server.takeRequest().headers["Authorization"])
        assertEquals("/oauth/token", server.takeRequest().url.encodedPath)
        assertEquals("Bearer a2", server.takeRequest().headers["Authorization"])
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `si el servidor rechaza la renovación la sesión deja de ser válida`() = runBlocking {
        server.enqueue(MockResponse(code = 400, body = """{"error":"invalid_grant","error_description":"The refresh token is invalid."}"""))
        val client = api(Tokens("a1", "r1", now() - 10))
        repeat(2) {
            try {
                client.me()
                fail("debería pedir iniciar sesión de nuevo")
            } catch (_: ApiException.Unauthorized) {
            }
        }
        assertEquals(1, saved.size)
        assertNull(saved.single())
        // Sin tokens, la segunda petición ya no llega al servidor
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `peticiones simultáneas con el token caducado hacen una sola renovación`() = runBlocking {
        val refreshes = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/oauth/token" -> {
                    // Reutilizar un refresh token revocaría la sesión: solo puede llegar uno
                    val n = refreshes.incrementAndGet()
                    MockResponse(body = tokenJson("a$n", "r$n"))
                }
                else -> MockResponse(body = me)
            }
        }
        val client = api(Tokens("a0", "r0", now() - 10))
        (1..5).map { async(kotlinx.coroutines.Dispatchers.IO) { client.me() } }.awaitAll()
        assertEquals(1, refreshes.get())
        assertEquals(6, server.requestCount)
    }

    @Test
    fun `los errores de validación llegan con el mensaje del campo`() = runBlocking {
        server.enqueue(
            MockResponse(code = 422, body = """{"message":"The name field is required.","errors":{"name":["El nombre es obligatorio."]}}"""),
        )
        try {
            api(Tokens("a1", "r1", now() + 3600)).createWorkspace("")
            fail("debería fallar")
        } catch (e: ApiException.Http) {
            assertEquals(422, e.status)
            assertEquals("El nombre es obligatorio.", e.message)
            assertEquals(false, e.isTransient)
        }
    }

    @Test
    fun `importar de Trello sube el fichero y lee el resumen y el informe`() = runBlocking {
        server.enqueue(
            MockResponse(
                code = 201,
                body = """{"data":{"id":"i1","workspace_id":"w1","source":"trello","status":"pending","preview":{"name":"Web","lists":3,"cards":6,
                    "archived_cards":1,"custom_fields":2,"members":[{"id":"m1","name":"Ana","username":"ana","suggested_user_id":"u1"}]},
                    "result":null,"error":null}}""",
            ),
        )
        server.enqueue(
            MockResponse(body = """{"data":{"id":"i1","status":"done","preview":null,"result":{"board_id":"b1","lists":2,"cards":3,"warnings":["Sin etiqueta"]}}}"""),
        )
        val api = api(Tokens("a1", "r1", now() + 3600))
        val job = api.uploadImport("w1", """{"name":"Web"}""".toByteArray())
        assertEquals("pending", job.status)
        assertEquals(6, job.preview?.cards)
        assertEquals(1, job.preview?.archivedCards)
        assertEquals(2, job.preview?.customFields)
        assertEquals("u1", job.preview?.members?.single()?.suggestedUserId)
        val upload = server.takeRequest()
        assertEquals("/api/v1/workspaces/w1/imports", upload.url.encodedPath)
        // Va comprimida con gzip (docs/importacion.md)
        val body = upload.body!!.toByteArray()
        val text = String(body, Charsets.ISO_8859_1)
        assertTrue(text, "name=\"file\"; filename=\"trello.json.gz\"" in text && "Content-Type: application/gzip" in text)
        val start = text.indexOf("\u001f\u008b")
        assertTrue(start > 0)
        val unzipped = GZIPInputStream(body.copyOfRange(start, body.size).inputStream()).use { input ->
            ByteArrayOutputStream().also { out ->
                // Lo que sigue al gzip (el final del multipart) se ignora
                runCatching { input.copyTo(out) }
            }.toString(Charsets.UTF_8)
        }
        assertEquals("""{"name":"Web"}""", unzipped)

        val done = api.importStatus("i1")
        assertEquals(false, done.isRunning)
        assertEquals("b1", done.result?.boardId)
        assertEquals(listOf("Sin etiqueta"), done.result?.warnings)
        assertEquals("/api/v1/imports/i1", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `un 413 sin mensaje de la API es una subida demasiado grande para el servidor`() = runBlocking {
        val client = api(Tokens("a1", "r1", now() + 3600))
        // Lo corta un nginx delante de la API: página HTML, sin JSON
        server.enqueue(MockResponse(code = 413, body = "<html><body><h1>413 Request Entity Too Large</h1></body></html>"))
        try {
            client.uploadImport("w1", "{}".toByteArray())
            fail("debería fallar")
        } catch (e: ApiException) {
            assertTrue(e.isTooLarge)
            assertEquals(false, e.isTransient)
        }
        // Con mensaje de la API es un error suyo, que se enseña tal cual
        server.enqueue(MockResponse(code = 413, body = """{"message":"El lote de operaciones es demasiado grande."}"""))
        try {
            client.uploadImport("w1", "{}".toByteArray())
            fail("debería fallar")
        } catch (e: ApiException) {
            assertFalse(e.isTooLarge)
            assertEquals("El lote de operaciones es demasiado grande.", e.message)
        }
        // Y un 413 de la API con el mensaje vacío también es del tamaño
        server.enqueue(MockResponse(code = 413, body = """{"message":""}"""))
        try {
            client.uploadImport("w1", "{}".toByteArray())
            fail("debería fallar")
        } catch (e: ApiException) {
            assertTrue(e.isTooLarge)
        }
    }

    @Test
    fun `sube la imagen de fondo y la descarga con el token`() = runBlocking {
        val name = "0123456789abcdef0123456789abcdef"
        server.enqueue(
            MockResponse(body = """{"data":{"id":"b1","workspace_id":"w1","name":"T","background":{"type":"image","value":"$name","color":"#3c3e40"},"version":2}}"""),
        )
        server.enqueue(MockResponse.Builder().body(Buffer().write(byteArrayOf(1, 2, 3))).build())
        val client = api(Tokens("a1", "r1", now() + 3600))
        val board = client.uploadBackground("b1", "playa.jpg", byteArrayOf(9, 9), "image/jpeg")
        assertEquals(name, board["background"]?.jsonObject?.get("value")?.jsonPrimitive?.content)
        val upload = server.takeRequest()
        assertEquals("/api/v1/boards/b1/background", upload.url.encodedPath)
        assertTrue("name=\"image\"; filename=\"playa.jpg\"" in upload.body!!.utf8())

        assertTrue(byteArrayOf(1, 2, 3).contentEquals(client.backgroundImage("b1", name, thumbnail = true)))
        val download = server.takeRequest()
        assertEquals("/api/v1/boards/b1/background/$name", download.url.encodedPath)
        assertEquals("thumbnail", download.url.queryParameter("size"))
        assertEquals("Bearer a1", download.headers["Authorization"])
    }

    @Test
    fun `la imagen para el texto se sube como inline y se descarga por su ruta`() = runBlocking {
        server.enqueue(MockResponse(body = """{"data":{"id":"a1","card_id":"c1","type":"file","name":"plano.png","version":1}}"""))
        server.enqueue(MockResponse(body = """{"data":{"id":"a2","card_id":"c1","type":"file","name":"otro.png","version":1}}"""))
        server.enqueue(MockResponse.Builder().body(Buffer().write(byteArrayOf(7, 8))).build())
        val client = api(Tokens("a1", "r1", now() + 3600))
        client.uploadAttachment("c1", Triple("plano.png", byteArrayOf(1), "image/png"), null, "k1", inline = true)
        assertTrue("name=\"inline\"" in server.takeRequest().body!!.utf8())
        // Una subida normal de adjunto no lo lleva (puede pasar a ser la portada)
        client.uploadAttachment("c1", Triple("otro.png", byteArrayOf(1), "image/png"), null, "k2")
        assertFalse("name=\"inline\"" in server.takeRequest().body!!.utf8())

        assertTrue(byteArrayOf(7, 8).contentEquals(client.cardImage("c1", "a1")))
        val download = server.takeRequest()
        assertEquals("/api/v1/cards/c1/images/a1", download.url.encodedPath)
        assertEquals("Bearer a1", download.headers["Authorization"])
    }

    @Test
    fun `el historial de la descripción se lee con quién y cuándo`() = runBlocking {
        server.enqueue(
            MockResponse(body = """{"data":[{"id":"v2","description":"Nueva","user":{"id":"u1","name":"Ana"},"created_at":"2027-01-02T10:00:00+00:00"},{"id":"v1","description":"Vieja","user":null,"created_at":"2027-01-01T10:00:00+00:00"}]}"""),
        )
        val versions = api(Tokens("a1", "r1", now() + 3600)).descriptionVersions("c1")
        assertEquals(listOf("v2", "v1"), versions.map { it.id })
        assertEquals("Ana", versions[0].user?.name)
        assertEquals(null, versions[1].user)
        assertEquals("/api/v1/cards/c1/description-versions", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `borrar un espacio manda su nombre como confirmación`() = runBlocking {
        server.enqueue(MockResponse(code = 204))
        api(Tokens("a1", "r1", now() + 3600)).deleteWorkspace("w1", "Mi «espacio»")
        val request = server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("/api/v1/workspaces/w1", request.url.encodedPath)
        assertEquals("""{"confirm":"Mi «espacio»"}""", request.body!!.utf8())
    }

    @Test
    fun `borrar un espacio sin ser administrador da el mensaje de la API`() = runBlocking {
        server.enqueue(MockResponse(code = 403, body = """{"message":"No tienes permiso para hacer esto."}"""))
        try {
            api(Tokens("a1", "r1", now() + 3600)).deleteWorkspace("w1", "Equipo")
            fail("tendría que fallar")
        } catch (e: ApiException) {
            assertEquals("No tienes permiso para hacer esto.", e.message)
            assertFalse(e.isTransient)
        }
    }

    @Test
    fun `lee las automatizaciones y su registro y las activa`() = runBlocking {
        server.enqueue(
            MockResponse(
                body = """{"data":[{"id":"a1","board_id":"b1","name":"Cerrar","enabled":true,"trigger":{"type":"card.moved"},
                    "conditions":[],"actions":[{"type":"complete"}],"created_by":null,
                    "summary":{"trigger":"Cuando una tarjeta llega a «Hecho»","conditions":null,"actions":["completarla"]},
                    "last_run":{"id":"r1","automation_id":"a1","card":{"id":"c1","title":"Informe"},"status":"done","error":null,"started_at":"2026-12-05T10:00:00Z"},
                    "version":1}]}""",
            ),
        )
        server.enqueue(MockResponse(body = """{"data":{"id":"a1","name":"Cerrar","enabled":false,"summary":{"trigger":"T","conditions":[],"actions":[]}}}"""))
        server.enqueue(MockResponse(body = """{"data":[{"id":"r1","card":null,"status":"failed","error":"No","started_at":null}]}"""))
        val api = api(Tokens("a1", "r1", now() + 3600))

        val rule = api.automations("b1").single()
        assertEquals(emptyList<String>(), rule.summary.conditions)
        assertEquals("Informe", rule.lastRun?.card?.title)
        assertEquals("/api/v1/boards/b1/automations", server.takeRequest().url.encodedPath)

        assertEquals(false, api.setAutomationEnabled("a1", false).enabled)
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals("""{"enabled":false}""", patch.body!!.utf8())

        assertEquals("failed", api.automationRuns("a1").single().status)
        assertEquals("/api/v1/automations/a1/runs", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `los fallos del servidor y de red se reintentan más tarde`() {
        assertTrue(ApiException.Http(503, "x").isTransient)
        assertTrue(ApiException.Http(429, "x").isTransient)
        assertTrue(ApiException.Network(java.io.IOException("sin red")).isTransient)
        assertEquals(false, ApiException.Http(403, "x").isTransient)
    }

    @Test
    fun `dirección del servidor`() {
        assertEquals("https://aediles.example.org/", normalizeServer(" aediles.example.org/ ").toString())
        assertEquals("https://example.org/aediles/", normalizeServer("https://example.org/aediles?x=1#y").toString())
        assertEquals("http://localhost:8000/", normalizeServer("http://localhost:8000").toString())
        assertEquals("http://10.0.2.2:8000/", normalizeServer("http://10.0.2.2:8000").toString())
        // Sin cifrar solo en el propio equipo
        assertNull(normalizeServer("http://aediles.example.org"))
        assertNull(normalizeServer(""))
        assertNull(normalizeServer("ftp://example.org"))
    }

    @Test
    fun `los tokens no aparecen al imprimirlos`() {
        val text = Tokens("secreto-acceso", "secreto-renovación", 123).toString()
        assertTrue(text, "secreto" !in text)
    }

    @Test
    fun `un id que llega de fuera no puede cambiar la ruta ni añadir parámetros`() = runBlocking {
        val client = api(Tokens("a1", "r1", now() + 3600))
        // Lo que podía enviar otra aplicación como «notification_id» en un intent
        for (id in listOf("../me/devices?_method=DELETE#", "x?_method=DELETE&a=", "..", "%2e%2e")) {
            try {
                client.readNotification(id)
                fail("Debería rechazar «$id»")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertEquals(0, server.requestCount)
        assertTrue(isApiId("01a24841-ac22-7f89-b2db-3883b4cb84e2"))
        assertTrue(!isApiId("../me") && !isApiId(null) && !isApiId("01a24841-ac22-7f89-b2db-3883b4cb84e2/x"))
    }

    @Test
    fun `descartar un aviso o todos borra en el servidor`() = runBlocking {
        val client = api(Tokens("a1", "r1", now() + 3600))
        server.enqueue(MockResponse(code = 204))
        server.enqueue(MockResponse(code = 204))
        client.dismissNotification("01a24841-ac22-7f89-b2db-3883b4cb84e2")
        client.dismissNotification(null)
        val one = server.takeRequest()
        assertEquals("DELETE /api/v1/notifications/01a24841-ac22-7f89-b2db-3883b4cb84e2", one.method + " " + one.url.encodedPath)
        val all = server.takeRequest()
        assertEquals("DELETE /api/v1/notifications", all.method + " " + all.url.encodedPath)
    }

    @Test
    fun `la consulta del delta va como parámetros`() = runBlocking {
        server.enqueue(MockResponse(body = """{"changes":[],"cursor":7,"has_more":false}"""))
        api(Tokens("a1", "r1", now() + 3600)).delta(5)
        val request = server.takeRequest()
        assertEquals("/api/v1/sync", request.url.encodedPath)
        assertEquals("5", request.url.queryParameter("cursor"))
        assertEquals("500", request.url.queryParameter("limit"))
    }

    @Test
    fun `exporta el tablero a un flujo y pide los tableros borrados`() = runBlocking {
        server.enqueue(MockResponse(body = "\"Lista\",\"Título\"\r\n\"Hecho\",\"Uno\"\r\n"))
        server.enqueue(MockResponse(body = """{"data":[{"id":"b1","workspace_id":"w1","name":"Viejo","background":{"type":"color","value":"teal"},"deleted_at":"2026-12-01T10:00:00+00:00","purge_at":"2027-03-01T10:00:00+00:00"}]}"""))
        server.enqueue(MockResponse(body = """{"data":{"id":"b1","name":"Viejo"}}"""))
        val client = api(Tokens("a1", "r1", now() + 3600))

        val out = ByteArrayOutputStream()
        client.exportBoard("01a24841-ac22-7f89-b2db-3883b4cb84e2", "csv", out)
        assertTrue(out.toString(Charsets.UTF_8).startsWith("\"Lista\""))
        val export = server.takeRequest()
        assertEquals("/api/v1/boards/01a24841-ac22-7f89-b2db-3883b4cb84e2/export", export.url.encodedPath)
        assertEquals("csv", export.url.queryParameter("format"))

        val deleted = client.deletedBoards("w1").single()
        assertEquals("Viejo", deleted.name)
        assertEquals("teal", deleted.background.value)
        assertEquals("/api/v1/workspaces/w1/deleted-boards", server.takeRequest().url.encodedPath)

        client.restoreBoard("b1")
        val restore = server.takeRequest()
        assertEquals("POST", restore.method)
        assertEquals("/api/v1/boards/b1/restore", restore.url.encodedPath)
    }

    @Test
    fun `pide la papelera de tarjetas por páginas y restaura una`() = runBlocking {
        val id = "01a24841-ac22-7f89-b2db-3883b4cb84e2"
        server.enqueue(MockResponse(body = """{"data":[{"id":"$id","number":3,"title":"Borrada","list_id":"l1","list_name":"Hecho","list_open":true,"deleted_by":{"id":"u1","name":"Ana"},"can_restore":true}],"next_cursor":"abc"}"""))
        server.enqueue(MockResponse(body = """{"data":[],"next_cursor":null}"""))
        server.enqueue(MockResponse(body = """{"data":{"id":"$id","title":"Borrada","list_id":"l1"}}"""))
        val client = api(Tokens("a1", "r1", now() + 3600))

        val first = client.deletedCards("b1")
        assertEquals("Borrada", first.cards.single().title)
        assertEquals("abc", first.nextCursor)
        assertEquals("/api/v1/boards/b1/deleted-cards", server.takeRequest().url.encodedPath)
        val second = client.deletedCards("b1", first.nextCursor)
        assertNull(second.nextCursor)
        assertEquals("abc", server.takeRequest().url.queryParameter("cursor"))

        val restored = client.restoreCard(id)
        assertEquals("Borrada", restored["title"]?.jsonPrimitive?.content)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/cards/$id/restore", request.url.encodedPath)
        // Un id que no lo es no llega a la ruta
        try {
            client.restoreCard("../boards")
            fail("debería rechazarlo")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun `añade a un miembro del espacio e invita por correo`() = runBlocking {
        val (board, user) = "019b0000-0000-7000-8000-000000000001" to "019b0000-0000-7000-8000-000000000002"
        server.enqueue(MockResponse(code = 201, body = """{"data":{"id":"$user","name":"Ana","username":"ana","avatar_url":null,"role":"member","joined_at":"2026-12-19T09:00:00Z"}}"""))
        server.enqueue(MockResponse(code = 201, body = """{"data":{"id":"i1","email":"luis@example.org","role":"observer"}}"""))
        val client = api(Tokens("a1", "r1", now() + 3600))

        val member = client.addBoardMember(board, user)
        assertEquals(Triple(board, "member", "Ana"), Triple(member.boardId, member.role, member.user.name))
        assertEquals("ana", member.user.username)
        val add = server.takeRequest()
        assertEquals("/api/v1/boards/$board/members", add.url.encodedPath)
        assertEquals(user, AppJson.parseToJsonElement(add.body!!.utf8()).jsonObject["user_id"]?.jsonPrimitive?.content)

        assertNull(client.inviteToBoard(board, Invitee.Email("luis@example.org"), "observer"))
        val invite = server.takeRequest()
        assertEquals("/api/v1/boards/$board/invitations", invite.url.encodedPath)
        val body = AppJson.parseToJsonElement(invite.body!!.utf8()).jsonObject
        assertEquals("luis@example.org" to "observer", body["email"]?.jsonPrimitive?.content to body["role"]?.jsonPrimitive?.content)
        assertFalse("username" in body)

        // Por nombre de usuario, quien ya es del espacio de trabajo entra directamente
        server.enqueue(
            MockResponse(code = 201, body = """{"data":{"status":"added","member":{"id":"$user","name":"Ana","username":"ana","role":"member"}}}"""),
        )
        assertEquals("Ana", client.inviteToBoard(board, Invitee.Username("ana"), "member")?.user?.name)
        assertEquals("ana", AppJson.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject["username"]?.jsonPrimitive?.content)
    }

    @Test
    fun `responde a una invitación`() = runBlocking {
        val id = "019b0000-0000-7000-8000-000000000009"
        server.enqueue(MockResponse(body = """{"data":{"type":"board","id":"b1","workspace_id":"w1"}}"""))
        server.enqueue(MockResponse(body = """{"data":{"type":"workspace","id":"w1"}}"""))
        server.enqueue(MockResponse(code = 204))
        val client = api(Tokens("a1", "r1", now() + 3600))

        assertEquals("b1", client.answerInvitation(id, true))
        assertEquals("/api/v1/invitations/$id/accept", server.takeRequest().url.encodedPath)
        assertNull(client.answerInvitation(id, true))
        server.takeRequest()
        assertNull(client.answerInvitation(id, false))
        assertEquals("/api/v1/invitations/$id/decline", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `descarga un adjunto y, si su URL ha caducado, pide otra`() = runBlocking {
        val id = "019b0000-0000-7000-8000-000000000003"
        val attachment = Attachment(id = id, cardId = "c1", type = "file", name = "a.txt", downloadUrl = server.url("/vieja?signature=1").toString())
        val fresh = server.url("/nueva?signature=2")
        server.enqueue(MockResponse(code = 403, body = """{"message":"Invalid signature."}"""))
        server.enqueue(MockResponse(body = """{"data":{"id":"c1","attachments":[{"id":"$id","card_id":"c1","type":"file","name":"a.txt","download_url":"$fresh"}]}}"""))
        server.enqueue(MockResponse(body = "hola"))
        val target = java.io.File.createTempFile("adjunto", null)
        val client = api(Tokens("a1", "r1", now() + 3600))
        client.downloadAttachment(attachment, target)
        assertEquals("hola", target.readText())
        // La URL firmada ya es el permiso: el token no sale en la descarga
        assertNull(server.takeRequest().headers["Authorization"])
        assertEquals("/api/v1/cards/c1", server.takeRequest().url.encodedPath)
        assertEquals("/nueva", server.takeRequest().url.encodedPath)
        // Nunca de otro servidor
        try {
            client.downloadAttachment(attachment.copy(downloadUrl = "https://example.org/x"), target)
            fail("debería rechazarlo")
        } catch (e: ApiException.Http) {
            assertEquals(404, e.status)
        }
    }

    @Test
    fun `una escritura rechazada por los términos lleva su código y avisa`() = runBlocking {
        server.enqueue(MockResponse(code = 403, body = """{"code":"terms_required","message":"Acepta los términos de uso."}"""))
        server.enqueue(MockResponse(code = 403, body = """{"message":"This action is unauthorized."}"""))
        val client = api(Tokens("a1", "r1", now() + 3600))
        val notified = AtomicInteger()
        client.onTermsRequired = { notified.incrementAndGet() }
        try {
            client.ops(emptyList())
            fail("debería rechazarlo")
        } catch (e: ApiException.Http) {
            assertTrue(e.isTermsRequired)
            assertFalse(e.isTransient)
            assertEquals("Acepta los términos de uso.", e.message)
        }
        // Un 403 cualquiera no es eso
        try {
            client.ops(emptyList())
            fail("debería rechazarlo")
        } catch (e: ApiException.Http) {
            assertFalse(e.isTermsRequired)
        }
        assertEquals(1, notified.get())
    }

    @Test
    fun `acepta los términos, bloquea y denuncia`() = runBlocking {
        val user = "019b0000-0000-7000-8000-000000000002"
        val comment = "019b0000-0000-7000-8000-000000000005"
        val person = """{"id":"$user","name":"Berta","username":"berta","avatar_url":null}"""
        server.enqueue(MockResponse(body = """{"data":{"id":"u1","name":"Ana","terms_accepted":true,"blocked_user_ids":[]}}"""))
        server.enqueue(MockResponse(body = """{"data":$person}"""))
        server.enqueue(MockResponse(body = """{"data":[$person]}"""))
        server.enqueue(MockResponse(code = 204))
        server.enqueue(MockResponse(code = 201, body = """{"data":{"id":"r1","created_at":"2026-12-25T10:00:00+00:00"}}"""))
        server.enqueue(MockResponse(code = 201, body = """{"data":{"id":"r2","created_at":"2026-12-25T10:00:00+00:00"}}"""))
        val client = api(Tokens("a1", "r1", now() + 3600))

        assertEquals("true", client.acceptTerms("2026-12-25")["terms_accepted"]?.jsonPrimitive?.content)
        val terms = server.takeRequest()
        assertEquals("POST /api/v1/me/terms", terms.method + " " + terms.url.encodedPath)
        assertEquals("""{"version":"2026-12-25"}""", terms.body!!.utf8())

        assertEquals("Berta", client.block(user).name)
        val block = server.takeRequest()
        assertEquals("PUT /api/v1/me/blocks/$user", block.method + " " + block.url.encodedPath)

        assertEquals(listOf("berta"), client.blocks().map { it.username })
        assertEquals("GET /api/v1/me/blocks", server.takeRequest().let { it.method + " " + it.url.encodedPath })

        client.unblock(user)
        val unblock = server.takeRequest()
        assertEquals("DELETE /api/v1/me/blocks/$user", unblock.method + " " + unblock.url.encodedPath)

        client.report(ReportSubject(ReportSubject.Type.Comment, comment), ReportReason.Harassment, "Insiste")
        val report = server.takeRequest()
        assertEquals("POST /api/v1/reports", report.method + " " + report.url.encodedPath)
        assertEquals(
            """{"subject_type":"comment","subject_id":"$comment","reason":"harassment","details":"Insiste"}""",
            report.body!!.utf8(),
        )
        // Sin explicación, el campo no va
        client.report(ReportSubject(ReportSubject.Type.User, user), ReportReason.Other, null)
        assertEquals("""{"subject_type":"user","subject_id":"$user","reason":"other"}""", server.takeRequest().body!!.utf8())

        // Un id que no lo es no llega a la ruta
        for (bad in listOf("../admin", "u2", "")) {
            try {
                client.block(bad)
                fail("debería rechazarlo")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertEquals(6, server.requestCount)
    }

    @Test
    fun `una respuesta que no es de la API es un fallo pasajero, no un cierre`() = runBlocking {
        // Un proxy que responde 200 con su página, o sin cuerpo
        server.enqueue(MockResponse(body = "<html>En mantenimiento</html>"))
        server.enqueue(MockResponse(body = ""))
        server.enqueue(MockResponse(body = """{"token_type":"Bearer"}"""))
        val client = api(Tokens("a1", "r1", now() + 3600))
        repeat(2) {
            try {
                client.bootstrap()
                fail("debería fallar")
            } catch (e: ApiException) {
                assertTrue(e.isTransient)
            }
        }
        try {
            com.jamonete.aediles.data.tokenRequest(http, server.url("/"), mapOf("grant_type" to "authorization_code"))
            fail("debería fallar")
        } catch (e: ApiException) {
            assertTrue(e.isTransient)
        }
    }

    @Test
    fun `al cancelar quien la pidió, la petición se cancela sin esperar la respuesta`() = runBlocking {
        val release = java.util.concurrent.CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                release.await(10, java.util.concurrent.TimeUnit.SECONDS)
                return MockResponse(body = me)
            }
        }
        try {
            val client = api(Tokens("a1", "r1", now() + 3600))
            val job = launch(kotlinx.coroutines.Dispatchers.IO) { client.me() }
            server.takeRequest()
            val started = System.currentTimeMillis()
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
            assertTrue(System.currentTimeMillis() - started < 5_000)
        } finally {
            release.countDown()
        }
    }
}
