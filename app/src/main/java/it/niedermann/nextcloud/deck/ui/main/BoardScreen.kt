package it.niedermann.nextcloud.deck.ui.main

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.MutableLiveData
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Stack
import it.niedermann.nextcloud.deck.model.full.FullCard
import it.niedermann.nextcloud.deck.model.internal.FilterInformation
import it.niedermann.nextcloud.deck.model.ocs.Version
import it.niedermann.nextcloud.deck.ui.compose.components.Banner
import it.niedermann.nextcloud.deck.ui.compose.components.ColorDot
import it.niedermann.nextcloud.deck.ui.compose.components.EmptyState
import it.niedermann.nextcloud.deck.ui.compose.components.Ico
import it.niedermann.nextcloud.deck.ui.compose.components.SectionHeader
import it.niedermann.nextcloud.deck.ui.compose.components.SelectChip
import it.niedermann.nextcloud.deck.ui.compose.components.observeAsState
import it.niedermann.nextcloud.deck.ui.compose.theme.Tone
import it.niedermann.nextcloud.deck.ui.stack.StackViewModel
import it.niedermann.nextcloud.deck.ui.viewmodel.SyncViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import androidx.preference.PreferenceManager
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * A board: its lists as chips on top, one list at a time below (swipe to switch).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(activity: MainActivity, mainViewModel: MainViewModel, state: BoardState, bottomPadding: Dp) {
    val account = state.account
    val board = state.board
    val filter by remember { activity.filterViewModel.filterInformation }.observeAsState()
    val refreshing by activity.refreshing

    var showBoardSwitcher by rememberSaveable { mutableStateOf(false) }
    var showBoardMenu by rememberSaveable { mutableStateOf(false) }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable(board?.localId) { mutableStateOf(false) }
    var query by rememberSaveable(board?.localId) { mutableStateOf("") }
    var cardForActions by remember { mutableStateOf<FullCard?>(null) }

    BackHandler(enabled = searching) {
        searching = false
        query = ""
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BoardHeader(
            boardTitle = board?.board?.title,
            boardColor = board?.board?.color,
            overline = if (activity.isSelectionMode) activity.selectionTitle ?: stringResource(R.string.simple_select) else stringResource(R.string.nav_boards),
            subtitle = activity.selectionSubtitle,
            canSwitchBoard = state.boards.isNotEmpty(),
            showMenu = !activity.isSelectionMode,
            filterActive = FilterInformation.hasActiveFilter(filter),
            searching = searching,
            onBoardSwitcher = { showBoardSwitcher = true },
            onSearch = {
                searching = !searching
                query = ""
            },
            onFilter = { showFilter = true },
            onMenu = { showBoardMenu = true },
        )

        Notices(activity, state)

        when {
            board == null -> CenteredEmpty(bottomPadding) {
                if (state.boards.isEmpty()) {
                    EmptyState(
                        R.drawable.sym_view_kanban,
                        stringResource(R.string.no_boards),
                        stringResource(R.string.no_boards_hint),
                        action = if (account.serverDeckVersionAsObject.isSupported) stringResource(R.string.add_board) else null,
                        onAction = { activity.addBoard(account) },
                    )
                } else {
                    // Boards exist, but none is selected yet
                    EmptyState(
                        R.drawable.sym_view_kanban,
                        stringResource(R.string.choose_board),
                        null,
                        action = stringResource(R.string.choose_board),
                        onAction = { showBoardSwitcher = true },
                    )
                }
            }

            searching -> SearchResults(activity, mainViewModel, state, query, onQueryChange = { query = it }, bottomPadding = bottomPadding)

            state.stacks.isEmpty() -> CenteredEmpty(bottomPadding) {
                EmptyState(
                    R.drawable.sym_view_column,
                    stringResource(R.string.no_lists_yet),
                    stringResource(if (state.canEdit) R.string.no_lists_hint else R.string.board_read_only),
                    action = if (state.canEdit) stringResource(R.string.add_list) else null,
                    onAction = { activity.addList(account, board) },
                )
            }

            else -> {
                if (FilterInformation.hasActiveFilter(filter)) {
                    ActiveFilter(filter!!, onClick = { showFilter = true }, onClear = { activity.filterViewModel.clearFilterInformation(false) })
                }
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = { activity.refresh(account) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    StackPager(activity, state, filter, bottomPadding, onCardActions = { cardForActions = it })
                }
            }
        }
    }

    if (showBoardSwitcher) {
        BoardSwitcherSheet(activity, state, onDismiss = { showBoardSwitcher = false })
    }
    if (showBoardMenu && board != null) {
        BoardMenuSheet(activity, state, onDismiss = { showBoardMenu = false })
    }
    if (showFilter && board != null) {
        FilterSheet(activity.filterViewModel, account, onDismiss = { showFilter = false })
    }
    cardForActions?.let { card ->
        if (board != null) {
            CardActionsSheet(
                activity = activity,
                account = account,
                boardLocalId = board.localId,
                boardRemoteId = board.board.id,
                stacks = state.stacks,
                canEdit = state.canEdit,
                fullCard = card,
                subtitle = state.stacks.firstOrNull { it.localId == card.card.stackId }?.title,
                onDismiss = { cardForActions = null },
            )
        }
    }
}

