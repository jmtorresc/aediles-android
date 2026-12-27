package com.jamonete.aediles.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.BoardList
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.FractionalIndex
import com.jamonete.aediles.core.LocalSearch
import com.jamonete.aediles.core.Replica
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.ui.moderation.ModerationDialogs
import com.jamonete.aediles.ui.moderation.ReportMenuItem
import com.jamonete.aediles.ui.moderation.rememberModeration
import com.jamonete.aediles.core.SearchQuery
import com.jamonete.aediles.ui.card.decimalSeparator
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.boards.NewBoardDialog
import com.jamonete.aediles.ui.card.CustomFieldsDialog
import com.jamonete.aediles.ui.common.BoardImage
import com.jamonete.aediles.ui.common.CardTile
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.common.LocalOpenCard
import com.jamonete.aediles.ui.common.StatusBanner
import com.jamonete.aediles.ui.common.Palette
import com.jamonete.aediles.ui.common.TextDialog
import com.jamonete.aediles.ui.common.TileContext
import com.jamonete.aediles.ui.common.WindowWidth
import com.jamonete.aediles.ui.common.createCardFromText
import com.jamonete.aediles.ui.common.droppedText
import com.jamonete.aediles.ui.common.hasText
import com.jamonete.aediles.ui.common.mirrorSources
import com.jamonete.aediles.ui.common.rootPosition
import com.jamonete.aediles.ui.common.windowWidth
import com.jamonete.aediles.ui.rememberRevision
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TopAppBarDefaults
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jamonete.aediles.core.Automation
import com.jamonete.aediles.core.Background
import com.jamonete.aediles.core.PresenceViewer
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.theme.BoardTheme
import com.jamonete.aediles.ui.theme.LocalListTabs
import com.jamonete.aediles.ui.theme.LocalTintBoards

/**
 * Estado del arrastre en el tablero (coordenadas de la raíz): una tarjeta, una lista o el texto
 * que otra aplicación arrastra sobre el tablero en pantalla dividida.
 */
@Stable
private class DragState {
    var card by mutableStateOf<Card?>(null)
    var list by mutableStateOf<BoardList?>(null)
    var external by mutableStateOf(false)
    var pointer by mutableStateOf(Offset.Zero)
    var grab by mutableStateOf(Offset.Zero)
    var width by mutableFloatStateOf(0f)
    /** Lo que está a la vista, por id: tarjetas, columnas, sus cabeceras y su zona desplazable. */
    val items = mutableStateMapOf<String, Rect>()
    val columns = mutableStateMapOf<String, Rect>()
    val headers = mutableStateMapOf<String, Rect>()
    val bodies = mutableStateMapOf<String, Rect>()
    val scrollers = mutableMapOf<String, LazyListState>()
    var container by mutableStateOf(Rect.Zero)
    /** Tarjetas visibles por id (para saber cuál se coge). */
    val known = mutableMapOf<String, Card>()
    /** Listas del tablero y si se pueden arrastrar, al día para el gesto. */
    var lists: List<BoardList> = emptyList()
    var listsMovable = false
    /**
     * Ancho de cada lista en la vista alejada del móvil (0 en columnas, que ya se ven varias), y
     * dónde está cada una: aparte de [columns], porque debajo sigue la página de la lista.
     */
    var overviewWidth = 0f
    val overview = mutableStateMapOf<String, Rect>()

    val active get() = card != null || list != null || external
    /** Se está colocando una tarjeta: una que se mueve o la que se creará con el texto soltado. */
    val placing get() = card != null || external

    fun cardAt(point: Offset): String? = items.entries.firstOrNull { it.value.contains(point) }?.key
    fun headerAt(point: Offset): String? = headers.entries.firstOrNull { it.value.contains(point) }?.key
    fun listUnder(lists: List<BoardList>): BoardList? =
        lists.firstOrNull { columns[it.id]?.let { r -> pointer.x in r.left..r.right } == true }

    /** Lista bajo el puntero y posición de inserción en ella (sin contar la tarjeta que se mueve). */
    fun target(lists: List<BoardList>, cards: Map<String, List<Card>>): Pair<String, Int>? {
        val list = listUnder(lists) ?: return null
        val dragged = card?.id
        val others = cards[list.id].orEmpty().filter { it.id != dragged }
        // Solo cuentan las que están a la vista: al desplazar, las demás guardan su última posición
        val visible = scrollers[list.id]?.layoutInfo?.visibleItemsInfo?.mapTo(HashSet()) { it.key }
        val shown = others.withIndex().mapNotNull { (index, other) ->
            items[other.id]?.takeIf { visible == null || other.id in visible }?.let { index to it }
        }
        // Sin tarjetas a la vista: arriba de lo que se ve o, en una lista plegada, al final
        if (shown.isEmpty()) return list.id to (scrollers[list.id]?.firstVisibleItemIndex ?: others.size).coerceAtMost(others.size)
        return list.id to (shown.firstOrNull { it.second.center.y > pointer.y }?.first ?: (shown.last().first + 1))
    }

