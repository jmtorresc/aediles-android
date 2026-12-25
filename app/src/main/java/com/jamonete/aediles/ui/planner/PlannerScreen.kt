package com.jamonete.aediles.ui.planner

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.PlannerCard
import com.jamonete.aediles.core.PlannerFilter
import com.jamonete.aediles.core.agenda
import com.jamonete.aediles.core.monthGrid
import com.jamonete.aediles.core.planner
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.common.LocalOpenCard
import com.jamonete.aediles.ui.common.StatusBanner
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.TopBarActions
import com.jamonete.aediles.ui.common.readableWidth
import com.jamonete.aediles.ui.common.shortDate
import com.jamonete.aediles.ui.rememberRevision
import com.jamonete.aediles.ui.theme.success
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private const val AGENDA_DAYS = 14
private const val MONTH_CHIPS = 3

/** Fecha con un patrón del sistema para el idioma; la primera letra, en mayúscula (encabezados). */
private fun formatDate(date: LocalDate, skeleton: String, locale: Locale): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    return DateTimeFormatter.ofPattern(pattern, locale).format(date).replaceFirstChar { it.titlecase(locale) }
}

/**
 * Planificador (docs/planificador.md): agenda de dos semanas y mes con las tarjetas con fecha
 * de todos los tableros y de la bandeja. Se calcula con la réplica: funciona sin conexión y se
 * actualiza con cada cambio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannerScreen(session: Session) {
    val revision = session.rememberRevision()
    val zone = remember { ZoneId.systemDefault() }
    val locale = LocalConfiguration.current.locales[0]
    val today = remember(revision) { LocalDate.now(zone) }
    var month by rememberSaveable { mutableStateOf(false) }
    // Primer día de la agenda o primer día del mes (como día del calendario, que se puede guardar)
    var anchorDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var mine by rememberSaveable { mutableStateOf(true) }
    var completed by rememberSaveable { mutableStateOf(false) }
    val anchor = LocalDate.ofEpochDay(anchorDay)
    val cards = remember(revision, mine, completed) { session.replica.planner(PlannerFilter(mine, completed), zone) }

    fun setMode(toMonth: Boolean, date: LocalDate? = null) {
        anchorDay = when {
            !toMonth -> (date ?: today).toEpochDay()
            month -> today.withDayOfMonth(1).toEpochDay()
            else -> anchor.withDayOfMonth(1).toEpochDay()
        }
        month = toMonth
    }

    fun step(direction: Long) {
        anchorDay = if (month) anchor.plusMonths(direction).withDayOfMonth(1).toEpochDay()
        else anchor.plusDays(direction * AGENDA_DAYS).toEpochDay()
    }

    val title = if (month) {
        formatDate(anchor, "MMMMyyyy", locale)
    } else {
        stringResource(R.string.planner_range, formatDate(anchor, "dMMM", locale), formatDate(anchor.plusDays(AGENDA_DAYS - 1L), "dMMM", locale))
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text(stringResource(R.string.planner)) }, actions = { TopBarActions(session) })
                StatusBanner(session)
            }
        },
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
    ) { padding ->
        // El mes aprovecha el ancho de la tableta; la agenda, como lista, conserva el de lectura
        Column(Modifier.padding(padding).fillMaxSize().readableWidth(if (month) 1280.dp else 840.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                SingleChoiceSegmentedButtonRow {
                    SegmentedButton(selected = !month, onClick = { setMode(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                        Text(stringResource(R.string.planner_agenda))
                    }
                    SegmentedButton(selected = month, onClick = { setMode(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                        Text(stringResource(R.string.planner_month))
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { step(-1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.planner_previous))
                }
                TextButton(onClick = { setMode(month) }) { Text(stringResource(R.string.planner_today)) }
                IconButton(onClick = { step(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.planner_next))
                }
            }
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).semantics { heading() },
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = mine,
                    onClick = { mine = !mine },
                    label = { Text(stringResource(R.string.planner_only_mine)) },
                    leadingIcon = if (mine) ({ Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                )
                FilterChip(
                    selected = completed,
                    onClick = { completed = !completed },
                    label = { Text(stringResource(R.string.planner_show_completed)) },
                    leadingIcon = if (completed) ({ Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                )
            }
            if (month) {
                MonthGrid(session, cards, anchor, today, locale) { date -> setMode(false, date) }
            } else {
                AgendaList(session, cards, anchor, today, locale)
            }
        }
    }
}

@Composable
private fun AgendaList(session: Session, cards: List<PlannerCard>, from: LocalDate, today: LocalDate, locale: Locale) {
    val agenda = remember(cards, from, today) { agenda(cards, from, AGENDA_DAYS, today) }
    if (agenda.isEmpty) {
        EmptyState(Icons.Outlined.CalendarMonth, stringResource(R.string.planner_empty), stringResource(R.string.planner_empty_description))
        return
    }
    val overdueTitle = stringResource(R.string.planner_overdue)
    val todayTitle = stringResource(R.string.planner_today)
    val tomorrowTitle = stringResource(R.string.planner_tomorrow)
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        if (agenda.overdue.isNotEmpty()) {
            item(key = "overdue") { DayHeader(overdueTitle, MaterialTheme.colorScheme.error) }
            items(agenda.overdue, key = { "overdue-" + it.card.id }) { PlannerRow(session, it, from, locale) }
        }
        agenda.days.forEach { (date, day) ->
            val heading = when (date) {
                today -> todayTitle
                today.plusDays(1) -> tomorrowTitle
                else -> formatDate(date, "EEEEdMMMM", locale)
            }
            item(key = "day-$date") {
                DayHeader(heading, if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(day, key = { "card-" + it.card.id }) { PlannerRow(session, it, from, locale) }
        }
    }
}

@Composable
private fun DayHeader(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = color,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** Dónde está la tarjeta: «Tablero › Lista» o la bandeja. */
@Composable
private fun where(session: Session, card: PlannerCard): String {
    if (card.card.inbox) return stringResource(R.string.inbox)
    val replica = session.replica
    return listOfNotNull(card.card.boardId?.let { replica.boards[it]?.name }, card.card.listId?.let { replica.lists[it]?.name }).joinToString(" › ")
}