@Composable
internal fun BoardHeader(
    boardTitle: String?,
    boardColor: Int?,
    overline: String,
    subtitle: String?,
    canSwitchBoard: Boolean,
    showMenu: Boolean,
    filterActive: Boolean,
    searching: Boolean,
    onBoardSwitcher: () -> Unit,
    onSearch: () -> Unit,
    onFilter: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .clip(MaterialTheme.shapes.medium)
                .clickable(enabled = canSwitchBoard, onClick = onBoardSwitcher)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Text(overline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (boardColor != null) {
                    ColorDot(Color(boardColor), size = 12.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    boardTitle ?: stringResource(R.string.app_name_short),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (canSwitchBoard) {
                    Spacer(Modifier.width(2.dp))
                    Ico(R.drawable.sym_keyboard_arrow_down, tint = MaterialTheme.colorScheme.onSurfaceVariant, contentDescription = stringResource(R.string.choose_board))
                }
            }
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (boardTitle != null) {
            IconButton(onClick = onSearch) {
                Ico(if (searching) R.drawable.sym_close else R.drawable.sym_search, contentDescription = stringResource(R.string.simple_search))
            }
            IconButton(onClick = onFilter) {
                Box {
                    Ico(R.drawable.sym_filter_list, contentDescription = stringResource(R.string.simple_filter))
                    if (filterActive) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
            if (showMenu) {
                IconButton(onClick = onMenu) {
                    Ico(R.drawable.sym_more_vert, contentDescription = stringResource(R.string.board_and_list_actions))
                }
            }
        }
    }
}

/**
 * Maintenance mode, unsupported server version and broken accounts.
 */
@Composable
private fun Notices(activity: MainActivity, state: BoardState) {
    val context = LocalContext.current
    val account = state.account
    val accountBroken by activity.accountBroken
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (account.isMaintenanceEnabled) {
            Banner(stringResource(R.string.info_box_maintenance_mode), R.drawable.sym_info, Tone.info)
        }
        if (!account.serverDeckVersionAsObject.isSupported) {
            val updateFragment = stringResource(R.string.url_fragment_update_deck)
            Banner(
                stringResource(R.string.info_box_version_not_supported, account.serverDeckVersionAsObject, Version.minimumSupported().originalVersion),
                R.drawable.sym_warning,
                Tone.danger,
                onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW).setData((account.url + updateFragment).toUri()))
                },
            )
        }
        if (accountBroken) {
            Banner(stringResource(R.string.account_not_available), R.drawable.sym_cloud_off, Tone.danger, onClick = { activity.openManageAccounts() })
        }
    }
}

@Composable
internal fun ActiveFilter(filter: FilterInformation, onClick: () -> Unit, onClear: () -> Unit) {
    val parts = filterSummary(filter)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 4.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(R.drawable.sym_filter_list, tint = MaterialTheme.colorScheme.onPrimaryContainer, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            parts.joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onClear) {
            Ico(R.drawable.sym_close, tint = MaterialTheme.colorScheme.onPrimaryContainer, size = 18.dp, contentDescription = stringResource(R.string.simple_reset))
        }
    }
}