    /** Posición de inserción de la lista que se arrastra entre las demás. */
    fun listTarget(): Int {
        val dragged = list?.id
        val others = lists.filter { it.id != dragged }
        val places = if (overviewWidth > 0f) overview else columns
        val shown = others.withIndex().mapNotNull { (index, other) -> places[other.id]?.let { index to it } }
        if (shown.isEmpty()) return others.size
        return shown.firstOrNull { it.second.center.x > pointer.x }?.first ?: (shown.last().first + 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(session: Session, boardId: String, onBack: () -> Unit) {
    val revision = session.rememberRevision()
    val background = remember(revision) { session.replica.boards[boardId]?.background ?: Background() }
    // Quién más ve el tablero (docs/sincronizacion.md#presencia): mientras esta pantalla esté abierta
    DisposableEffect(boardId) {
        session.enterBoard(boardId)
        onDispose { session.leaveBoard(boardId) }
    }
    BoardTheme(background) { BoardContent(session, boardId, onBack) }
}

@Composable
private fun BoardContent(session: Session, boardId: String, onBack: () -> Unit) {
    val revision = session.rememberRevision()
    val replica = session.replica
    val board = remember(revision) { replica.boards[boardId] }
    val workspace = remember(revision) { board?.let { replica.workspaces[it.workspaceId]?.name } }
    val lists = remember(revision) { replica.listsOf(boardId) }
    val allCards = remember(revision) { lists.associate { it.id to replica.cardsOfList(it.id) } }
    // Filtro del tablero (docs/busqueda.md), recordado en este dispositivo para cada tablero
    val filterKey = "filter:$boardId"
    var filter by rememberSaveable(boardId) { mutableStateOf(replica.viewPref(filterKey).orEmpty()) }
    var filterOpen by rememberSaveable(boardId) { mutableStateOf(filter.isNotBlank()) }
    LaunchedEffect(filter) {
        delay(400)
        session.apply { setViewPref(filterKey, filter.trim()) }
    }
    val filtering = remember(filter) { !SearchQuery.parse(filter).isEmpty }
    // Con el filtro se ven (y se arrastran) solo las que coinciden
    val cards = remember(revision, filter) {
        if (!filtering) allCards else allCards.mapValues { (_, inList) -> LocalSearch.filter(replica, inList, filter) }
    }
    // Listas plegadas en columnas, también por dispositivo
    var viewVersion by remember { mutableIntStateOf(0) }
    val collapsed = remember(revision, viewVersion) { lists.filter { replica.viewPref("collapsed:${it.id}") != null }.map { it.id }.toSet() }
    fun setCollapsed(listId: String, value: Boolean) {
        session.apply { setViewPref("collapsed:$listId", if (value) "1" else null) }
        viewVersion++
    }
    val sumFields = remember(revision) { replica.fieldsOf(boardId).filter { it.type == "number" && it.sumInLists }.sortedBy { it.position } }
    val boardLabels = remember(revision) { replica.labelsOf(boardId).sortedBy { it.position } }
    val decimal = decimalSeparator()
    val headerResources = LocalResources.current
    val headers = remember(revision, filter, decimal) {
        lists.associate { list ->
            list.id to listHeaderInfo(headerResources, list, cards[list.id].orEmpty(), allCards[list.id]?.size ?: 0, filtering, sumFields, decimal)
        }
    }
    val tile = remember(revision) {
        val base = TileContext(
            labels = replica.labelsOf(boardId).associateBy { it.id },
            members = replica.membersOf(boardId).associate { it.user.id to it.user },
            showLabelNames = replica.me?.colorblindMode == true,
            watches = replica.watches.toSet(),
            reminders = replica.reminders.keys.toSet(),
            fields = replica.fieldsOf(boardId),
            showCovers = replica.boards[boardId]?.settings?.showCovers ?: true,
        )
        // Las espejo se pintan con su original (docs/personalizacion.md#tarjetas-espejo)
        base.copy(
            mirrors = mirrorSources(replica, allCards.values.flatten(), base),
            blocked = allCards.values.flatten().filter { replica.isBlocked(it) }.map { it.id }.toSet(),
        )
    }
    val loaded = remember(revision) { boardId in replica.loadedBoards }
    var loadFailed by remember { mutableStateOf(false) }
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val drag = remember { DragState() }
    var addingCardTo by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    // Denunciar el tablero (docs/moderacion.md)
    val moderation = rememberModeration()
    // En pantallas anchas (tableta, plegable abierto, pantalla dividida amplia) se ven varias listas
    // a la vez, cada una con su «Añadir tarjeta»; en el móvil, una por página
    val window = windowWidth()
    val columnsMode = window >= WindowWidth.Medium
    // Móvil: con las pestañas, un botón flotante añade a la lista que se ve; sin ellas (Ajustes),
    // cada lista lleva su «Añadir tarjeta» al pie, como en columnas
    val listTabs = LocalListTabs.current
    val columnWidth = if (window >= WindowWidth.Large) 320.dp else 296.dp
    val row = rememberLazyListState()
    val overviewRow = rememberLazyListState()
    var composing by rememberSaveable { mutableStateOf<String?>(null) }
    var addingList by rememberSaveable { mutableStateOf(false) }
    val presence by session.presence.collectAsStateWithLifecycle()
    val viewers = presence[boardId].orEmpty()
    val resources = LocalResources.current
    // Botones de tablero (docs/automatizaciones.md#botones): con conexión, para administradores y miembros
    var boardButtons by remember { mutableStateOf<List<Automation>>(emptyList()) }
    val canPress = remember(revision) { replica.boards[boardId]?.canEdit == true }
    LaunchedEffect(boardId, canPress, menu) {
        if (canPress) runCatching { session.api.automations(boardId) }.getOrNull()?.let { all -> boardButtons = all.filter { it.isBoardButton } }
    }
    fun press(button: Automation) {
        scope.launch {
            try {
                val runs = session.api.pressAutomation(button.id, null)
                actions.showMessage(resources.getQuantityString(R.plurals.button_runs, runs, button.name, runs), null)
                session.sync()
            } catch (e: ApiException) {
                actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message.orEmpty(), null)
            }
        }
    }

    LaunchedEffect(boardId, loaded) {
        if (!loaded && replica.boards.containsKey(boardId)) {
            try {
                session.loadBoard(boardId)
            } catch (e: ApiException) {
                if (e is ApiException.Http && e.status == 404) session.apply { purgeBoard(boardId) } else loadFailed = true
            }
        }
    }

    if (board == null) {
        Scaffold(topBar = { TopAppBar(title = {}, navigationIcon = { BackButton(onBack) }) }) { padding ->
            Box(Modifier.padding(padding)) {
                EmptyState(Icons.Outlined.Dashboard, stringResource(R.string.board_not_available), stringResource(R.string.board_not_available_description))
            }
        }
        return
    }
    val canEdit = board.canEdit
    val pageCount = lists.size + if (canEdit) 1 else 0
    val pager = rememberPagerState(pageCount = { pageCount })
    val currentList = lists.getOrNull(pager.currentPage)

    /**
     * Deja a la vista la tarjeta que acaba de llegar a [index]: si cae por encima de la primera
     * visible, la lista mantendría su posición y la dejaría justo fuera de la vista.
     */
    fun reveal(listId: String, index: Int) {
        val state = drag.scrollers[listId] ?: return
        if (index > state.firstVisibleItemIndex) return
        scope.launch {
            delay(100)
            state.animateScrollToItem(index)
        }
    }

    fun moveTo(cardId: String, listId: String, index: Int) {
        val others = cards[listId].orEmpty().filter { it.id != cardId }
        val at = index.coerceIn(0, others.size)
        val position = FractionalIndex.positionBetween(others.getOrNull(at - 1)?.position, others.getOrNull(at)?.position)
        val current = cards.values.flatten().firstOrNull { it.id == cardId }
        // Soltar en el mismo sitio no cambia nada
        if (current?.listId == listId && cards[listId].orEmpty().indexOfFirst { it.id == cardId } == at) return
        session.apply { moveCard(cardId, Replica.Place.InList(listId), position) }
        reveal(listId, at)
    }

    fun moveList(list: BoardList, index: Int): Boolean {
        val others = lists.filter { it.id != list.id }
        if (index !in 0..others.size || lists.indexOf(list) == index) return false
        val position = FractionalIndex.positionBetween(others.getOrNull(index - 1)?.position, others.getOrNull(index)?.position)
        session.apply { updateList(list.id, position = position) }
        return true
    }

    /** Texto soltado desde otra aplicación: una tarjeta nueva donde se suelta. */
    fun createFromText(text: String): Boolean {
        val (listId, index) = drag.target(lists, cards) ?: return false
        val siblings = cards[listId].orEmpty()
        val at = index.coerceIn(0, siblings.size)
        val position = FractionalIndex.positionBetween(siblings.getOrNull(at - 1)?.position, siblings.getOrNull(at)?.position)
        val created = session.createCardFromText(Replica.Place.InList(listId), text, position) != null
        if (created) reveal(listId, at)
        return created
    }

    // El gesto vive mientras dure la pantalla: al soltar debe ver las listas y tarjetas actuales
    val dropCard by rememberUpdatedState { card: Card ->
        drag.target(lists, cards)?.let { (listId, index) -> moveTo(card.id, listId, index) }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val dropList by rememberUpdatedState { list: BoardList ->
        val index = drag.listTarget()
        moveList(list, index)
        // En el móvil, la página de la lista en su nuevo sitio (o en el mismo, si no se ha movido)
        if (!columnsMode) scope.launch { pager.scrollToPage(index.coerceIn(0, (lists.size - 1).coerceAtLeast(0))) }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val dropText by rememberUpdatedState(::createFromText)
    val currentLists by rememberUpdatedState(lists)
    SideEffect {
        drag.lists = lists
        drag.listsMovable = canEdit && lists.size > 1
        drag.overviewWidth = if (columnsMode) 0f else with(density) { OVERVIEW_WIDTH.toPx() }
    }
    val textTarget = remember(drag) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                drag.pointer = event.rootPosition()
                drag.external = true
            }
            override fun onMoved(event: DragAndDropEvent) { drag.pointer = event.rootPosition() }
            override fun onExited(event: DragAndDropEvent) { drag.external = false }
            override fun onEnded(event: DragAndDropEvent) { drag.external = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                drag.pointer = event.rootPosition()
                val created = event.droppedText()?.let { dropText(it) } == true
                drag.external = false
                return created
            }
        }
    }

    // Mientras se arrastra, cerca de un borde se desplaza solo: las columnas (o las listas de la
    // vista alejada) en horizontal y la lista bajo el dedo en vertical. En el móvil, con una
    // tarjeta, se pasa de página tras una pausa.
    val edge = with(density) { 56.dp.toPx() }
    val speed = with(density) { 900.dp.toPx() }
    LaunchedEffect(drag.active, columnsMode) {
        if (!drag.active) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
            last = now
            val pointer = drag.pointer
            if (columnsMode || drag.list != null) {
                val dx = edgeFactor(pointer.x, drag.container.left, drag.container.right, edge)
                if (dx != 0f) (if (columnsMode) row else overviewRow).scrollBy(dx * speed * seconds)
            }
            if (drag.placing) {
                val list = drag.listUnder(currentLists)
                val body = list?.let { drag.bodies[it.id] }
                val state = list?.let { drag.scrollers[it.id] }
                if (body != null && state != null) {
                    val dy = edgeFactor(pointer.y, body.top, body.bottom, edge)
                    if (dy != 0f) state.scrollBy(dy * speed * seconds)
                }
            }
        }
    }
    LaunchedEffect(drag.placing, columnsMode, drag.pointer.x < drag.container.left + edge, drag.pointer.x > drag.container.right - edge) {
        if (!drag.placing || columnsMode) return@LaunchedEffect
        val direction = when {
            drag.pointer.x < drag.container.left + edge -> -1
            drag.pointer.x > drag.container.right - edge -> 1
            else -> 0
        }
        while (direction != 0) {
            delay(500)
            val next = (pager.currentPage + direction).coerceIn(0, (lists.size - 1).coerceAtLeast(0))
            if (next == pager.currentPage) break
            pager.animateScrollToPage(next)
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    // Con la interfaz teñida, la barra lleva el tono del tablero
                    colors = if (LocalTintBoards.current) TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) else TopAppBarDefaults.topAppBarColors(),
                    navigationIcon = { BackButton(onBack) },
                    title = {
                        Column {
                            Text(board.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            workspace?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    },
                    actions = {
                        if (viewers.isNotEmpty()) Viewers(viewers)
                        // Filtro del tablero: con uno puesto, el botón lo marca aunque la barra esté cerrada
                        IconToggleButton(checked = filterOpen, onCheckedChange = { filterOpen = it }) {
                            BadgedBox(badge = { if (filtering) Badge() }) {
                                Icon(Icons.Outlined.FilterList, stringResource(if (filtering) R.string.board_filter_on else R.string.board_filter))
                            }
                        }
                        // Conmutador «Tablero / Tabla» (docs/personalizacion.md#vista-de-tabla); en el móvil, en
                        // el menú, para que el nombre del tablero quepa
                        if (window >= WindowWidth.Medium) {
                            IconButton(onClick = { actions.openTable(boardId, null) }) { Icon(TableIcon, stringResource(R.string.view_as_table)) }
                        }
                        if (window >= WindowWidth.Medium) {
                            IconToggleButton(checked = board.starred, onCheckedChange = { starred -> session.apply { star(boardId, starred) } }) {
                                Icon(
                                    if (board.starred) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    stringResource(if (board.starred) R.string.unstar_board else R.string.star_board),
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.board_menu)) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (window < WindowWidth.Medium) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(if (board.starred) R.string.unstar_board else R.string.star_board)) },
                                        leadingIcon = { Icon(if (board.starred) Icons.Filled.Star else Icons.Filled.StarBorder, null) },
                                        onClick = { menu = false; session.apply { star(boardId, !board.starred) } },
                                    )
                                    DropdownMenuItem(text = { Text(stringResource(R.string.view_as_table)) }, onClick = { menu = false; actions.openTable(boardId, null) })
                                }
                                if (board.isAdmin) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.board_settings)) }, onClick = { menu = false; dialog = "settings" })
                                }
                                DropdownMenuItem(text = { Text(stringResource(R.string.members)) }, onClick = { menu = false; dialog = "members" })
                                DropdownMenuItem(text = { Text(stringResource(R.string.custom_fields)) }, onClick = { menu = false; dialog = "fields" })
                                if (board.canEdit) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.automations)) }, onClick = { menu = false; actions.openAutomations(boardId) })
                                }
                                DropdownMenuItem(text = { Text(stringResource(R.string.statistics)) }, onClick = { menu = false; actions.openStats(boardId) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.archived_items)) }, onClick = { menu = false; dialog = "archived" })
                                if (board.canEdit) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.card_trash)) }, onClick = { menu = false; dialog = "trash" })
                                }
                                DropdownMenuItem(text = { Text(stringResource(R.string.copy_board)) }, onClick = { menu = false; dialog = "copy" })
                                // Como en el servidor: solo miembros y administradores
                                if (board.canEdit) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.export_board)) }, onClick = { menu = false; dialog = "export" })
                                }
                                if (boardButtons.isNotEmpty()) {
                                    HorizontalDivider()
                                    boardButtons.forEach { button ->
                                        DropdownMenuItem(
                                            text = { Text(button.name) },
                                            leadingIcon = { Icon(Icons.Outlined.Bolt, null) },
                                            onClick = { menu = false; press(button) },
                                        )
                                    }
                                    HorizontalDivider()
                                }
                                ReportMenuItem { menu = false; moderation.report(ReportSubject(ReportSubject.Type.Board, boardId)) }
                                if (board.isAdmin) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.delete_board)) }, onClick = { menu = false; dialog = "delete" })
                                }
                            }
                        }
                    },
                )
                StatusBanner(session)
                if (board.isTemplate && board.closedAt == null) TemplateBanner { dialog = "copy" }
                if (filterOpen) BoardFilterBar(filter, boardLabels) { filter = it }
                if (!columnsMode && listTabs && loaded && lists.isNotEmpty()) {
                    PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage.coerceAtMost(pageCount - 1), edgePadding = 8.dp) {
                        lists.forEachIndexed { index, list ->
                            Tab(
                                selected = pager.currentPage == index,
                                onClick = { scope.launch { pager.animateScrollToPage(index) } },
                                text = {
                                    val info = headers[list.id]
                                    val tabDescription = info?.let { stringResource(R.string.tab_list_description, list.name, it.description) } ?: list.name
                                    Text(
                                        "${list.name} · ${info?.count ?: 0}",
                                        maxLines = 1,
                                        color = if (info?.over == true) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified,
                                        modifier = Modifier.semantics { contentDescription = tabDescription },
                                    )
                                },
                            )
                        }
                        if (canEdit) {
                            Tab(
                                selected = pager.currentPage == lists.size,
                                onClick = { scope.launch { pager.animateScrollToPage(lists.size) } },
                                icon = { Icon(Icons.Filled.Add, stringResource(R.string.add_list)) },
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            // En columnas cada lista tiene su «Añadir tarjeta»: el botón flotante no sabría a cuál.
            // Tampoco lo hay en el móvil sin pestañas, donde va al pie de cada lista
            if (!columnsMode && listTabs && canEdit && currentList != null && drag.card == null) {
                val label = stringResource(R.string.add_card)
                ExtendedFloatingActionButton(
                    onClick = { addingCardTo = currentList.id },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text(label) },
                    // El texto del botón extendido no llega a los servicios de accesibilidad: se nombra aquí
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
        },
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                // Con el teclado abierto las columnas se acortan: el campo del pie sigue a la vista
                .imePadding()
                .fillMaxSize()
                .background(Palette.background(board.background))
                .onGloballyPositioned { drag.container = it.boundsInRoot() }
                .then(
                    if (canEdit) {
                        Modifier
                            .dragItems(drag, onStart = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }, onDropCard = { dropCard(it) }, onDropList = { dropList(it) })
                            .dragAndDropTarget(shouldStartDragAndDrop = { it.hasText() }, target = textTarget)
                    } else {
                        Modifier
                    },
                ),
        ) {
            BoardImage(board)
            when {
                !loaded && loadFailed -> EmptyState(
                    Icons.Outlined.CloudOff,
                    stringResource(R.string.not_available_offline),
                    stringResource(R.string.not_available_offline_description),
                )
                !loaded -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                columnsMode -> BoardColumns(
                    session, boardId, lists, cards, tile, canEdit, drag, row, columnWidth,
                    allCards = allCards,
                    headers = headers,
                    filtering = filtering,
                    collapsed = collapsed,
                    onCollapse = ::setCollapsed,
                    composing = composing,
                    onCompose = { listId -> composing = listId },
                    addingList = addingList,
                    onAddingList = { addingList = it },
                    onMoveList = { list, delta -> moveList(list, lists.indexOf(list) + delta) },
                    onMoveCard = ::moveTo,
                )
                else -> BoardPager(
                    session, boardId, lists, cards, tile, canEdit, drag, pager,
                    allCards = allCards,
                    headers = headers,
                    filtering = filtering,
                    footer = !listTabs,
                    composing = composing,
                    onCompose = { listId -> composing = listId },
                    onMoveList = { list, delta ->
                        val index = lists.indexOf(list) + delta
                        if (moveList(list, index)) scope.launch { pager.animateScrollToPage(index) }
                    },
                    onMoveCard = ::moveTo,
                )
            }
            // Móvil: al coger una lista, el tablero se aleja para ver varias y llevarla a su sitio
            AnimatedVisibility(
                visible = !columnsMode && drag.list != null,
                enter = fadeIn() + scaleIn(initialScale = 1.4f),
                exit = fadeOut(),
            ) {
                BoardOverview(lists, cards, headers, drag, overviewRow, start = pager.currentPage, background = Palette.background(board.background))
            }
            // Lo que se arrastra, siguiendo al dedo
            val ghost = drag.pointer - drag.grab - drag.container.topLeft
            val ghostModifier = Modifier
                .offset { IntOffset(ghost.x.roundToInt(), ghost.y.roundToInt()) }
                .width(with(density) { drag.width.toDp() })
                .graphicsLayer { rotationZ = 2f; scaleX = 1.03f; scaleY = 1.03f }
            drag.card?.let { card ->
                Box(ghostModifier.shadow(8.dp, RoundedCornerShape(12.dp))) { CardTile(card, tile) }
            }
            drag.list?.takeIf { !columnsMode }?.let { list ->
                OverviewList(list, cards[list.id].orEmpty(), headers[list.id], ghostModifier.shadow(8.dp, RoundedCornerShape(12.dp)))
            }
            drag.list?.takeIf { columnsMode }?.let { list ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = ghostModifier.shadow(8.dp, RoundedCornerShape(16.dp)),
                ) {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        headers[list.id]?.let { ListHeader(list.name, it) }
                        Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            cards[list.id].orEmpty().take(3).forEach { CardTile(it, tile) }
                        }
                    }
                }
            }
        }
    }

    addingCardTo?.let { listId -> AddCardSheet(session, listId) { addingCardTo = null } }
    ModerationDialogs(session, moderation) { actions.showMessage(it, null) }
    when (dialog) {
        "settings" -> BoardSettingsDialog(session, board, scope) { dialog = null }
        "members" -> MembersDialog(session, boardId) { dialog = null }
        "archived" -> ArchivedDialog(session, boardId) { dialog = null }
        "trash" -> DeletedCardsDialog(session, boardId) { dialog = null }
        "delete" -> DeleteBoardDialog(session, board, scope, onDeleted = onBack) { dialog = null }
        "fields" -> CustomFieldsDialog(session, boardId, canEdit && board.closedAt == null) { dialog = null }
        "copy" -> NewBoardDialog(session, source = boardId) { dialog = null }
        "export" -> ExportBoardDialog(session, board) { dialog = null }
    }
}

