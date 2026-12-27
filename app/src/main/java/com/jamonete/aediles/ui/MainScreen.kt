package com.jamonete.aediles.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.jamonete.aediles.AppGraph
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.board.AutomationsScreen
import com.jamonete.aediles.ui.board.StatsScreen
import com.jamonete.aediles.ui.board.TableScreen
import com.jamonete.aediles.ui.board.BoardScreen
import com.jamonete.aediles.ui.boards.BoardsScreen
import com.jamonete.aediles.ui.boards.ImportScreen
import com.jamonete.aediles.ui.card.CardPane
import com.jamonete.aediles.ui.card.CardSheet
import com.jamonete.aediles.ui.common.LocalBackgroundImages
import com.jamonete.aediles.ui.common.LocalCoverImages
import com.jamonete.aediles.ui.common.LocalOpenCard
import com.jamonete.aediles.ui.common.WindowWidth
import com.jamonete.aediles.ui.common.createCardFromText
import com.jamonete.aediles.ui.common.windowWidth
import com.jamonete.aediles.ui.inbox.InboxScreen
import com.jamonete.aediles.ui.notifications.NotificationsScreen
import com.jamonete.aediles.ui.planner.PlannerScreen
import com.jamonete.aediles.ui.search.SearchScreen
import com.jamonete.aediles.ui.theme.BoardTheme
import com.jamonete.aediles.ui.theme.LocalListTabs
import com.jamonete.aediles.ui.theme.LocalTintBoards
import com.jamonete.aediles.ui.settings.LicensesScreen
import com.jamonete.aediles.ui.settings.SettingsScreen
import com.jamonete.aediles.ui.share.ShareFilesDialog
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable data class BoardRoute(val id: String)
@Serializable object SettingsRoute
@Serializable object LicensesRoute
@Serializable object SearchRoute
@Serializable data class ImportRoute(val workspaceId: String? = null)
@Serializable data class AutomationsRoute(val boardId: String)
@Serializable data class StatsRoute(val boardId: String)
@Serializable data class TableRoute(val boardId: String? = null, val workspaceId: String? = null)

/** Acciones globales que usan las pantallas. */
class AppActions(
    val openCard: (String) -> Unit,
    val openBoard: (String) -> Unit,
    val openSettings: () -> Unit,
    val openSearch: () -> Unit,
    /** Importar un tablero de Trello, de Aediles o de un CSV (docs/importacion.md), en ese espacio si se indica. */
    val importBoard: (String?) -> Unit,
    /** Automatizaciones de un tablero (docs/automatizaciones.md). */
    val openAutomations: (String) -> Unit,
    /** Estadísticas de un tablero (docs/personalizacion.md#estadísticas). */
    val openStats: (String) -> Unit,
    /** Vista de tabla de un tablero o de un espacio (docs/personalizacion.md#vista-de-tabla). */
    val openTable: (boardId: String?, workspaceId: String?) -> Unit,
    /** Mensaje breve, con *Deshacer* si se pasa [undo]. */
    val showMessage: (String, (() -> Unit)?) -> Unit,
)

val LocalActions = staticCompositionLocalOf<AppActions> { error("AppActions not provided") }

enum class HomeTab { Boards, Inbox, Planner, Notifications }

