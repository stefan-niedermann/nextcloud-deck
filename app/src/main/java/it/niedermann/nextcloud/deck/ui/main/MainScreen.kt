package it.niedermann.nextcloud.deck.ui.main

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.model.Stack
import it.niedermann.nextcloud.deck.model.full.FullBoard
import it.niedermann.nextcloud.deck.ui.compose.components.Ico
import it.niedermann.nextcloud.deck.ui.compose.components.observeAsState
import it.niedermann.nextcloud.deck.ui.compose.components.softShadow
import it.niedermann.nextcloud.deck.ui.compose.theme.LocalDark

enum class MainTab(@StringRes val label: Int, @DrawableRes val icon: Int, @DrawableRes val iconSelected: Int) {
    TODAY(R.string.filter_today, R.drawable.sym_today, R.drawable.sym_today_fill),
    BOARDS(R.string.nav_boards, R.drawable.sym_view_kanban, R.drawable.sym_view_kanban_fill),
    MORE(R.string.nav_more, R.drawable.sym_more_horiz, R.drawable.sym_more_horiz_fill),
}

/**
 * Everything the screens need to know about the current account and board.
 */
data class BoardState(
    val account: Account,
    val boards: List<FullBoard>,
    val hasArchivedBoards: Boolean,
    val board: FullBoard?,
    val stacks: List<Stack>,
    val currentStackId: Long?,
) {
    val canEdit: Boolean get() = board?.board?.isPermissionEdit == true && account.serverDeckVersionAsObject.isSupported
    val supportsDone: Boolean get() = account.serverDeckVersionAsObject.supportsDone()
    val currentStack: Stack? get() = stacks.firstOrNull { it.localId == currentStackId } ?: stacks.firstOrNull()
}

/**
 * Where a new card should be created.
 */
data class QuickAddTarget(val account: Account, val board: FullBoard, val stacks: List<Stack>, val stackLocalId: Long)