/** Cuánto empuja el puntero hacia un borde: de -1 (inicio) a 1 (final); 0 lejos de ambos. */
internal fun edgeFactor(value: Float, start: Float, end: Float, zone: Float): Float = when {
    value < start - zone || value > end + zone -> 0f
    value < start + zone -> -((start + zone - value) / zone).coerceIn(0f, 1f)
    value > end - zone -> ((value - (end - zone)) / zone).coerceIn(0f, 1f)
    else -> 0f
}

/** Móvil: una lista por página, dejando asomar la siguiente, y la última para añadir otra. */
@Composable
private fun BoardPager(
    session: Session,
    boardId: String,
    lists: List<BoardList>,
    cards: Map<String, List<Card>>,
    tile: TileContext,
    canEdit: Boolean,
    drag: DragState,
    pager: PagerState,
    allCards: Map<String, List<Card>>,
    headers: Map<String, ListHeaderInfo>,
    filtering: Boolean,
    /** Sin pestañas: «Añadir tarjeta» al pie de cada lista en vez del botón flotante. */
    footer: Boolean,
    composing: String?,
    onCompose: (String?) -> Unit,
    onMoveList: (BoardList, Int) -> Unit,
    onMoveCard: (String, String, Int) -> Unit,
) {
    val actions = LocalActions.current
    HorizontalPager(
        state = pager,
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
        pageSpacing = 12.dp,
        beyondViewportPageCount = 1,
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val list = lists.getOrNull(page)
        if (list == null) {
            AddListPage(session, boardId, Modifier.fillMaxWidth())
        } else {
            ListColumn(
                session, list, cards[list.id].orEmpty(), lists, tile, canEdit, drag,
                all = allCards[list.id].orEmpty(),
                header = headers[list.id],
                filtering = filtering,
                columns = false,
                footer = footer,
                composing = footer && composing == list.id,
                onCompose = { open -> onCompose(if (open) list.id else null) },
                onOpen = actions.openCard,
                onMoveList = { delta -> onMoveList(list, delta) },
                onMoveCard = onMoveCard,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Ancho de cada lista en la vista alejada: en un móvil caben unas tres. */
private val OVERVIEW_WIDTH = 112.dp

/**
 * Móvil, mientras se arrastra una lista: todas en pequeño, una al lado de otra, como si el tablero
 * se alejara. Al acercar el dedo a un lado se desplazan.
 */
@Composable
private fun BoardOverview(
    lists: List<BoardList>,
    cards: Map<String, List<Card>>,
    headers: Map<String, ListHeaderInfo>,
    drag: DragState,
    row: LazyListState,
    start: Int,
    background: Brush,
) {
    val dragged = drag.list?.id
    val order = remember(lists, dragged) { lists.filter { it.id != dragged }.withIndex().associate { it.value.id to it.index } }
    val slot by remember(drag) { derivedStateOf { if (drag.list != null) drag.listTarget() else null } }
    // La que se coge, a la vista y con la anterior al lado
    LaunchedEffect(Unit) { row.scrollToItem((start - 1).coerceAtLeast(0)) }
    LazyRow(
        state = row,
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxSize().background(background),
    ) {
        items(lists, key = { it.id }) { list ->
            Row {
                if (slot != null && slot == order[list.id]) ListSlot()
                DisposableEffect(list.id) { onDispose { drag.overview.remove(list.id) } }
                OverviewList(
                    list, cards[list.id].orEmpty(), headers[list.id],
                    Modifier
                        .width(OVERVIEW_WIDTH)
                        .alpha(if (list.id == dragged) 0.3f else 1f)
                        .onGloballyPositioned { drag.overview[list.id] = it.boundsInRoot() },
                )
            }
        }
        item(key = "end") { if (slot != null && slot == order.size) ListSlot() else Spacer(Modifier.width(6.dp)) }
    }
}

/** Una lista en pequeño: su nombre, cuántas tarjetas tiene y los títulos de las primeras. */
@Composable
private fun OverviewList(list: BoardList, cards: List<Card>, info: ListHeaderInfo?, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(list.name, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(info?.count ?: cards.size.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            cards.take(6).forEach { card ->
                Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        card.title,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * Tableta y pantallas anchas: las listas en columnas una al lado de otra, con desplazamiento
 * libre. Cada lista añade sus tarjetas al pie y las listas se reordenan arrastrando su cabecera.
 */
@Composable
private fun BoardColumns(
    session: Session,
    boardId: String,
    lists: List<BoardList>,
    cards: Map<String, List<Card>>,
    tile: TileContext,
    canEdit: Boolean,
    drag: DragState,
    row: LazyListState,
    columnWidth: Dp,
    allCards: Map<String, List<Card>>,
    headers: Map<String, ListHeaderInfo>,
    filtering: Boolean,
    collapsed: Set<String>,
    onCollapse: (String, Boolean) -> Unit,
    composing: String?,
    onCompose: (String?) -> Unit,
    addingList: Boolean,
    onAddingList: (Boolean) -> Unit,
    onMoveList: (BoardList, Int) -> Unit,
    onMoveCard: (String, String, Int) -> Unit,
) {
    val actions = LocalActions.current
    val dragged = drag.list?.id
    val order = remember(lists, dragged) { lists.filter { it.id != dragged }.withIndex().associate { it.value.id to it.index } }
    // Hueco donde caerá la lista que se arrastra (solo cambia al pasar de una columna a otra)
    val slot by remember(drag) { derivedStateOf { if (drag.list != null) drag.listTarget() else null } }
    LazyRow(
        state = row,
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxSize(),
    ) {
        items(lists, key = { it.id }) { list ->
            Row {
                if (slot != null && slot == order[list.id]) ListSlot()
                val info = headers[list.id]
                if (list.id in collapsed && info != null) {
                    // Plegada: recibe tarjetas al soltarlas encima y se arrastra como las demás
                    DisposableEffect(list.id) {
                        onDispose {
                            drag.columns.remove(list.id)
                            drag.headers.remove(list.id)
                        }
                    }
                    val over by remember(drag, list.id) { derivedStateOf { drag.placing && drag.listUnder(lists)?.id == list.id } }
                    CollapsedList(
                        list, info, over,
                        onExpand = { onCollapse(list.id, false) },
                        modifier = Modifier
                            .width(56.dp)
                            .alpha(if (drag.list?.id == list.id) 0.3f else 1f)
                            .onGloballyPositioned {
                                drag.columns[list.id] = it.boundsInRoot()
                                drag.headers[list.id] = it.boundsInRoot()
                            },
                    )
                } else {
                    ListColumn(
                        session, list, cards[list.id].orEmpty(), lists, tile, canEdit, drag,
                        all = allCards[list.id].orEmpty(),
                        header = info,
                        filtering = filtering,
                        columns = true,
                        composing = composing == list.id,
                        onCompose = { open -> onCompose(if (open) list.id else null) },
                        onOpen = actions.openCard,
                        onMoveList = { delta -> onMoveList(list, delta) },
                        onMoveCard = onMoveCard,
                        onCollapse = { onCollapse(list.id, true) },
                        modifier = Modifier.width(columnWidth),
                    )
                }
            }
        }
        item(key = "add-list") {
            Row {
                if (slot != null && slot == order.size) ListSlot()
                if (canEdit) {
                    if (addingList) {
                        AddListPage(session, boardId, Modifier.width(columnWidth), onClose = { onAddingList(false) })
                    } else {
                        AddListButton(Modifier.width(columnWidth)) { onAddingList(true) }
                    }
                }
            }
        }
    }
}

/** Marca dónde caerá la lista que se arrastra (clara: va sobre el fondo de color del tablero). */
@Composable
private fun ListSlot() {
    Box(
        Modifier.padding(end = 8.dp).width(6.dp).height(160.dp)
            .shadow(2.dp, RoundedCornerShape(3.dp))
            .background(Color.White, RoundedCornerShape(3.dp)),
    )
}

/** Quién más ve el tablero: hasta tres avatares y cuántos más. */
@Composable
private fun Viewers(viewers: List<PresenceViewer>) {
    val description = stringResource(R.string.viewers_description, viewers.joinToString(", ") { it.name })
    Row(
        horizontalArrangement = Arrangement.spacedBy((-8).dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(end = 4.dp).semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        viewers.take(3).forEach { UserAvatar(it.summary(), size = 28.dp, decorative = true) }
        if (viewers.size > 3) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(28.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text("+${viewers.size - 3}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Aviso de tablero plantilla, con la acción para crear uno a partir de él. */
@Composable
private fun TemplateBanner(onCreate: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
            Text(
                stringResource(R.string.board_is_template),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            TextButton(onClick = onCreate) { Text(stringResource(R.string.create_board)) }
        }
    }
}

@Composable
internal fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
}

/**
 * Arrastre gestionado por el contenedor del tablero (no por cada tarjeta), para que siga vivo
 * aunque cambie la página o se desplacen las columnas. Con el dedo o el lápiz empieza tras una
 * pulsación larga; con ratón o panel táctil, en cuanto se mueve con el botón pulsado. Se cogen
 * tarjetas y listas, estas por su cabecera. Mientras dura, consume los movimientos antes
 * que las listas y el paginador para que no se desplacen.
 */
private fun Modifier.dragItems(
    drag: DragState,
    onStart: () -> Unit,
    onDropCard: (Card) -> Unit,
    onDropList: (BoardList) -> Unit,
): Modifier = pointerInput(drag) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val origin = drag.container.topLeft
        val start = origin + down.position
        val cardId = drag.cardAt(start)
        val listId = if (cardId == null && drag.listsMovable) drag.headerAt(start) else null
        if (cardId == null && listId == null) return@awaitEachGesture
        val press = (if (down.type == PointerType.Mouse) awaitMouseDrag(down) else awaitLongPress(down)) ?: return@awaitEachGesture
        val card = cardId?.let { drag.known[it] }
        val list = listId?.let { id -> drag.lists.firstOrNull { it.id == id } }
        val bounds = (card?.let { drag.items[it.id] } ?: list?.let { drag.columns[it.id] }) ?: return@awaitEachGesture
        // En la vista alejada del móvil, la lista encoge hacia el dedo
        val scale = if (list != null && drag.overviewWidth > 0f) drag.overviewWidth / bounds.width else 1f
        drag.grab = (start - bounds.topLeft) * scale
        drag.width = bounds.width * scale
        drag.pointer = origin + press.position
        drag.card = card
        drag.list = list
        press.consume()
        onStart()
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    change.consume()
                    if (card != null) onDropCard(card) else if (list != null) onDropList(list)
                    break
                }
                drag.pointer = origin + change.position
                change.consume()
            }
        } finally {
            drag.card = null
            drag.list = null
        }
    }
}

/**
 * Espera una pulsación larga sin moverse, mirando los eventos en el pase inicial.
 * (`awaitLongPressOrCancellation` no sirve aquí: el `clickable` de la tarjeta consume
 * el toque en el pase principal y la daría por cancelada.)
 */
private suspend fun AwaitPointerEventScope.awaitLongPress(down: PointerInputChange): PointerInputChange? {
    var last = down
    val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var stop = false
        while (!stop) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            stop = change == null || !change.pressed || event.changes.size > 1 ||
                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            if (change != null) last = change
        }
        true
    }
    return if (cancelled == null) last else null
}

/**
 * Con ratón: arrastre en cuanto se mueve con el botón pulsado; un clic sigue abriendo la tarjeta.
 * El botón derecho y el central no arrastran.
 */
private suspend fun AwaitPointerEventScope.awaitMouseDrag(down: PointerInputChange): PointerInputChange? {
    if (currentEvent.buttons.isSecondaryPressed || currentEvent.buttons.isTertiaryPressed) return null
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        if (!change.pressed) return null
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return change
    }
}

/**
 * Nombre de la lista, cuántas tarjetas tiene (o se ven con el filtro), su límite y, debajo, la
 * suma de los campos de número. Pasado el límite, la cuenta va en el color de error.
 */
@Composable
private fun ListHeader(name: String, info: ListHeaderInfo, modifier: Modifier = Modifier, menu: @Composable () -> Unit = {}) {
    Row(modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            info.sums?.let { sums ->
                val description = stringResource(R.string.list_sums_description, sums)
                Text(
                    sums,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { contentDescription = description },
                )
            }
        }
        if (info.over) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.padding(end = 8.dp)) {
                Text(
                    info.count,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp).semantics { contentDescription = info.description },
                )
            }
        } else {
            Text(
                info.count,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp).semantics { contentDescription = info.description },
            )
        }
        menu()
    }
}