@Composable
fun MainScreen(graph: AppGraph, session: Session, incoming: MainActivity.Incoming?, onIncomingHandled: () -> Unit) {
    val nav = rememberNavController()
    val resources = LocalResources.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var openCard by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(HomeTab.Boards) }
    var shared by rememberSaveable { mutableStateOf<String?>(null) }
    // Fotos y ficheros compartidos: sus direcciones (una por línea) y el texto que los acompañe
    var sharedFiles by rememberSaveable { mutableStateOf<String?>(null) }
    var sharedFilesText by rememberSaveable { mutableStateOf("") }
    var focusCapture by remember { mutableIntStateOf(0) }

    val actions = remember(nav) {
        AppActions(
            openCard = { openCard = it },
            openBoard = { nav.navigate(BoardRoute(it)) { launchSingleTop = true } },
            openSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
            openSearch = { nav.navigate(SearchRoute) { launchSingleTop = true } },
            importBoard = { nav.navigate(ImportRoute(it)) { launchSingleTop = true } },
            openAutomations = { nav.navigate(AutomationsRoute(it)) { launchSingleTop = true } },
            openStats = { nav.navigate(StatsRoute(it)) { launchSingleTop = true } },
            openTable = { board, workspace -> nav.navigate(TableRoute(board, workspace)) { launchSingleTop = true } },
            showMessage = { message, undo ->
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val result = snackbar.showSnackbar(
                        message,
                        actionLabel = undo?.let { resources.getString(R.string.undo) },
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) undo?.invoke()
                }
            },
        )
    }

    // Avisos de la sincronización (cambios rechazados, conflictos)
    LaunchedEffect(session) {
        session.events.collect { event ->
            if (event is Session.Event.Notice) {
                val text = when (val notice = event.notice) {
                    is Replica.Notice.Rejected -> notice.message ?: resources.getString(R.string.change_not_saved)
                    Replica.Notice.Conflict -> resources.getString(R.string.description_conflict)
                }
                actions.showMessage(text, null)
            }
        }
    }

    // Permiso de notificaciones (Android 13+), pedido una vez dentro de la app
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    LaunchedEffect(incoming) {
        when (incoming) {
            is MainActivity.Incoming.OpenCard -> {
                incoming.notificationId?.let { session.markRead(it) }
                if (incoming.cardId in session.replica.cards) openCard = incoming.cardId
                else actions.showMessage(resources.getString(R.string.card_not_available), null)
            }
            is MainActivity.Incoming.Share -> shared = incoming.text
            is MainActivity.Incoming.ShareFiles -> {
                sharedFilesText = incoming.text
                sharedFiles = incoming.uris.joinToString("\n")
            }
            MainActivity.Incoming.NewCard -> {
                nav.popBackStack(HomeRoute, inclusive = false)
                tab = HomeTab.Inbox
                focusCapture++
            }
            // Atajos del teclado físico (MainActivity.onKeyShortcut)
            MainActivity.Incoming.QuickCapture -> shared = ""
            MainActivity.Incoming.Search -> actions.openSearch()
            MainActivity.Incoming.Settings -> actions.openSettings()
            is MainActivity.Incoming.Tab -> {
                nav.popBackStack(HomeRoute, inclusive = false)
                tab = HomeTab.entries[incoming.index]
            }
            null -> return@LaunchedEffect
        }
        onIncomingHandled()
    }

    // Desde el ancho expandido (tableta), la tarjeta se abre en un panel al lado en vez de en una hoja
    val window = windowWidth()
    val pane = window >= WindowWidth.Expanded
    val paneCard = openCard.takeIf { pane }
    // La última abierta sigue en el panel mientras se cierra
    val lastPaneCard = remember { arrayOfNulls<String>(1) }
    paneCard?.let { lastPaneCard[0] = it }

    val tintBoards by graph.settings.tintBoards.collectAsStateWithLifecycle(false)
    val listTabs by graph.settings.listTabs.collectAsStateWithLifecycle(true)
    // El tablero que se está viendo: con la interfaz teñida, su tarjeta (hoja o panel) lleva su tono
    val entry by nav.currentBackStackEntryAsState()
    val shownBoard = entry?.takeIf { it.destination.hasRoute<BoardRoute>() }?.toRoute<BoardRoute>()?.id
    CompositionLocalProvider(
        LocalActions provides actions,
        LocalOpenCard provides paneCard,
        LocalBackgroundImages provides session.backgrounds,
        LocalCoverImages provides session.covers,
        LocalTintBoards provides tintBoards,
        LocalListTabs provides listTabs,
    ) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { Screens(graph, session, nav, tab, { tab = it }, focusCapture) }
            AnimatedVisibility(
                visible = paneCard != null,
                enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
            ) {
                lastPaneCard[0]?.let { id ->
                    CardBoardTheme(session, id, shownBoard) {
                        Row {
                            VerticalDivider()
                            CardPane(session, id, onDismiss = { openCard = null }, modifier = Modifier.width(if (window >= WindowWidth.Large) 420.dp else 360.dp))
                        }
                    }
                }
            }
        }
        // Atrás (o Esc con teclado) cierra primero el panel
        BackHandler(enabled = paneCard != null) { openCard = null }
        if (!pane) openCard?.let { id -> CardBoardTheme(session, id, shownBoard) { CardSheet(session, id, onDismiss = { openCard = null }) } }
        shared?.let { text -> ShareToInbox(session, text) { shared = null } }
        sharedFiles?.let { list ->
            ShareFilesDialog(session, list.lines().filter { it.isNotBlank() }.map(Uri::parse), sharedFilesText) { sharedFiles = null }
        }
    }
}

