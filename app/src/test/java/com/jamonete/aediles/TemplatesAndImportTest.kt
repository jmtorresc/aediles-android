package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.ImportJob
import com.jamonete.aediles.core.ImportSource
import com.jamonete.aediles.core.Me
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReplicaStore
import com.jamonete.aediles.data.Api
import com.jamonete.aediles.data.Tokens
import com.jamonete.aediles.data.gzip
import com.jamonete.aediles.data.isGzip
import com.jamonete.aediles.data.uploadName
import com.jamonete.aediles.ui.boards.StartChoice
import com.jamonete.aediles.ui.boards.formatName
import com.jamonete.aediles.ui.boards.offeredTemplates
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Plantillas de tablero (las incluidas del servidor y las propias, aparte de los tableros) e
 * importación de Trello, Aediles o CSV (docs/personalizacion.md, docs/importacion.md).
 */
class TemplatesAndImportTest {
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { server.close() }

    private fun api() = Api(OkHttpClient(), server.url("/"), "android-client", Tokens("a1", "r1", System.currentTimeMillis() / 1000 + 3600)) {}
    private fun json(text: String): JsonObject = AppJson.parseToJsonElement(text).jsonObject

    private fun replica() = Replica(ReplicaStore.None).apply {
        setMe(Me(id = "u1", name = "Ana"))
        upsert("board", json("""{"id":"b1","workspace_id":"w1","name":"Web","version":1}"""), true)
        upsert("board", json("""{"id":"b2","workspace_id":"w1","name":"Alta de clientes","is_template":true,"version":1}"""), true)
        upsert("board", json("""{"id":"b3","workspace_id":"w1","name":"Viejo","is_template":true,"closed_at":"2026-12-01T00:00:00Z","version":1}"""), true)
        upsert("board", json("""{"id":"b4","workspace_id":"w2","name":"Otra plantilla","is_template":true,"version":1}"""), true)
        upsert("board", json("""{"id":"b5","workspace_id":"w1","name":"Ana","version":1}"""), true)
        takeChanges()
    }

    @Test
    fun `las plantillas van aparte de los tableros de cada espacio`() {
        val r = replica()
        assertEquals(listOf("b5", "b1"), r.boardsOf("w1").map { it.id })
        assertEquals(listOf("b2"), r.templatesOf("w1").map { it.id })
        assertEquals(listOf("b2", "b5", "b1"), r.allBoardsOf("w1").map { it.id })
        assertEquals(listOf("b4"), r.templatesOf("w2").map { it.id })
        // Al dejar de ser plantilla vuelve con los tableros
        r.upsert("board", json("""{"id":"b2","workspace_id":"w1","name":"Alta de clientes","is_template":false,"version":2}"""), true)
        assertTrue(r.templatesOf("w1").isEmpty())
        assertEquals(listOf("b2", "b5", "b1"), r.boardsOf("w1").map { it.id })
    }

    @Test
    fun `al crear se ofrecen las plantillas del espacio y el tablero de partida primero`() {
        val r = replica()
        assertEquals(listOf("b2"), offeredTemplates(r.templatesOf("w1"), null).map { it.id })
        // «Crear un tablero a partir de esta plantilla» desde otro espacio, o copiar un tablero
        assertEquals(listOf("b4", "b2"), offeredTemplates(r.templatesOf("w1"), r.boards["b4"]).map { it.id })
        assertEquals(listOf("b1", "b2"), offeredTemplates(r.templatesOf("w1"), r.boards["b1"]).map { it.id })
        assertEquals(listOf("b2"), offeredTemplates(r.templatesOf("w1"), r.boards["b2"]).map { it.id })

        assertEquals("kanban", StartChoice.builtinKey(StartChoice.builtin("kanban")))
        assertEquals("b2", StartChoice.boardId(StartChoice.board("b2")))
        assertNull(StartChoice.builtinKey(StartChoice.BLANK))
        assertNull(StartChoice.boardId(StartChoice.builtin("kanban")))
    }