@Composable
private fun ListColumn(
    session: Session,
    list: BoardList,
    cards: List<Card>,
    lists: List<BoardList>,
    tile: TileContext,
    canEdit: Boolean,
    drag: DragState,
    /** Todas las tarjetas de la lista (con el filtro, [cards] son solo las que coinciden). */
    all: List<Card>,
    header: ListHeaderInfo?,
    filtering: Boolean,
    columns: Boolean,
    composing: Boolean,
    onCompose: (Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onMoveList: (Int) -> Unit,
    onMoveCard: (String, String, Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Plegar la lista (solo en columnas). */
    onCollapse: (() -> Unit)? = null,
    /** «Añadir tarjeta» al pie de la lista: en columnas y en el móvil sin pestañas. */
    footer: Boolean = columns,
) {
    val resources = LocalResources.current
    val actions = LocalActions.current
    val open = LocalOpenCard.current
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    // Diálogo de una acción de la lista: sort, move, copy o limit
    var listDialog by rememberSaveable { mutableStateOf<String?>(null) }
    val listIndex = lists.indexOf(list)
    val state = rememberLazyListState()
    DisposableEffect(list.id, state) {
        drag.scrollers[list.id] = state
        onDispose {
            drag.scrollers.remove(list.id)
            drag.columns.remove(list.id)
            drag.headers.remove(list.id)
            drag.bodies.remove(list.id)
        }
    }
    val dragged = drag.card?.id
    val order = remember(cards, dragged) { cards.filter { it.id != dragged }.withIndex().associate { it.value.id to it.index } }
    // Hueco donde caerá la tarjeta (solo cambia al pasar sobre otra)
    val slot by remember(list.id, cards, lists) {
        derivedStateOf { if (drag.placing) drag.target(lists, mapOf(list.id to cards))?.takeIf { it.first == list.id }?.second else null }
    }
    // Al añadir tarjetas desde el pie, la última queda a la vista
    LaunchedEffect(cards.size, composing) { if (composing) state.animateScrollToItem(cards.size) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .alpha(if (drag.list?.id == list.id) 0.3f else 1f)
            .onGloballyPositioned { drag.columns[list.id] = it.boundsInRoot() },
    ) {
        Column {
            ListHeader(
                list.name,
                header ?: ListHeaderInfo(all.size.toString(), false, all.size.toString(), null),
                Modifier.onGloballyPositioned { drag.headers[list.id] = it.boundsInRoot() },
            ) {
                if (canEdit) {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.list_menu_named, list.name)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menu = false; renaming = true })
                            if (listIndex > 0) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.move_list_left)) }, onClick = { menu = false; onMoveList(-1) })
                            }
                            if (listIndex < lists.size - 1) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.move_list_right)) }, onClick = { menu = false; onMoveList(1) })
                            }
                            onCollapse?.let { collapse ->
                                DropdownMenuItem(text = { Text(stringResource(R.string.collapse_list)) }, onClick = { menu = false; collapse() })
                            }
                            DropdownMenuItem(text = { Text(stringResource(R.string.card_limit)) }, onClick = { menu = false; listDialog = "limit" })
                            HorizontalDivider()
                            // Con todas sus tarjetas (también las que el filtro esconde)
                            val hasCards = all.isNotEmpty()
                            DropdownMenuItem(text = { Text(stringResource(R.string.sort_list)) }, enabled = all.size > 1, onClick = { menu = false; listDialog = "sort" })
                            DropdownMenuItem(text = { Text(stringResource(R.string.move_all_cards)) }, enabled = hasCards, onClick = { menu = false; listDialog = "move" })
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.archive_all_cards)) },
                                enabled = hasCards,
                                onClick = { menu = false; archiveAllCards(session, all, actions, resources) },
                            )
                            DropdownMenuItem(text = { Text(stringResource(R.string.copy_list)) }, onClick = { menu = false; listDialog = "copy" })
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.archive_list)) },
                                onClick = {
                                    menu = false
                                    session.apply { archiveList(list.id, true) }
                                    actions.showMessage(resources.getString(R.string.list_archived)) { session.apply { archiveList(list.id, false) } }
                                },
                            )
                        }
                    }
                }
            }
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = if (footer) 8.dp else 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    // Con pie, la lista mide lo que sus tarjetas, hasta llenar la altura y dejarle sitio
                    .then(if (footer) Modifier.weight(1f, fill = false) else Modifier)
                    .onGloballyPositioned { drag.bodies[list.id] = it.boundsInRoot() },
            ) {
                itemsIndexed(cards, key = { _, card -> card.id }) { index, card ->
                    drag.known[card.id] = card
                    DisposableEffect(card.id) { onDispose { drag.items.remove(card.id) } }
                    val moves = buildList {
                        if (canEdit && index > 0) add(CustomAccessibilityAction(resources.getString(R.string.move_up)) { onMoveCard(card.id, list.id, index - 1); true })
                        if (canEdit && index < cards.size - 1) add(CustomAccessibilityAction(resources.getString(R.string.move_down)) { onMoveCard(card.id, list.id, index + 1); true })
                        lists.getOrNull(listIndex - 1)?.takeIf { canEdit }?.let { previous ->
                            add(CustomAccessibilityAction(resources.getString(R.string.move_to_list, previous.name)) { onMoveCard(card.id, previous.id, Int.MAX_VALUE); true })
                        }
                        lists.getOrNull(listIndex + 1)?.takeIf { canEdit }?.let { next ->
                            add(CustomAccessibilityAction(resources.getString(R.string.move_to_list, next.name)) { onMoveCard(card.id, next.id, Int.MAX_VALUE); true })
                        }
                    }
                    // La tarjeta abierta en el panel lateral queda a la vista aunque el panel tape su columna
                    val reveal = remember { BringIntoViewRequester() }
                    if (columns && card.id == open) {
                        LaunchedEffect(Unit) {
                            delay(350)
                            reveal.bringIntoView()
                        }
                    }
                    Column {
                        // Ranura donde caerá la tarjeta
                        if (slot != null && slot == order[card.id]) DropSlot()
                        CardTile(
                            card, tile,
                            Modifier
                                .bringIntoViewRequester(reveal)
                                .onGloballyPositioned { drag.items[card.id] = it.boundsInRoot() }
                                .alpha(if (dragged == card.id) 0.3f else 1f)
                                .clickable { onOpen(card.id) }
                                .semantics { customActions = moves },
                            selected = card.id == open,
                        )
                    }
                }
                item(key = "end") {
                    val current = slot
                    if (current != null && current >= order.size) DropSlot()
                    if (cards.isEmpty() && current == null && !composing) {
                        Text(
                            stringResource(if (filtering && all.isNotEmpty()) R.string.filter_no_matches else R.string.empty_list),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                        )
                    }
                }
            }
            if (footer && canEdit) AddCardFooter(session, list.id, composing, onCompose)
        }
    }
    if (renaming) {
        TextDialog(
            title = stringResource(R.string.rename_list),
            label = stringResource(R.string.name),
            initial = list.name,
            confirm = stringResource(R.string.save),
            onConfirm = { session.apply { updateList(list.id, name = it) } },
            onDismiss = { renaming = false },
        )
    }
    val dismiss = { listDialog = null }
    when (listDialog) {
        "sort" -> SortListDialog(list, onSort = { by -> sortList(session, list, all, by, actions, resources) }, onDismiss = dismiss)
        "move" -> MoveAllDialog(session, list, onPick = { target -> moveAllCards(session, list, all, target, actions, resources) }, onDismiss = dismiss)
        "limit" -> CardLimitDialog(list, onSave = { limit -> session.apply { setListLimit(list.id, limit) } }, onDismiss = dismiss)
        "copy" -> CopyListDialog(list, onCopy = { name -> copyList(session, list, all, name, actions, resources) }, onDismiss = dismiss)
    }
}