@Composable
private fun Screens(graph: AppGraph, session: Session, nav: NavHostController, tab: HomeTab, onTab: (HomeTab) -> Unit, focusCapture: Int) {
    NavHost(nav, startDestination = HomeRoute) {
        composable<HomeRoute> { Home(session, tab, onTab, focusCapture) }
        composable<BoardRoute> { entry -> BoardScreen(session, entry.toRoute<BoardRoute>().id, onBack = { nav.popBackStack() }) }
        composable<SettingsRoute> {
            SettingsScreen(graph, session, onLicenses = { nav.navigate(LicensesRoute) { launchSingleTop = true } }, onBack = { nav.popBackStack() })
        }
        composable<LicensesRoute> { LicensesScreen(onBack = { nav.popBackStack() }) }
        composable<SearchRoute> { SearchScreen(session, onBack = { nav.popBackStack() }) }
        composable<AutomationsRoute> { entry ->
            AutomationsScreen(session, entry.toRoute<AutomationsRoute>().boardId, onBack = { nav.popBackStack() })
        }
        composable<StatsRoute> { entry -> StatsScreen(session, entry.toRoute<StatsRoute>().boardId, onBack = { nav.popBackStack() }) }
        composable<TableRoute> { entry ->
            val route = entry.toRoute<TableRoute>()
            // Desde el tablero, el conmutador vuelve a él
            TableScreen(session, route.boardId, route.workspaceId, onBack = { nav.popBackStack() }, onBoardView = route.boardId?.let { { nav.popBackStack() } })
        }
        composable<ImportRoute> { entry ->
            ImportScreen(
                session,
                entry.toRoute<ImportRoute>().workspaceId,
                onOpenBoard = { nav.navigate(BoardRoute(it)) { popUpTo<ImportRoute> { inclusive = true } } },
                onBack = { nav.popBackStack() },
            )
        }
    }
}

@Composable
private fun Home(session: Session, tab: HomeTab, onTab: (HomeTab) -> Unit, focusCapture: Int) {
    val revision = session.rememberRevision()
    val unread = remember(revision) { session.replica.unreadCount() }
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            item(
                selected = tab == HomeTab.Boards,
                onClick = { onTab(HomeTab.Boards) },
                icon = { Icon(if (tab == HomeTab.Boards) Icons.Filled.Dashboard else Icons.Outlined.Dashboard, null) },
                label = { Text(stringResource(R.string.boards)) },
            )
            item(
                selected = tab == HomeTab.Inbox,
                onClick = { onTab(HomeTab.Inbox) },
                icon = { Icon(if (tab == HomeTab.Inbox) Icons.Filled.Inbox else Icons.Outlined.Inbox, null) },
                label = { Text(stringResource(R.string.inbox_short)) },
            )
            item(
                selected = tab == HomeTab.Planner,
                onClick = { onTab(HomeTab.Planner) },
                icon = { Icon(if (tab == HomeTab.Planner) Icons.Filled.CalendarMonth else Icons.Outlined.CalendarMonth, null) },
                label = { Text(stringResource(R.string.planner)) },
            )
            item(
                selected = tab == HomeTab.Notifications,
                onClick = { onTab(HomeTab.Notifications) },
                icon = {
                    val description = pluralStringResource(R.plurals.unread_notifications, unread, unread)
                    BadgedBox(badge = { if (unread > 0) Badge { Text(unread.coerceAtMost(99).toString()) } }) {
                        Icon(
                            if (tab == HomeTab.Notifications) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                            contentDescription = if (unread > 0) description else null,
                        )
                    }
                },
                label = { Text(stringResource(R.string.notifications)) },
            )
        },
    ) {
        when (tab) {
            HomeTab.Boards -> BoardsScreen(session)
            HomeTab.Inbox -> InboxScreen(session, focusCapture)
            HomeTab.Planner -> PlannerScreen(session)
            HomeTab.Notifications -> NotificationsScreen(session)
        }
    }
}

/** Texto compartido con Aediles: se confirma y va a la bandeja de entrada. */
@Composable
private fun ShareToInbox(session: Session, text: String, onDone: () -> Unit) {
    val actions = LocalActions.current
    val resources = LocalResources.current
    var title by rememberSaveable { mutableStateOf(text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(255)) }
    val focus = remember { FocusRequester() }
    fun add() {
        if (title.isBlank()) return
        session.createCardFromText(Replica.Place.Inbox, text, title = title)
        actions.showMessage(resources.getString(R.string.added_to_inbox), null)
        onDone()
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.add_to_inbox)) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.card_title)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = ::add) { Text(stringResource(R.string.add)) } },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/**
 * Con la interfaz teñida, la tarjeta abierta (hoja en el móvil, panel en la tableta) lleva el tono
 * del tablero que se está viendo, como el resto de la pantalla; si es de otro sitio, no se tiñe.
 */
@Composable
private fun CardBoardTheme(session: Session, cardId: String, shownBoard: String?, content: @Composable () -> Unit) {
    val board = shownBoard?.let { session.replica.boards[it] }
    if (board != null && session.replica.cards[cardId]?.boardId == board.id) BoardTheme(board.background, content) else content()
}
