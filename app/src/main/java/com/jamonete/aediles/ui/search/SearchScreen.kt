package com.jamonete.aediles.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.LocalSearch
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.SavedSearch
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.TextDialog
import com.jamonete.aediles.ui.common.readableWidth
import com.jamonete.aediles.ui.rememberRevision
import java.time.ZoneId

/**
 * Búsqueda de tableros y tarjetas en la réplica local, también sin conexión, con los filtros de
 * docs/busqueda.md (`etiqueta:`, `miembro:yo`, `vence:hoy`, `#42`…) y las búsquedas guardadas de
 * la cuenta.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(session: Session, onBack: () -> Unit) {
    val revision = session.rememberRevision()
    val actions = LocalActions.current
    val resources = LocalResources.current
    // Con TextFieldValue el cursor queda al final cuando un filtro o una búsqueda guardada cambian el texto
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    val query = field.text
    fun setQuery(text: String) {
        field = TextFieldValue(text, TextRange(text.length))
    }
    var naming by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val replica = session.replica
    val zone = remember(revision) { replica.me?.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault() }
    val result = remember(revision, query) { LocalSearch.run(replica, query, zone) }
    val saved = remember(revision) { replica.me?.savedSearches.orEmpty() }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                    title = {
                        TextField(
                            value = field,
                            onValueChange = { field = it },
                            placeholder = { Text(stringResource(R.string.search_hint)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
                            modifier = Modifier.focusRequester(focus),
                        )
                    },
                    actions = {
                        if (query.isNotBlank()) {
                            IconButton(onClick = { setQuery("") }) { Icon(Icons.Filled.Clear, stringResource(R.string.clear_search)) }
                            IconButton(onClick = { naming = true }) { Icon(Icons.Outlined.BookmarkAdd, stringResource(R.string.save_search)) }
                        }
                    },
                )
                FilterRow(query) { setQuery(it) }
            }
        },
    ) { padding ->
        when {
            query.isBlank() -> SavedSearches(
                session, saved, Modifier.padding(padding),
                onOpen = { setQuery(it.query) },
            )
            result.isEmpty -> Box(Modifier.padding(padding)) {
                EmptyState(Icons.Outlined.Search, stringResource(R.string.no_results), stringResource(R.string.try_another_search))
            }
            else -> LazyColumn(Modifier.padding(padding).fillMaxSize().readableWidth()) {
                items(result.boards, key = { "b" + it.id }) { board ->
                    ListItem(
                        headlineContent = { Text(board.name) },
                        supportingContent = { Text(stringResource(R.string.board)) },
                        leadingContent = { Box(Modifier.size(24.dp).background(Palette.background(board.background), RoundedCornerShape(6.dp))) },
                        modifier = Modifier.clickable { actions.openBoard(board.id) },
                    )
                }
                items(result.cards, key = { "c" + it.id }) { card ->
                    val location = if (card.inbox) stringResource(R.string.inbox) else listOfNotNull(
                        card.boardId?.let { replica.boards[it]?.name }, card.listId?.let { replica.lists[it]?.name },
                    ).joinToString(" › ")
                    ListItem(
                        headlineContent = { Text(card.title) },
                        supportingContent = { Text(listOfNotNull(card.number?.let { "#$it" }, location).joinToString(" · ")) },
                        leadingContent = { Icon(if (card.isCompleted) Icons.Outlined.CheckCircle else Icons.AutoMirrored.Outlined.Notes, null) },
                        modifier = Modifier.clickable { actions.openCard(card.id) },
                    )
                }
            }
        }
    }

    if (naming) {
        TextDialog(
            title = stringResource(R.string.save_search),
            label = stringResource(R.string.name),
            initial = query.trim().take(60),
            confirm = stringResource(R.string.save),
            onConfirm = { name ->
                session.saveSearches(saved + SavedSearch(Replica.newId(), name.take(60), query.trim().take(200)))
                actions.showMessage(resources.getString(R.string.search_saved), null)
            },
            onDismiss = { naming = false },
        )
    }
}

/** Filtros frecuentes: cada uno pone o quita su `clave:valor` en la consulta. */
@Composable
private fun FilterRow(query: String, onQuery: (String) -> Unit) {
    val filters = listOf(
        "miembro:yo" to R.string.filter_mine,
        "vence:hoy" to R.string.filter_due_today,
        "vence:semana" to R.string.filter_due_week,
        "es:vencida" to R.string.filter_overdue,
        "es:completada" to R.string.filter_completed,
        "es:archivada" to R.string.filter_archived,
    )
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        filters.forEach { (token, label) ->
            val selected = SearchTokens.has(query, token)
            FilterChip(
                selected = selected,
                onClick = { onQuery(SearchTokens.toggle(query, token)) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

/** Con la búsqueda vacía: las búsquedas guardadas y cómo se escriben los filtros. */
@Composable
private fun SavedSearches(session: Session, saved: List<SavedSearch>, modifier: Modifier, onOpen: (SavedSearch) -> Unit) {
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(modifier.fillMaxSize().readableWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (saved.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.saved_searches),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            items(saved, key = { it.id }) { search ->
                var menu by remember { mutableStateOf(false) }
                ListItem(
                    headlineContent = { Text(search.name) },
                    supportingContent = { Text(search.query, maxLines = 1) },
                    leadingContent = { Icon(Icons.Outlined.BookmarkBorder, null) },
                    trailingContent = {
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.saved_search_menu, search.name)) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menu = false; renaming = search.id })
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.delete)) },
                                    onClick = { menu = false; session.saveSearches(saved.filter { it.id != search.id }) },
                                )
                            }
                        }
                    },
                    modifier = Modifier.clickable { onOpen(search) },
                )
            }
        }
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (saved.isEmpty()) {
                    EmptyState(Icons.Outlined.Search, stringResource(R.string.search), stringResource(R.string.search_description))
                }
                Text(stringResource(R.string.search_filters_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.search_filters_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    renaming?.let { id ->
        val search = saved.firstOrNull { it.id == id } ?: return@let
        TextDialog(
            title = stringResource(R.string.rename_search),
            label = stringResource(R.string.name),
            initial = search.name,
            confirm = stringResource(R.string.save),
            onConfirm = { name -> session.saveSearches(saved.map { if (it.id == id) it.copy(name = name.take(60)) else it }) },
            onDismiss = { renaming = null },
        )
    }
}

/** Poner y quitar un `clave:valor` de la consulta sin tocar el resto. */
object SearchTokens {
    private fun tokens(query: String) = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    fun has(query: String, token: String): Boolean = tokens(query).any { it.equals(token, ignoreCase = true) }

    fun toggle(query: String, token: String): String {
        val current = tokens(query)
        val next = if (current.any { it.equals(token, ignoreCase = true) }) current.filterNot { it.equals(token, ignoreCase = true) } else current + token
        return next.joinToString(" ").let { if (it.isEmpty()) it else "$it " }
    }
}