/**
 * Pie de una lista en columnas: «Añadir tarjeta» abre aquí mismo un campo que se queda abierto
 * para añadir varias seguidas. Con teclado físico, Intro añade y Esc cierra.
 */
@Composable
private fun AddCardFooter(session: Session, listId: String, open: Boolean, onOpen: (Boolean) -> Unit) {
    if (!open) {
        TextButton(onClick = { onOpen(true) }, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.add_card))
        }
        return
    }
    var title by rememberSaveable(listId) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    fun submit() {
        if (title.isBlank()) return
        session.apply { createCard(Replica.Place.InList(listId), title.trim()) }
        title = ""
    }
    Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it.replace("\n", "") },
            label = { Text(stringResource(R.string.card_title)) },
            maxLines = 4,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    when {
                        event.type != KeyEventType.KeyDown -> false
                        event.key == Key.Escape -> { onOpen(false); true }
                        (event.key == Key.Enter || event.key == Key.NumPadEnter) && !event.isShiftPressed -> { submit(); true }
                        else -> false
                    }
                },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = ::submit, enabled = title.isNotBlank()) { Text(stringResource(R.string.add_card)) }
            Spacer(Modifier.size(4.dp))
            IconButton(onClick = { onOpen(false) }) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun DropSlot() {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).height(4.dp)
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
    )
}

