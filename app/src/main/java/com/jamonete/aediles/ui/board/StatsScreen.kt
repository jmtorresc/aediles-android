package com.jamonete.aediles.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.BoardStats
import com.jamonete.aediles.core.Fields
import com.jamonete.aediles.core.StatsSum
import com.jamonete.aediles.ui.card.decimalSeparator
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.colorName
import com.jamonete.aediles.ui.theme.isDark
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Estadísticas del tablero (docs/personalizacion.md#estadísticas), con conexión: totales en
 * cifras y barras sencillas por lista, etiqueta, persona y semana. Cada barra lleva su número en
 * texto (las barras solo ayudan a comparar) y la evolución semanal tiene también su tabla.
 *
 * Colores de las series: los dos primeros del orden categórico de referencia (azul y naranja),
 * validados para daltonismo en claro y en oscuro sobre las superficies de la app; el naranja
 * no llega a 3:1 sobre la superficie clara, así que los valores siempre se escriben.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(session: Session, boardId: String, onBack: () -> Unit) {
    val resources = LocalResources.current
    val board = remember { session.replica.boards[boardId] }
    var stats by remember { mutableStateOf<BoardStats?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(boardId, attempt) {
        error = null
        try {
            stats = session.api.boardStats(boardId)
        } catch (e: ApiException) {
            error = if (e.isTransient) resources.getString(R.string.stats_need_connection) else e.message.orEmpty()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
        topBar = {
            TopAppBar(
                navigationIcon = { BackButton(onBack) },
                title = {
                    Column {
                        Text(stringResource(R.string.statistics))
                        board?.let { Text(it.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                    }
                },
                actions = { IconButton(onClick = { attempt++ }) { Icon(Icons.Filled.Refresh, stringResource(R.string.refresh)) } },
            )
        },
    ) { padding ->
        val data = stats
        when {
            data == null && error != null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(Icons.Outlined.QueryStats, error.orEmpty()) { Button(onClick = { attempt++ }) { Text(stringResource(R.string.retry)) } }
            }
            data == null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            // En pantallas anchas, una columna centrada de lectura cómoda
            else -> LazyColumn(
                Modifier.padding(padding).fillMaxSize().wrapContentWidth().widthIn(max = 840.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                item { Totals(data) }
                item {
                    Section(stringResource(R.string.stats_by_list)) {
                        val max = data.lists.maxOfOrNull { it.open } ?: 0
                        data.lists.forEach { list ->
                            val details = buildList {
                                add(pluralStringResource(R.plurals.stats_open, list.open, list.open))
                                if (list.overdue > 0) add(pluralStringResource(R.plurals.stats_overdue, list.overdue, list.overdue))
                                list.avgDaysInList?.let { add(stringResource(R.string.stats_avg_days, formatDays(it))) }
                            }.joinToString(" · ")
                            BarRow(list.name, list.open, max, details)
                        }
                        if (data.lists.isEmpty()) Text(stringResource(R.string.stats_no_lists), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (data.labels.isNotEmpty()) item {
                    Section(stringResource(R.string.stats_by_label)) {
                        val max = data.labels.maxOf { it.count }
                        data.labels.sortedByDescending { it.count }.forEach { label ->
                            BarRow(
                                label.name?.takeIf { it.isNotBlank() } ?: colorName(resources, label.color),
                                label.count,
                                max,
                                pluralStringResource(R.plurals.stats_open, label.count, label.count),
                                dot = Palette.label(label.color),
                            )
                        }
                    }
                }
                if (data.members.isNotEmpty()) item {
                    Section(stringResource(R.string.stats_by_member)) {
                        val max = data.members.maxOf { it.count }
                        data.members.forEach { member ->
                            BarRow(member.name, member.count, max, pluralStringResource(R.plurals.stats_open, member.count, member.count))
                        }
                    }
                }
                // Campos de número que se suman en las listas (docs/personalizacion.md)
                data.sums.forEach { sum -> item(key = "sum-${sum.id}") { Sums(session, data, sum) } }
                if (data.weekly.isNotEmpty()) item { Weekly(data) }
            }
        }
    }
}

/** Colores de las dos series semanales (y de las barras de una serie: el primero). */
@Composable
private fun seriesColors(): Pair<Color, Color> =
    if (MaterialTheme.colorScheme.isDark) Color(0xFF338CED) to Color(0xFFE76624) else Color(0xFF257DE0) to Color(0xFFF47230)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Totals(data: BoardStats) {
    val t = data.totals
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile(t.open, stringResource(R.string.stats_total_open))
        StatTile(t.overdue, stringResource(R.string.stats_total_overdue), alert = t.overdue > 0)
        StatTile(t.dueWeek, stringResource(R.string.stats_total_due_week))
        StatTile(t.blocked, stringResource(R.string.stats_total_blocked), alert = t.blocked > 0)
        StatTile(t.noDue, stringResource(R.string.stats_total_no_due))
        StatTile(t.completed, stringResource(R.string.stats_total_completed))
        StatTile(t.archived, stringResource(R.string.stats_total_archived))
    }
}

@Composable
private fun StatTile(value: Int, label: String, alert: Boolean = false) {
    val number = NumberFormat.getIntegerInstance().format(value)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (alert) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.widthIn(min = 120.dp).clearAndSetSemantics { contentDescription = "$label: $number" },
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                number,
                style = MaterialTheme.typography.headlineMedium,
                color = if (alert) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (alert) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        content()
    }
}

/**
 * Suma de un campo: el total y cómo se reparte por lista y por persona (las tarjetas de varias
 * personas cuentan para cada una).
 */
@Composable
private fun Sums(session: Session, data: BoardStats, sum: StatsSum) {
    val decimal = decimalSeparator()
    fun text(value: Double) = Fields.formatNumber(value, decimal) + (sum.unit?.let { " $it" } ?: "")
    val listNames = remember(data) { data.lists.associate { it.id to it.name } }
    val memberNames = remember(data) { data.members.associate { it.id to it.name } }
    Section(stringResource(R.string.stats_sum_title, sum.name)) {
        val total = text(sum.total)
        val label = stringResource(R.string.stats_sum_total)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(min = 120.dp).clearAndSetSemantics { contentDescription = "$label: $total" },
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(total, style = MaterialTheme.typography.headlineMedium)
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (sum.lists.isNotEmpty()) {
            Text(stringResource(R.string.stats_by_list), style = MaterialTheme.typography.titleSmall)
            val max = sum.lists.maxOf { it.total }
            // En el orden de las listas del tablero
            val order = data.lists.map { it.id }
            sum.lists.sortedBy { order.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } }.forEach { entry ->
                BarRow(listNames[entry.id] ?: session.replica.lists[entry.id]?.name.orEmpty(), entry.total, max, text(entry.total))
            }
        }
        if (sum.members.isNotEmpty()) {
            Text(stringResource(R.string.stats_by_member), style = MaterialTheme.typography.titleSmall)
            val max = sum.members.maxOf { it.total }
            sum.members.forEach { entry ->
                BarRow(memberNames[entry.id] ?: session.replica.userById(entry.id)?.name.orEmpty(), entry.total, max, text(entry.total))
            }
        }
    }
}

/** Fila con nombre, barra proporcional al máximo y el número escrito (también para TalkBack). */
@Composable
private fun BarRow(name: String, value: Int, max: Int, details: String, dot: Color? = null) =
    BarRow(name, value.toDouble(), max.toDouble(), details, dot)

@Composable
private fun BarRow(name: String, value: Double, max: Double, details: String, dot: Color? = null) {
    val (color, _) = seriesColors()
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$name: $details" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            dot?.let { Box(Modifier.size(10.dp).background(it, CircleShape)); Spacer(Modifier.width(6.dp)) }
            Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(10.dp)) {
            // Fondo recesivo y la barra desde el origen, con el extremo redondeado
            Box(Modifier.fillMaxWidth().fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp)))
            if (value > 0 && max > 0) {
                Box(
                    Modifier.fillMaxWidth((value / max).toFloat().coerceIn(0f, 1f)).fillMaxHeight()
                        .background(color, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)),
                )
            }
        }
    }
}