/**
 * The lists of the board as chips and as pages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StackPager(
    activity: MainActivity,
    state: BoardState,
    filter: FilterInformation?,
    bottomPadding: Dp,
    onCardActions: (FullCard) -> Unit,
) {
    val board = state.board ?: return
    val stacks = state.stacks
    val initialPage = stacks.indexOfFirst { it.localId == state.currentStackId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialPage) { stacks.size }
    val scope = rememberCoroutineScope()
    val chipsState = rememberLazyListState()

    // The current list is stored, so the app opens it again next time
    LaunchedEffect(pagerState, stacks) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { page ->
            stacks.getOrNull(page)?.let { activity.selectStack(state.account, board.localId, it.localId) }
        }
    }
    // Follow external changes, e. g. a list which has just been created
    LaunchedEffect(state.currentStackId, stacks) {
        val index = stacks.indexOfFirst { it.localId == state.currentStackId }
        if (index >= 0 && index != pagerState.currentPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(index)
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        chipsState.animateScrollToItem(pagerState.currentPage.coerceAtMost((stacks.size - 1).coerceAtLeast(0)))
    }

    val targets = remember { CardDropTargets() }
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootCoordinates = it }
            // Observes the finger while a card is dragged, without consuming anything
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull() ?: continue
                        targets.pointer = rootCoordinates?.takeIf { it.isAttached }?.localToRoot(change.position)
                    }
                }
            },
    ) {
        // No hint above the chips while dragging: it would move the chips away from under the finger
        LazyRow(
            state = chipsState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(stacks.size, key = { stacks[it].localId }) { index ->
                val stack = stacks[index]
                DisposableEffect(stack.localId) { onDispose { targets.chips.remove(stack.localId) } }
                val chipModifier = Modifier.onGloballyPositioned { targets.chips[stack.localId] = it.boundsInRoot() }
                if (targets.dragging && pagerState.currentPage != index) {
                    DropTargetChip(
                        stack.title,
                        hovered = targets.hovered(excluding = stacks.getOrNull(pagerState.currentPage)?.localId) == stack.localId,
                        modifier = chipModifier,
                    )
                } else {
                    SelectChip(
                        text = stack.title,
                        selected = pagerState.currentPage == index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        modifier = chipModifier,
                    )
                }
            }
            if (state.canEdit && !activity.isSelectionMode && !targets.dragging) {
                item(key = "add") {
                    SelectChip(stringResource(R.string.list), selected = false, icon = R.drawable.sym_add, onClick = { activity.addList(state.account, board) })
                }
            }
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            key = { stacks.getOrNull(it)?.localId ?: it },
            // Swiping to another list while a card is dragged would lose the card
            userScrollEnabled = !targets.dragging,
        ) { page ->
            stacks.getOrNull(page)?.let { stack ->
                StackPage(activity, state, stack, filter, bottomPadding, targets, onCardActions)
            }
        }
    }
}

/**
 * Tracks a card while it is dragged, so it can be dropped onto the chip of another list.
 */
@Stable
internal class CardDropTargets {
    var dragging by mutableStateOf(false)

    /** Position of the finger in root coordinates */
    var pointer by mutableStateOf<Offset?>(null)

    /** Bounds of the list chips in root coordinates, by local list id */
    val chips = mutableStateMapOf<Long, Rect>()

    /**
     * @return the local id of the list whose chip is under the finger, unless it is [excluding]
     */
    fun hovered(excluding: Long?): Long? {
        val position = pointer ?: return null
        if (!dragging) return null
        return chips.entries.firstOrNull { it.key != excluding && it.value.contains(position) }?.key
    }
}

/**
 * A list chip while a card is dragged: the card can be dropped here, the chip under the finger is filled.
 */