/** Columna de «Añadir lista» al final del tablero en columnas. */
@Composable
private fun AddListButton(modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.8f),
        modifier = modifier,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Add, null)
            Spacer(Modifier.size(12.dp))
            Text(stringResource(R.string.add_list), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Formulario para añadir una lista: última página en el móvil, última columna en la tableta. */
@Composable
private fun AddListPage(session: Session, boardId: String, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
    var name by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val view = remember { BringIntoViewRequester() }
    var added by remember { mutableIntStateOf(0) }
    fun submit() {
        if (name.isBlank()) return
        session.apply { createList(boardId, name.trim()) }
        name = ""
        added++
    }
    // La lista nueva aparece delante: el formulario se queda a la vista para añadir la siguiente
    LaunchedEffect(added) {
        if (added == 0) return@LaunchedEffect
        delay(150)
        view.bringIntoView()
    }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.bringIntoViewRequester(view)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.add_list), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.list_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onPreviewKeyEvent { event ->
                        if (onClose != null && event.type == KeyEventType.KeyDown && event.key == Key.Escape) { onClose(); true } else false
                    },
            )
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                onClose?.let { IconButton(onClick = it) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) } }
                Button(onClick = ::submit, enabled = name.isNotBlank()) { Text(stringResource(R.string.add_list)) }
            }
        }
    }
    // Abierto a petición (columnas): se escribe directamente
    if (onClose != null) LaunchedEffect(Unit) { focus.requestFocus() }
}

/** Hoja para añadir tarjetas a una lista; queda abierta para añadir varias seguidas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCardSheet(session: Session, listId: String, onDismiss: () -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val listName = remember { session.replica.lists[listId]?.name.orEmpty() }
    fun submit() {
        if (title.isBlank()) return
        session.apply { createCard(Replica.Place.InList(listId), title.trim()) }
        title = ""
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.add_card_to, listName), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.card_title)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
                Spacer(Modifier.size(8.dp))
                Button(onClick = ::submit, enabled = title.isNotBlank()) { Text(stringResource(R.string.add)) }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
