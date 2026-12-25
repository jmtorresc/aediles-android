package com.jamonete.aediles.ui.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.common.CardTile
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.common.LocalOpenCard
import com.jamonete.aediles.ui.common.StatusBanner
import com.jamonete.aediles.ui.common.TileContext
import com.jamonete.aediles.ui.common.TopBarActions
import com.jamonete.aediles.ui.common.createCardFromText
import com.jamonete.aediles.ui.common.droppedText
import com.jamonete.aediles.ui.common.hasText
import com.jamonete.aediles.ui.common.readableWidth
import com.jamonete.aediles.ui.rememberRevision

/** Bandeja de entrada: captura rápida de tareas propias que luego se mueven a un tablero. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(session: Session, focusCapture: Int) {
    val revision = session.rememberRevision()
    val cards = remember(revision) { session.replica.inboxCards() }
    val tile = remember(revision) { TileContext(watches = session.replica.watches.toSet(), reminders = session.replica.reminders.keys.toSet()) }
    val actions = LocalActions.current
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(focusCapture) { if (focusCapture > 0) focus.requestFocus() }

    val open = LocalOpenCard.current
    var dropping by remember { mutableStateOf(false) }
    val dropTarget = remember(session) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { dropping = true }
            override fun onExited(event: DragAndDropEvent) { dropping = false }
            override fun onEnded(event: DragAndDropEvent) { dropping = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                dropping = false
                return event.droppedText()?.let { session.createCardFromText(Replica.Place.Inbox, it) } != null
            }
        }
    }

    fun capture() {
        if (text.isBlank()) return
        session.apply { createCard(Replica.Place.Inbox, text.trim()) }
        text = ""
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text(stringResource(R.string.inbox)) }, actions = { TopBarActions(session) })
                StatusBanner(session)
            }
        },
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
    ) { padding ->
        // En pantalla dividida, el texto que se arrastra desde otra aplicación se convierte en tarjeta
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .dragAndDropTarget(shouldStartDragAndDrop = { it.hasText() }, target = dropTarget)
                .background(if (dropping) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else Color.Transparent)
                .readableWidth(),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.capture_task)) },
                supportingText = { Text(stringResource(R.string.inbox_private)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { capture() }),
                trailingIcon = { IconButton(onClick = ::capture, enabled = text.isNotBlank()) { Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.add)) } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
            )
            if (cards.isEmpty()) {
                EmptyState(Icons.Outlined.Inbox, stringResource(R.string.inbox_zero), stringResource(R.string.nothing_pending))
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(cards, key = { it.id }) { card ->
                        CardTile(card, tile, Modifier.clickable { actions.openCard(card.id) }, selected = card.id == open)
                    }
                }
            }
        }
    }
}