@Composable
private fun DropTargetChip(text: String, hovered: Boolean, modifier: Modifier = Modifier) {
    val background by animateColorAsState(
        if (hovered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
        label = "dropTarget"
    )
    val content = if (hovered) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(R.drawable.sym_drive_file_move, tint = content, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The cards of one list. Long press and drag to reorder, long press without moving shows the actions.
 */
@Composable
private fun StackPage(
    activity: MainActivity,
    state: BoardState,
    stack: Stack,
    filter: FilterInformation?,
    bottomPadding: Dp,
    targets: CardDropTargets,
    onCardActions: (FullCard) -> Unit,
) {
    val board = state.board ?: return
    val account = state.account
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val stackViewModel = remember(account) { SyncViewModel.Provider(activity, activity.application, account).get(StackViewModel::class.java) }
    val cards by remember(account.id, stack.localId, filter) {
        stackViewModel.getFullCardsForStack(account.id, stack.localId, filter)
    }.observeAsState()
    val compactKey = stringResource(R.string.pref_key_compact)
    val coverImagesKey = stringResource(R.string.pref_key_cover_images)
    val style = remember {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        CardStyle(
            compact = preferences.getBoolean(compactKey, false),
            coverImages = preferences.getBoolean(coverImagesKey, true),
        )
    }

    // A local copy which follows the drag gesture immediately; it is replaced as soon as the database confirms
    var items by remember(stack.localId) { mutableStateOf(cards.orEmpty()) }
    var dragging by remember { mutableStateOf(false) }
    var moved by remember { mutableStateOf(false) }
    LaunchedEffect(cards) {
        if (!dragging) items = cards.orEmpty()
    }

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = items.indexOfFirst { it.localId == from.key }
        val toIndex = items.indexOfFirst { it.localId == to.key }
        if (fromIndex >= 0 && toIndex >= 0) {
            items = items.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
            moved = true
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }
    val canReorder = state.canEdit && !activity.isSelectionMode && !FilterInformation.hasActiveFilter(filter)

    // The local copy follows the loaded cards one frame later: without checking both, a list would show "no cards"
    // for a moment while it opens
    if (cards?.isEmpty() == true && items.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            // The pull to refresh gesture needs a scrollable child
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
                item {
                    Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                        R.drawable.sym_inbox,
                        stringResource(if (FilterInformation.hasActiveFilter(filter)) R.string.no_cards_match_filter else R.string.no_cards),
                        if (state.canEdit && !FilterInformation.hasActiveFilter(filter)) stringResource(R.string.no_cards_hint) else null,
                        )
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items, key = { it.localId }) { fullCard ->
            ReorderableItem(reorderState, key = fullCard.localId) { isDragging ->
                // Releasing the finger after a long press without moving it would also count as a click. A long press
                // handler on the card is no option: it would consume the movement and cancel the drag.
                var longPressed by remember { mutableStateOf(false) }
                CardItem(
                    fullCard = fullCard,
                    account = account,
                    style = style,
                    dragging = isDragging,
                    onClick = {
                        if (longPressed) {
                            longPressed = false
                        } else {
                            activity.openCard(account, board.localId, fullCard)
                        }
                    },
                    onLongClick = if (canReorder) null else ({ if (!activity.isSelectionMode) onCardActions(fullCard) }),
                    onToggleDone = if (state.supportsDone && state.canEdit && !activity.isSelectionMode) ({ activity.toggleDone(fullCard) }) else null,
                    modifier = if (canReorder) Modifier.longPressDraggableHandle(
                        onDragStarted = {
                            longPressed = true
                            dragging = true
                            moved = false
                            targets.dragging = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragStopped = {
                            val targetStack = targets.hovered(excluding = stack.localId)
                            targets.dragging = false
                            dragging = false
                            if (targetStack != null) {
                                // Dropped onto the chip of another list
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                activity.moveCardToStack(account, board.localId, fullCard, targetStack)
                            } else if (moved) {
                                val newIndex = items.indexOfFirst { it.localId == fullCard.localId }
                                if (newIndex >= 0) activity.reorderCard(fullCard, stack.localId, newIndex)
                            } else {
                                onCardActions(fullCard)
                            }
                        },
                    ) else Modifier,
                )
            }
        }
    }
}

/**
 * Search in the current board, results grouped by list.
 */
@Composable
private fun SearchResults(
    activity: MainActivity,
    mainViewModel: MainViewModel,
    state: BoardState,
    query: String,
    onQueryChange: (String) -> Unit,
    bottomPadding: Dp,
) {
    val board = state.board ?: return
    val account = state.account
    val focusRequester = remember { FocusRequester() }
    val term = query.trim()
    val results by remember(account.id, board.localId, term) {
        if (term.isEmpty()) MutableLiveData<Map<Stack, List<FullCard>>>(emptyMap()) else mainViewModel.searchCards(account.id, board.localId, term, Int.MAX_VALUE)
    }.observeAsState()

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .focusRequester(focusRequester),
            singleLine = true,
            placeholder = { Text(stringResource(R.string.search_in, board.board.title)) },
            leadingIcon = { Ico(R.drawable.sym_search, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
        val groups = results.orEmpty().filterValues { it.isNotEmpty() }
        when {
            term.isEmpty() -> CenteredEmpty(bottomPadding) {
                EmptyState(R.drawable.sym_search, stringResource(R.string.enter_search_term_title), stringResource(R.string.enter_search_term_description))
            }
            results != null && groups.isEmpty() -> CenteredEmpty(bottomPadding) {
                EmptyState(R.drawable.sym_search, stringResource(R.string.no_search_results_title), stringResource(R.string.no_search_results_description))
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                groups.forEach { (stack, cards) ->
                    item(key = "stack-${stack.localId}") {
                        SectionHeader(stack.title, count = cards.size)
                    }
                    items(cards, key = { "card-${it.localId}" }) { fullCard ->
                        CardItem(fullCard, account, onClick = { activity.openCard(account, board.localId, fullCard) })
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

/**
 * Empty states are centred vertically in the space that is left, above the floating navigation.
 */
@Composable
private fun CenteredEmpty(bottomPadding: Dp, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(bottom = bottomPadding),
        contentAlignment = Alignment.Center,
    ) { content() }
}
