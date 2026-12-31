package com.jamonete.aediles.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jamonete.aediles.R
import com.jamonete.aediles.core.AppNotification
import com.jamonete.aediles.core.InvitationRef
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Notifier
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.common.ConfirmDialog
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.common.StatusBanner
import com.jamonete.aediles.ui.common.TopBarActions
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.common.notificationText
import com.jamonete.aediles.ui.common.readableWidth
import com.jamonete.aediles.ui.common.relativeTime
import com.jamonete.aediles.ui.rememberRevision
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(session: Session) {
    val revision = session.rememberRevision()
    val items = remember(revision) { session.replica.notificationsSorted() }
    val unread = remember(revision) { session.replica.unreadCount() }
    val actions = LocalActions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val connection by session.connection.collectAsStateWithLifecycle()
    val online = connection == Session.Connection.Online
    val scope = rememberCoroutineScope()
    var answering by remember { mutableStateOf<String?>(null) }

    fun answer(n: AppNotification, accept: Boolean) {
        val invitation = n.invitation ?: return
        if (answering != null) return
        answering = n.id
        scope.launch {
            try {
                val boardId = session.answerInvitation(invitation.id, accept)
                Notifier.cancel(context, n.id)
                if (boardId != null) actions.openBoard(boardId)
                else actions.showMessage(resources.getString(if (accept) R.string.invitation_accepted else R.string.invitation_declined), null)
            } catch (e: ApiException) {
                actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message.orEmpty(), null)
            } finally {
                answering = null
            }
        }
    }

    var confirmDismissAll by rememberSaveable { mutableStateOf(false) }

    /** Descarta un aviso o todos (`null`): desaparecen al momento y, si el servidor no los borra, vuelven. */
    fun dismiss(id: String?) {
        scope.launch {
            try {
                session.dismissNotifications(id).forEach { Notifier.cancel(context, it) }
            } catch (e: ApiException) {
                actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message.orEmpty(), null)
            }
        }
    }

    if (confirmDismissAll) {
        ConfirmDialog(
            title = stringResource(R.string.dismiss_all_question),
            text = stringResource(R.string.dismiss_all_description),
            confirm = stringResource(R.string.dismiss),
            onConfirm = { dismiss(null) },
            onDismiss = { confirmDismissAll = false },
        )
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.notifications)) },
                    actions = {
                        if (unread > 0) TextButton(onClick = { session.markRead(null) }) { Text(stringResource(R.string.mark_all_read)) }
                        if (items.isNotEmpty()) {
                            IconButton(onClick = { confirmDismissAll = true }) {
                                Icon(Icons.Outlined.DeleteSweep, stringResource(R.string.dismiss_all))
                            }
                        }
                        TopBarActions(session)
                    },
                )
                StatusBanner(session)
            }
        },
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
    ) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.padding(padding)) { EmptyState(Icons.Outlined.Notifications, stringResource(R.string.no_notifications)) }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize().readableWidth()) {
            items(items, key = { it.id }) { n ->
                val isUnread = n.readAt == null
                val invitation = n.invitation?.state()
                val unreadLabel = stringResource(R.string.unread)
                val swipe = rememberSwipeToDismissBoxState()
                SwipeToDismissBox(
                    state = swipe,
                    backgroundContent = {
                        Box(
                            contentAlignment = if (swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart) Alignment.CenterEnd else Alignment.CenterStart,
                            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                        ) { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.onErrorContainer) }
                    },
                    onDismiss = { dismiss(n.id) },
                    modifier = Modifier.animateItem(),
                ) {
                ListItem(
                    headlineContent = { Text(notificationText(resources, n)) },
                    supportingContent = {
                        Column {
                            val state = invitation?.let(::invitationLabel)?.let { stringResource(it) }
                            Text(listOfNotNull(state, n.body, relativeTime(n.createdAt)).joinToString("\n"))
                            if (invitation == InvitationRef.State.Pending) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                    Button(onClick = { answer(n, true) }, enabled = online && answering == null) { Text(stringResource(R.string.accept)) }
                                    OutlinedButton(onClick = { answer(n, false) }, enabled = online && answering == null) {
                                        Text(stringResource(R.string.decline))
                                    }
                                }
                            }
                        }
                    },
                    leadingContent = { n.actor?.let { UserAvatar(it, size = 40.dp, decorative = true) } },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isUnread) {
                                Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary, CircleShape).semantics { contentDescription = unreadLabel })
                            }
                            // Lo mismo que deslizar el aviso, sin gesto
                            IconButton(onClick = { dismiss(n.id) }) { Icon(Icons.Filled.Close, stringResource(R.string.dismiss_notification)) }
                        }
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = if (isUnread) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.clickable {
                        if (isUnread) session.markRead(n.id)
                        n.card?.id?.let { id ->
                            if (id in session.replica.cards) actions.openCard(id)
                            else actions.showMessage(resources.getString(R.string.card_not_available), null)
                        }
                    },
                )
                }
            }
        }
    }
}

/** Lo que pasó con una invitación; `null` mientras se puede responder. */
private fun invitationLabel(state: InvitationRef.State): Int? = when (state) {
    InvitationRef.State.Pending -> null
    InvitationRef.State.Accepted -> R.string.invitation_accepted
    InvitationRef.State.Declined -> R.string.invitation_declined
    InvitationRef.State.Revoked -> R.string.invitation_revoked
    InvitationRef.State.Expired -> R.string.invitation_expired
}