/** Creadas y completadas por semana: barras agrupadas con leyenda, y la tabla con los números. */
@Composable
private fun Weekly(data: BoardStats) {
    val (created, completed) = seriesColors()
    val max = data.weekly.maxOf { maxOf(it.created, it.completed) }.coerceAtLeast(1)
    val format = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT) }
    val short = remember { DateTimeFormatter.ofPattern("d MMM") }
    var table by rememberSaveable { mutableStateOf(false) }
    val createdLabel = stringResource(R.string.stats_created)
    val completedLabel = stringResource(R.string.stats_completed)
    Section(stringResource(R.string.stats_by_week)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend(created, createdLabel)
            Legend(completed, completedLabel)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { table = !table }) { Text(stringResource(if (table) R.string.stats_hide_table else R.string.stats_show_table)) }
        }
        val summary = data.weekly.joinToString("; ") { w ->
            "${weekLabel(w.week, format)}: $createdLabel ${w.created}, $completedLabel ${w.completed}"
        }
        Row(
            Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = summary },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            val last = data.weekly.lastIndex
            data.weekly.forEachIndexed { index, w ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        WeekBar(w.created, max, created)
                        WeekBar(w.completed, max, completed)
                    }
                    // Una fecha cada tres semanas (y siempre la última), para que no se pisen en el móvil
                    Text(
                        if ((last - index) % 3 == 0) runCatching { LocalDate.parse(w.week).format(short) }.getOrDefault(w.week) else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        softWrap = false,
                        maxLines = 1,
                        modifier = Modifier.wrapContentWidth(unbounded = true),
                    )
                }
            }
        }
        HorizontalDivider()
        if (table) {
            Column {
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(stringResource(R.string.stats_week), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text(createdLabel, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(96.dp))
                    Text(completedLabel, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(96.dp))
                }
                data.weekly.asReversed().forEach { w ->
                    Row(Modifier.padding(vertical = 2.dp)) {
                        Text(weekLabel(w.week, format), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(w.created.toString(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
                        Text(w.completed.toString(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekBar(value: Int, max: Int, color: Color) {
    val fraction = value.toFloat() / max
    Box(Modifier.width(8.dp).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
        if (value > 0) {
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(fraction.coerceAtLeast(0.02f))
                    .background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
            )
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

private fun weekLabel(week: String, format: DateTimeFormatter): String =
    runCatching { LocalDate.parse(week).format(format) }.getOrDefault(week)

private fun formatDays(days: Double): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(days)
