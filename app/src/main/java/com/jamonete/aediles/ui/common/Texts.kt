package com.jamonete.aediles.ui.common

import android.content.res.Resources
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Activity
import com.jamonete.aediles.core.AppNotification
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.data.ApiException
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/* Textos que dependen de datos: fechas, avisos, actividad y nombres de colores. */

/** Momento ISO 8601, en UTC («…Z») o con su desfase («…+00:00»). */
fun parseInstant(iso: String?): Instant? = iso?.let {
    runCatching { Instant.parse(it) }.getOrNull() ?: runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull()
}

/** Días que faltan hasta [iso], redondeando hacia arriba (0 si ya pasó o no es una fecha). */
fun daysLeft(iso: String?, now: Instant = Instant.now()): Int {
    val until = parseInstant(iso) ?: return 0
    val hours = Duration.between(now, until).toHours()
    return if (hours <= 0) 0 else ((hours + 23) / 24).toInt()
}

private fun local(instant: Instant): ZonedDateTime = instant.atZone(ZoneId.systemDefault())

/** Fecha corta en el orden del idioma («5 dic.», «Dec 5»), con el año si no es el actual. */
fun shortDate(instant: Instant, locale: Locale = Locale.getDefault()): String {
    val time = local(instant)
    val skeleton = if (time.year == ZonedDateTime.now().year) "dMMM" else "dMMMyyyy"
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(time)
}

/** Vencimiento: «5 dic.» o «5 dic., 17:30». */
fun dueLabel(iso: String?): String {
    val instant = parseInstant(iso) ?: return ""
    val time = local(instant)
    val date = shortDate(instant)
    if (time.hour == 0 && time.minute == 0) return date
    return "$date, " + DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()).format(time)
}

/**
 * Momento relativo («hace 5 minutos», «ayer»…), localizado por el sistema. Lo de hace menos
 * de un minuto (o algo «futuro» por la diferencia de reloj con el servidor) es «Ahora mismo».
 */
@Composable
fun relativeTime(iso: String?): String {
    val instant = parseInstant(iso) ?: return ""
    val now = System.currentTimeMillis()
    val time = instant.toEpochMilli()
    if (now - time < DateUtils.MINUTE_IN_MILLIS) return stringResource(R.string.just_now)
    return DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

enum class DueState { Done, Overdue, Soon, Later }

fun dueState(card: Card): DueState? {
    val due = parseInstant(card.dueAt) ?: return null
    if (card.isCompleted) return DueState.Done
    val seconds = due.epochSecond - Instant.now().epochSecond
    return when {
        seconds < 0 -> DueState.Overdue
        seconds < 24 * 3600 -> DueState.Soon
        else -> DueState.Later
    }
}

fun colorName(res: Resources, color: String): String = res.getString(
    when (color) {
        "green" -> R.string.color_green
        "yellow" -> R.string.color_yellow
        "orange" -> R.string.color_orange
        "red" -> R.string.color_red
        "purple" -> R.string.color_purple
        "blue" -> R.string.color_blue
        "sky" -> R.string.color_sky
        "lime" -> R.string.color_lime
        "pink" -> R.string.color_pink
        else -> R.string.color_gray
    },
)

fun backgroundName(res: Resources, key: String): String = res.getString(
    when (key) {
        "teal" -> R.string.background_teal
        "green" -> R.string.background_green
        "yellow" -> R.string.background_amber
        "orange" -> R.string.background_orange
        "red" -> R.string.background_red
        "purple" -> R.string.background_purple
        "slate" -> R.string.background_slate
        "gradient-dawn" -> R.string.background_dawn
        "gradient-ocean" -> R.string.background_ocean
        "gradient-forest" -> R.string.background_forest
        "gradient-dusk" -> R.string.background_dusk
        "gradient-aurora" -> R.string.background_aurora
        "gradient-ember" -> R.string.background_ember
        else -> R.string.background_blue
    },
)

/**
 * Mensaje de un error al subir un fichero: sin conexión ([offline]), demasiado grande para el
 * servidor (lo cortó un proxy antes de la API, docs/despliegue.md) o el que da la API.
 */
fun uploadErrorMessage(res: Resources, e: ApiException, offline: Int = R.string.needs_connection): String = when {
    e.isTooLarge -> res.getString(R.string.upload_too_large)
    e.isTransient -> res.getString(offline)
    else -> e.message.orEmpty()
}

fun notificationText(res: Resources, n: AppNotification): String {
    n.announcement?.let { return it.title }
    val actor = n.actor?.name.orEmpty()
    val card = n.card?.name.orEmpty()
    val board = n.board?.name.orEmpty()
    val target = n.invitation?.targetName.orEmpty()
    return when (n.kind) {
        "board_invited" -> res.getString(R.string.notification_board_invited, actor, target)
        "workspace_invited" -> res.getString(R.string.notification_workspace_invited, actor, target)
        "card_mention" -> res.getString(R.string.notification_mention, actor, card)
        "card_comment" -> res.getString(R.string.notification_comment, actor, card)
        "card_assigned" -> res.getString(R.string.notification_assigned, actor, card)
        "card_due_soon" -> res.getString(R.string.notification_due_soon, card)
        "card_reminder" -> res.getString(R.string.notification_reminder, card)
        "card_reply" -> res.getString(R.string.notification_reply, actor, card)
        "board_added" -> res.getString(R.string.notification_board_added, actor, board)
        else -> res.getString(R.string.notification_unknown)
    }
}

/** Texto de una entrada de actividad de tarjeta (sin el nombre de quien la hizo). */
fun activityText(res: Resources, a: Activity): String {
    fun value(key: String) = a.data[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    return when (a.kind) {
        "card_created" -> res.getString(R.string.activity_created, value("list"))
        "card_moved" -> res.getString(R.string.activity_moved, value("from_list"), value("to_list"))
        "card_renamed" -> res.getString(R.string.activity_renamed, value("to"))
        "card_completed" -> res.getString(R.string.activity_completed)
        "card_uncompleted" -> res.getString(R.string.activity_uncompleted)
        "card_archived" -> res.getString(R.string.activity_archived)
        "card_restored" -> res.getString(R.string.activity_restored)
        "card_due_set" -> res.getString(R.string.activity_due_set)
        "card_due_removed" -> res.getString(R.string.activity_due_removed)
        "card_member_added" -> res.getString(R.string.activity_member_added, value("member"))
        "card_member_removed" -> res.getString(R.string.activity_member_removed, value("member"))
        "card_attachment_added" -> res.getString(R.string.activity_attachment_added, value("name"))
        "card_description_conflict" -> res.getString(R.string.activity_description_conflict)
        "card_recurred" -> res.getString(R.string.activity_recurred)
        // Dependencias: con el número si la otra es del mismo tablero (el título no viaja)
        "card_blocker_added" -> value("blocker_number").takeIf { it.isNotEmpty() }
            ?.let { res.getString(R.string.activity_blocker_added_number, it) } ?: res.getString(R.string.activity_blocker_added)
        "card_blocker_removed" -> value("blocker_number").takeIf { it.isNotEmpty() }
            ?.let { res.getString(R.string.activity_blocker_removed_number, it) } ?: res.getString(R.string.activity_blocker_removed)
        "checklist_item_checked" -> res.getString(R.string.activity_item_checked, value("item"))
        "checklist_item_unchecked" -> res.getString(R.string.activity_item_unchecked, value("item"))
        else -> res.getString(R.string.activity_unknown)
    }
}

/** Texto normalizado para buscar: minúsculas y sin tildes. */
fun normalizeForSearch(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

fun fileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}
