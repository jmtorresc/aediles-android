package com.jamonete.aediles

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.LocalSearch
import com.jamonete.aediles.core.Me
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.SavedSearch
import com.jamonete.aediles.core.SearchQuery
import com.jamonete.aediles.ui.common.Markdown
import com.jamonete.aediles.ui.search.SearchTokens
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Búsqueda con filtros (docs/busqueda.md), con los mismos ejemplos que la API
 * (`Api/tests/Feature/CardNumbersAndSearchTest.php`), números de tarjeta (#42) y búsquedas
 * guardadas sin conexión.
 */
class SearchAndNumbersTest {
    private fun json(text: String): JsonObject = AppJson.parseToJsonElement(text).jsonObject

    // ---- Análisis de la consulta (como SearchQuery.php) ------------------------------------

    @Test
    fun parsesFiltersInSpanishAndEnglish() {
        val q = SearchQuery.parse("""demo etiqueta:urgente label:rojo miembro:yo lista:"En proceso" vence:mañana es:completada is:archived #42 #7""")
        assertEquals("demo", q.text)
        assertEquals(listOf("urgente", "rojo"), q.labels)
        assertEquals(listOf("yo"), q.members)
        assertEquals(listOf("En proceso"), q.lists)
        assertEquals("tomorrow", q.due)
        assertEquals(listOf("completed", "archived"), q.states)
        assertEquals(listOf(42, 7), q.numbers)
        assertTrue(q.hasFilters)
    }

    @Test
    fun unknownKeysAndValuesAreText() {
        assertEquals("preparar demo", SearchQuery.parse("preparar:demo").text)
        assertEquals("vence pasado", SearchQuery.parse("vence:pasado").text)
        assertFalse(SearchQuery.parse("vence:pasado").hasFilters)
        // Claves sin distinguir tildes ni mayúsculas
        assertEquals("today", SearchQuery.parse("VENCE:Hoy").due)
        assertEquals(5, SearchQuery.parse((1..8).joinToString(" ") { "#$it" }).numbers.size)
        assertTrue(SearchQuery.parse("   ").isEmpty)
    }

    // ---- Búsqueda en la réplica (los ejemplos de la prueba de la API) -------------------

    private val now: Instant = Instant.parse("2026-12-16T09:00:00Z") // 10:00 en Madrid
    private val madrid: ZoneId = ZoneId.of("Europe/Madrid")

    private fun replica() = Replica().apply {
        setMe(Me(id = "u1", name = "Ana Pérez", username = "ana", timezone = "Europe/Madrid"))
        upsert("board", json("""{"id":"b1","workspace_id":"w1","name":"Lanzamiento","my_role":"admin","version":1}"""), true)
        upsert("list", json("""{"id":"l1","board_id":"b1","name":"Pendientes","position":"a0","version":1}"""), true)
        upsert("list", json("""{"id":"l2","board_id":"b1","name":"Hecho","position":"a5","version":1}"""), true)
        upsert("label", json("""{"id":"lb1","board_id":"b1","name":"Urgente","color":"red","position":"a0","version":1}"""), true)
        upsert("card", json("""{"id":"a","board_id":"b1","number":1,"list_id":"l1","title":"Preparar la demo","position":"a0","due_at":"2026-12-16T11:00:00Z","label_ids":["lb1"],"member_ids":["u1"],"version":1}"""), true)
        upsert("card", json("""{"id":"b","board_id":"b1","number":2,"list_id":"l2","title":"Demo antigua","position":"a1","completed_at":"2026-12-16T08:00:00Z","due_at":"2026-12-13T09:00:00Z","version":1}"""), true)
        upsert("card", json("""{"id":"c","board_id":"b1","number":3,"list_id":"l1","title":"Revisar la factura","position":"a2","due_at":"2026-12-15T09:00:00Z","version":1}"""), true)
        upsert("card", json("""{"id":"d","board_id":"b1","number":4,"list_id":"l1","title":"Archivada","position":"a3","archived_at":"2026-12-10T09:00:00Z","version":1}"""), true)
        takeChanges()
    }

    private fun search(r: Replica, query: String) = LocalSearch.run(r, query, madrid, now).cards.map { it.title }.sorted()

    @Test
    fun filtersTheReplicaLikeTheApi() {
        val r = replica()
        assertEquals(listOf("Preparar la demo"), search(r, "etiqueta:urgente"))
        assertEquals(listOf("Preparar la demo"), search(r, "label:rojo"))
        assertEquals(listOf("Preparar la demo"), search(r, "miembro:yo"))
        assertEquals(listOf("Preparar la demo"), search(r, "member:@ana"))
        assertEquals(listOf("Demo antigua"), search(r, "lista:hecho"))
        assertEquals(listOf("Demo antigua"), search(r, "demo es:completada"))
        assertEquals(listOf("Revisar la factura"), search(r, "es:vencida"))
        assertEquals(listOf("Preparar la demo"), search(r, "vence:hoy"))
        assertEquals(listOf("Archivada"), search(r, "es:archivada"))
        assertEquals(listOf("Revisar la factura"), search(r, "#3"))
        assertEquals(listOf("Demo antigua", "Preparar la demo"), search(r, "tablero:\"Lanzamiento\" demo"))
        assertEquals(listOf("Preparar la demo"), search(r, "preparar:demo"))
        // Sin tildes ni mayúsculas, y sin las archivadas salvo que se pidan
        assertEquals(listOf("Preparar la demo"), search(r, "PREPARAR"))
        assertTrue(search(r, "archivada").isEmpty())
    }

    @Test
    fun searchesBoardsOnlyWithoutFilters() {
        val r = replica()
        assertEquals(listOf("Lanzamiento"), LocalSearch.run(r, "lanza", madrid, now).boards.map { it.name })
        assertTrue(LocalSearch.run(r, "lanza es:pendiente", madrid, now).boards.isEmpty())
    }

    // ---- Números de tarjeta ------------------------------------------------------------

    @Test
    fun movingToAnotherBoardDropsTheNumberUntilTheServerGivesOne() {
        val r = replica()
        r.upsert("board", json("""{"id":"b2","workspace_id":"w1","name":"Otro","my_role":"admin","version":1}"""), true)
        r.upsert("list", json("""{"id":"l3","board_id":"b2","name":"Uno","position":"a0","version":1}"""), true)
        r.moveCard("a", Replica.Place.InList("l1"), "a9")
        assertEquals(1, r.cards.getValue("a").number)
        r.moveCard("a", Replica.Place.InList("l3"), "a0")
        assertNull(r.cards.getValue("a").number)
    }

    @Test
    fun linksCardNumbersInMarkdown() {
        val opened = mutableListOf<Int>()
        val text = Markdown.render("Ver #2 y #99, no x#2 ni /#2 ni [#2](https://e.org)", Color.Blue) { n -> if (n == 2) ({ opened += n }) else null }
        val links = text.getLinkAnnotations(0, text.length)
        val clickable = links.filter { it.item is LinkAnnotation.Clickable }
        assertEquals(1, clickable.size)
        assertEquals("#2", text.text.substring(clickable[0].start, clickable[0].end))
        (clickable[0].item as LinkAnnotation.Clickable).linkInteractionListener?.onClick(clickable[0].item)
        assertEquals(listOf(2), opened)
    }

    // ---- Búsquedas guardadas -----------------------------------------------------------

    @Test
    fun keepsUnsentSavedSearchesWhenTheAccountArrives() {
        val r = replica()
        val mine = SavedSearch("s1", "Lo mío", "miembro:yo")
        r.setSavedSearches(listOf(mine))
        assertTrue(r.savedSearchesPending)
        // Llega la cuenta del servidor (sin la búsqueda): manda la local
        r.setMe(Me(id = "u1", name = "Ana Pérez", username = "ana"))
        assertEquals(listOf(mine), r.me?.savedSearches)
        // El servidor confirma: deja de estar pendiente
        r.savedSearchesSent(Me(id = "u1", name = "Ana Pérez", username = "ana", savedSearches = listOf(mine)), listOf(mine))
        assertFalse(r.savedSearchesPending)
        r.setMe(Me(id = "u1", name = "Ana Pérez", username = "ana"))
        assertTrue(r.me?.savedSearches.orEmpty().isEmpty())
    }

    @Test
    fun togglesFilterChips() {
        assertEquals("demo vence:hoy ", SearchTokens.toggle("demo", "vence:hoy"))
        assertEquals("demo ", SearchTokens.toggle("demo vence:hoy", "vence:hoy"))
        assertTrue(SearchTokens.has("Demo VENCE:hoy", "vence:hoy"))
    }
}