@Composable
private fun PlannerRow(session: Session, item: PlannerCard, from: LocalDate, locale: Locale) {
    val actions = LocalActions.current
    val card = item.card
    val overdue = item.isOverdue(from)
    val time = item.at.atZone(ZoneId.systemDefault())
    val background = card.boardId?.let { session.replica.boards[it]?.background }
    val selected = LocalOpenCard.current == card.id
    ListItem(
        headlineContent = {
            Text(
                card.title,
                textDecoration = if (card.isCompleted) TextDecoration.LineThrough else null,
                color = if (card.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = { Text(where(session, item), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = {
            when {
                card.isCompleted -> Icon(Icons.Filled.CheckCircle, stringResource(R.string.completed), tint = MaterialTheme.colorScheme.success)
                card.inbox -> Icon(Icons.Outlined.Inbox, null)
                else -> Box(Modifier.size(20.dp).clip(RoundedCornerShape(5.dp)).background(Palette.background(background)))
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.startsOnly) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            stringResource(R.string.planner_starts),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                val text = when {
                    overdue -> shortDate(item.at, locale)
                    time.hour != 0 || time.minute != 0 -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(time)
                    else -> null
                }
                text?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        // La abierta en el panel lateral (tableta) queda marcada
        colors = if (selected) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors(),
        modifier = Modifier.clickable { actions.openCard(card.id) }.semantics { if (selected) this.selected = true },
    )
}

@Composable
private fun MonthGrid(
    session: Session,
    cards: List<PlannerCard>,
    first: LocalDate,
    today: LocalDate,
    locale: Locale,
    onDay: (LocalDate) -> Unit,
) {
    val actions = LocalActions.current
    val days = remember(first, locale) { monthGrid(first.year, first.monthValue, WeekFields.of(locale).firstDayOfWeek) }
    val byDay = remember(cards) { cards.groupBy { it.date } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // En pantallas anchas caben los títulos; en el móvil, cuántas tarjetas hay cada día
        val wide = maxWidth > 600.dp
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                days.take(7).forEach { date ->
                    Text(
                        date.dayOfWeek.getDisplayName(if (wide) TextStyle.SHORT else TextStyle.NARROW, locale).replaceFirstChar { it.titlecase(locale) },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp).clearAndSetSemantics { },
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        val dayCards = byDay[date].orEmpty()
                        val description = buildString {
                            append(stringResource(R.string.planner_show_day, formatDate(date, "EEEEdMMMMyyyy", locale)))
                            if (dayCards.isNotEmpty()) append(". ").append(pluralStringResource(R.plurals.planner_cards, dayCards.size, dayCards.size))
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .heightIn(min = if (wide) 104.dp else 56.dp)
                                .padding(1.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (date.month == first.month) MaterialTheme.colorScheme.surfaceContainerLow
                                    else MaterialTheme.colorScheme.surface,
                                )
                                .clickable { onDay(date) }
                                .semantics(mergeDescendants = !wide) { if (!wide) contentDescription = description }
                                .padding(4.dp),
                            horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            DayNumber(date, date == today, date.month == first.month, if (wide) description else null)
                            if (dayCards.isEmpty()) return@Column
                            if (!wide) {
                                Badge(containerColor = MaterialTheme.colorScheme.secondary) { Text(dayCards.size.toString()) }
                            } else {
                                dayCards.take(MONTH_CHIPS).forEach { item ->
                                    MonthChip(session, item) { actions.openCard(item.card.id) }
                                }
                                if (dayCards.size > MONTH_CHIPS) {
                                    Text(
                                        pluralStringResource(R.plurals.planner_more, dayCards.size - MONTH_CHIPS, dayCards.size - MONTH_CHIPS),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayNumber(date: LocalDate, today: Boolean, inMonth: Boolean, description: String?) {
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(if (today) MaterialTheme.colorScheme.primary else Color.Transparent)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            date.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (today) FontWeight.Bold else null,
            color = when {
                today -> MaterialTheme.colorScheme.onPrimary
                inMonth -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            },
        )
    }
}

@Composable
private fun MonthChip(session: Session, item: PlannerCard, onClick: () -> Unit) {
    val background = item.card.boardId?.let { session.replica.boards[it]?.background }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .padding(start = 3.dp, end = 4.dp)
                .width(3.dp)
                .size(width = 3.dp, height = 14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (item.card.inbox) Palette.background("blue") else Palette.background(background)),
        )
        Text(
            item.card.title,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDecoration = if (item.card.isCompleted) TextDecoration.LineThrough else null,
            modifier = Modifier.padding(vertical = 3.dp),
        )
    }
}
