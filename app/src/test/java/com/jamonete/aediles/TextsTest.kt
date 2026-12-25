package com.jamonete.aediles

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jamonete.aediles.core.Activity
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.AppNotification
import com.jamonete.aediles.ui.common.activityText
import com.jamonete.aediles.ui.common.notificationText
import com.jamonete.aediles.ui.common.shortDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Textos de actividad y avisos con los tipos tal como los envía la API (`card.moved`). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class TextsTest {
    private val res = ApplicationProvider.getApplicationContext<android.content.Context>().resources

    @Test
    fun `actividad de la tarjeta`() {
        val moved = AppJson.decodeFromString(
            Activity.serializer(),
            """{"id":"a1","type":"card.moved","data":{"from_list":"To do","to_list":"Done"}}""",
        )
        assertEquals("moved this card from To do to Done", activityText(res, moved))
        val checked = Activity("a2", "checklist_item.checked", data = AppJson.parseToJsonElement("""{"item":"Install"}""").jsonObject)
        assertEquals("completed “Install”", activityText(res, checked))
    }

    @Test
    fun `un comunicado del servidor trae su propio texto`() {
        val announcement = AppJson.decodeFromString(
            AppNotification.serializer(),
            """{"id":"n1","type":"server.announcement","excerpt":"Maintenance. Tonight.","announcement":{"title":"Maintenance","message":"Tonight."}}""",
        )
        assertEquals("Maintenance", notificationText(res, announcement))
        assertEquals("Tonight.", announcement.body)
        assertEquals("Look", AppNotification("n2", "card.comment", excerpt = "Look").body)
    }

    @Test
    fun `fecha corta en el orden de cada idioma`() {
        val instant = ZonedDateTime.now(ZoneId.systemDefault()).withMonth(12).withDayOfMonth(5).withHour(9).toInstant()
        assertEquals("Dec 5", shortDate(instant, Locale.US))
        assertEquals("5 dic", shortDate(instant, Locale.forLanguageTag("es-ES")).trimEnd('.'))
    }

    @Test
    fun `avisos`() {
        val mention = AppJson.decodeFromString(
            AppNotification.serializer(),
            """{"id":"n1","type":"card.mention","actor":{"id":"u1","name":"Ana"},"card":{"id":"c1","title":"Guide"}}""",
        )
        assertEquals("Ana mentioned you in “Guide”", notificationText(res, mention))
        val added = AppJson.decodeFromString(
            AppNotification.serializer(),
            """{"id":"n2","type":"board.added","actor":{"id":"u1","name":"Ana"},"board":{"id":"b1","name":"Scanner"}}""",
        )
        assertEquals("Ana added you to “Scanner”", notificationText(res, added))
        val invited = AppJson.decodeFromString(
            AppNotification.serializer(),
            """{"id":"n3","type":"board.invited","actor":{"id":"u1","name":"Ana"},"invitation":{"id":"i1","target_name":"Works","status":"pending"}}""",
        )
        assertEquals("Ana invites you to the board “Works”", notificationText(res, invited))
    }
}