    @Test
    fun `lee el catálogo de plantillas incluidas`() = runBlocking {
        server.enqueue(
            MockResponse(
                body = """{"data":[{"key":"kanban","name":"Kanban","description":"Pendiente, en curso y hecho.","gallery":"soft-shapes",
                    "color":"#8fa3c7","lists":["Pendiente","En curso","Hecho"],"labels":[{"name":"Urgente","color":"red"}],
                    "custom_fields":[],"cards":1},{"key":"travel","name":"Viaje","description":null,"gallery":null,"color":null,
                    "lists":[],"labels":[],"custom_fields":["Coste"],"cards":2,"futuro":true}]}""",
            ),
        )
        val catalog = api().boardTemplates()
        assertEquals("/api/v1/board-templates", server.takeRequest().url.encodedPath)
        assertEquals(listOf("kanban", "travel"), catalog.map { it.key })
        assertEquals(listOf("Pendiente", "En curso", "Hecho"), catalog[0].lists)
        assertEquals("red", catalog[0].labels.single().color)
        assertEquals("soft-shapes", catalog[0].gallery)
        assertEquals(listOf("Coste"), catalog[1].customFields)
        assertNull(catalog[1].gallery)
    }

    @Test
    fun `crea un tablero con una plantilla incluida, sin fondo propio`() = runBlocking {
        server.enqueue(MockResponse(code = 201, body = """{"data":{"id":"b9","workspace_id":"w1","name":"Kanban","version":1}}"""))
        api().createBoard("w1", "Kanban", null, template = "kanban")
        val body = json(server.takeRequest().body!!.utf8())
        assertEquals("kanban", body["template"]!!.jsonPrimitive.content)
        assertFalse("background" in body || "source_board_id" in body)
    }

    @Test
    fun `sube el fichero con su nombre y sin comprimirlo dos veces`() = runBlocking {
        val pending = """{"data":{"id":"i1","status":"pending","source":"csv","preview":{"name":"Ventas 2027","lists":2,"cards":3,"members":[]}}}"""
        server.enqueue(MockResponse(body = pending))
        server.enqueue(MockResponse(body = pending))
        val csv = "Título;Lista\nUna;Pendiente\n".toByteArray()

        val job = api().uploadImport("w1", csv, "Ventas 2027.csv")
        assertEquals(ImportSource.CSV, job.source)
        val first = server.takeRequest().body!!.toByteArray()
        val text = String(first, Charsets.ISO_8859_1)
        assertTrue(text, "filename=\"Ventas 2027.csv.gz\"" in text)
        val start = text.indexOf("\u001f\u008b")
        val unzipped = GZIPInputStream(first.copyOfRange(start, first.size).inputStream()).use { input ->
            java.io.ByteArrayOutputStream().also { out -> runCatching { input.copyTo(out) } }.toByteArray()
        }
        assertArrayEquals(csv, unzipped)

        // Un .json.gz ya comprimido se sube tal cual (el servidor solo quita una capa)
        val compressed = gzip("""{"name":"Web"}""".toByteArray())
        api().uploadImport("w1", compressed, "tablero.json.gz")
        val second = server.takeRequest().body!!.toByteArray()
        val secondText = String(second, Charsets.ISO_8859_1)
        assertTrue(secondText, "filename=\"tablero.json.gz\"" in secondText)
        val body = second.copyOfRange(secondText.indexOf("\u001f\u008b"), secondText.indexOf("\u001f\u008b") + compressed.size)
        assertArrayEquals(compressed, body)
    }

    @Test
    fun `nombres de subida limpios y formatos reconocidos`() {
        assertEquals("board.gz", uploadName(""))
        assertEquals("passwd.gz", uploadName("../../etc/passwd"))
        assertEquals("Ventas 2027 (v2).csv.gz", uploadName("Ventas 2027 (v2).csv"))
        assertEquals("a b.json.gz", uploadName("a\"\u0000 b.json.gz"))
        assertEquals(103, uploadName("x".repeat(300)).length)
        assertTrue(isGzip(gzip(byteArrayOf(1, 2, 3))))
        assertFalse(isGzip("{}".toByteArray()))

        val job = AppJson.decodeFromString(
            ImportJob.serializer(),
            """{"id":"i1","status":"done","source":"aediles_json","result":{"board_id":"b1","cards":3,"dependencies":2}}""",
        )
        assertEquals(ImportSource.AEDILES, job.source)
        assertEquals(2, job.result?.dependencies)
        assertEquals(R.string.import_format_aediles, formatName(ImportSource.AEDILES))
        assertEquals(R.string.import_format_csv, formatName(ImportSource.CSV))
        assertEquals(R.string.import_format_trello, formatName(ImportSource.TRELLO))
        // Una importación antigua, sin formato, es de Trello
        assertNull(AppJson.decodeFromString(ImportJob.serializer(), """{"id":"i2","status":"pending"}""").source)
    }
}