@Composable
fun MainScreen(activity: MainActivity, mainViewModel: MainViewModel) {
    val account by remember { mainViewModel.`getCurrentAccountIfAvailable$`() }.observeAsState()
    val currentAccount = account ?: return

    val boardsAndArchived by remember(currentAccount.id) { mainViewModel.getBoards(currentAccount.id) }.observeAsState()
    val board by remember(currentAccount.id) { mainViewModel.getCurrentFullBoard(currentAccount.id) }.observeAsState()
    val stacks by remember(currentAccount.id, board?.localId) {
        val boardId = board?.localId
        if (boardId == null) androidx.lifecycle.MutableLiveData<List<Stack>>(emptyList()) else mainViewModel.getStacks(currentAccount.id, boardId)
    }.observeAsState()
    val currentStackId by remember(currentAccount.id, board?.localId) {
        val boardId = board?.localId
        if (boardId == null) androidx.lifecycle.MutableLiveData<Long>(null) else mainViewModel.`getCurrentStackId$`(currentAccount.id, boardId)
    }.observeAsState()

    val state = BoardState(
        account = currentAccount,
        boards = boardsAndArchived?.first.orEmpty(),
        hasArchivedBoards = boardsAndArchived?.second == true,
        // The current board might still belong to the previous account for a moment after switching
        board = board?.takeIf { it.accountId == currentAccount.id },
        stacks = stacks.orEmpty(),
        currentStackId = currentStackId,
    )

    var tab by rememberSaveable { mutableStateOf(if (activity.isSelectionMode) MainTab.BOARDS else MainTab.TODAY) }
    var quickAdd by remember { mutableStateOf<QuickAddTarget?>(null) }

    // Today is the start page: back leads there before it leaves the app. Registered before the screens, so their own
    // back handling (e. g. closing the search) comes first.
    BackHandler(enabled = !activity.isSelectionMode && tab != MainTab.TODAY) { tab = MainTab.TODAY }

    fun add() {
        val target = state.board
        when {
            target == null -> activity.addBoard(currentAccount)
            state.stacks.isEmpty() -> activity.addList(currentAccount, target)
            state.canEdit -> quickAdd = QuickAddTarget(currentAccount, target, state.stacks, state.currentStack?.localId ?: state.stacks.first().localId)
            else -> activity.showMessage(R.string.board_read_only)
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (activity.isSelectionMode) {
            ContentWidth { BoardScreen(activity, mainViewModel, state, bottomPadding = 24.dp) }
        } else {
            AnimatedContent(targetState = tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tabs") { current ->
                ContentWidth {
                    when (current) {
                        MainTab.TODAY -> TodayScreen(activity, state, onOpenBoards = { tab = MainTab.BOARDS })
                        MainTab.BOARDS -> BoardScreen(activity, mainViewModel, state, bottomPadding = 110.dp)
                        MainTab.MORE -> MoreScreen(activity, state)
                    }
                }
            }

            // Content fades out under the floating navigation
            val bg = MaterialTheme.colorScheme.background
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.45f to bg.copy(alpha = 0.92f), 1f to bg))
                    .navigationBarsPadding()
                    .height(88.dp),
            )
            Dock(
                selected = tab,
                onSelect = { tab = it },
                onAdd = ::add,
                addLabel = stringResource(
                    when {
                        state.board == null -> R.string.add_board
                        state.stacks.isEmpty() -> R.string.add_list
                        else -> R.string.add_card
                    }
                ),
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        SnackbarHost(
            activity.snackbarHostState,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (activity.isSelectionMode) 8.dp else 84.dp),
        ) { data ->
            Snackbar(
                modifier = Modifier.padding(12.dp),
                action = data.visuals.actionLabel?.let { label ->
                    {
                        TextButton(
                            onClick = { data.performAction() },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary),
                        ) { Text(label) }
                    }
                },
                shape = MaterialTheme.shapes.medium,
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) {
                // Messages quote card titles, which can be very long
                Text(data.visuals.message, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    quickAdd?.let { target ->
        QuickAddSheet(activity, target, onDismiss = { quickAdd = null })
    }
}

/**
 * Floating navigation: a pill with the areas (the open one shows its name) and the + next to it, which adds what fits.
 */
@Composable
internal fun Dock(selected: MainTab, onSelect: (MainTab) -> Unit, onAdd: () -> Unit, addLabel: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(30.dp)
    val dark = LocalDark.current
    Row(
        modifier
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp, top = 6.dp)
            // On tablets and in landscape the navigation stays compact
            .widthIn(max = 560.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .height(60.dp)
                .then(if (dark) Modifier else Modifier.softShadow(shape, alpha = 0.10f, radius = 22.dp, y = 6.dp))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (entry in MainTab.entries) {
                val isSelected = selected == entry
                val label = stringResource(entry.label)
                val bg by animateColorAsState(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, label = "navBg")
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(bg)
                        .clickable { onSelect(entry) }
                        .semantics {
                            role = Role.Tab
                            this.selected = isSelected
                            contentDescription = label
                        }
                        .animateContentSize(spring(stiffness = 700f))
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ico(
                        if (isSelected) entry.iconSelected else entry.icon,
                        size = 22.dp,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AnimatedVisibility(isSelected, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                        Row {
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(60.dp)
                .then(if (dark) Modifier else Modifier.softShadow(CircleShape, alpha = 0.22f, radius = 18.dp, y = 6.dp, color = MaterialTheme.colorScheme.primary))
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onAdd)
                .semantics {
                    role = Role.Button
                    contentDescription = addLabel
                },
            contentAlignment = Alignment.Center,
        ) { Ico(R.drawable.sym_add, tint = MaterialTheme.colorScheme.onPrimary, size = 28.dp) }
    }
}

/**
 * On wide screens (tablets, landscape) the content keeps a comfortable width in the middle instead of stretching cards
 * over the whole screen.
 */
@Composable
fun ContentWidth(applyInsets: Boolean = true, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                // Respects display cutouts and the navigation bar on the side in landscape
                .then(if (applyInsets) Modifier.windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)) else Modifier),
        ) { content() }
    }
}
