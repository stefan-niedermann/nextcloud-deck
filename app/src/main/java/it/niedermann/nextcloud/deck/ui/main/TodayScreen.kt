package it.niedermann.nextcloud.deck.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.ui.compose.components.ColorDot
import it.niedermann.nextcloud.deck.ui.compose.components.EmptyState
import it.niedermann.nextcloud.deck.ui.compose.components.ScreenTitle
import it.niedermann.nextcloud.deck.ui.compose.components.SectionHeader
import it.niedermann.nextcloud.deck.ui.compose.components.observeAsState
import it.niedermann.nextcloud.deck.ui.compose.theme.Tone
import it.niedermann.nextcloud.deck.ui.upcomingcards.EUpcomingDueType
import it.niedermann.nextcloud.deck.ui.upcomingcards.UpcomingCardsAdapterItem
import it.niedermann.nextcloud.deck.ui.upcomingcards.UpcomingCardsUtil
import it.niedermann.nextcloud.deck.ui.upcomingcards.UpcomingCardsViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Start page: what is overdue, due today and coming up, across all boards and accounts.
 */
@Composable
fun TodayScreen(activity: MainActivity, state: BoardState, onOpenBoards: () -> Unit) {
    val context = LocalContext.current
    val viewModel = remember { ViewModelProvider(activity)[UpcomingCardsViewModel::class.java] }
    val upcoming by remember { viewModel.upcomingCards }.observeAsState()
    val groups = remember(upcoming) {
        upcoming.orEmpty()
            .groupBy { UpcomingCardsUtil.getDueType(it.fullCard.card.dueDate) }
            .toSortedMap(compareBy { it.ordinal })
    }
    val boardsById = remember(state.boards) { state.boards.associateBy { it.localId } }
    val date = remember {
        val locale = Locale.getDefault()
        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(LocalDate.now())
    }
    var actionsFor by remember { mutableStateOf<UpcomingCardsAdapterItem?>(null) }
    val openCount = upcoming.orEmpty().count { UpcomingCardsUtil.getDueType(it.fullCard.card.dueDate).let { type -> type == EUpcomingDueType.OVERDUE || type == EUpcomingDueType.TODAY } }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "title") {
            ScreenTitle(
                stringResource(R.string.filter_today),
                Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                subtitle = date,
            )
            if (upcoming != null && openCount > 0) {
                Text(
                    pluralStringResource(R.plurals.cards_need_attention, openCount, openCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        if (upcoming != null && groups.isEmpty()) {
            item(key = "empty") {
                // Centred in the space below the title
                Box(Modifier.fillParentMaxHeight(0.78f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                    R.drawable.sym_task_alt,
                    stringResource(R.string.today_empty_title),
                    stringResource(R.string.today_empty_text),
                        action = stringResource(R.string.open_boards),
                        onAction = onOpenBoards,
                    )
                }
            }
        }

        groups.forEach { (type, items) ->
            item(key = "section-$type") {
                SectionHeader(
                    type.toString(context),
                    Modifier.padding(horizontal = 4.dp),
                    count = items.size,
                    color = if (type == EUpcomingDueType.OVERDUE) Tone.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(items, key = { "card-${it.account.id}-${it.fullCard.localId}" }) { item ->
                UpcomingCard(activity, item, boardsById[item.currentBoardLocalId]?.takeIf { item.account.id == state.account.id }, onLongClick = { actionsFor = item })
            }
        }
    }

    actionsFor?.let { item ->
        CardActionsSheet(
            activity = activity,
            account = item.account,
            boardLocalId = item.currentBoardLocalId,
            boardRemoteId = item.currentBoardRemoteId,
            // Moving within the board and to other boards happens in the dialog, which offers both
            stacks = emptyList(),
            canEdit = item.currentBoardHasEditPermission() && item.account.serverDeckVersionAsObject.isSupported,
            fullCard = item.fullCard,
            subtitle = boardsById[item.currentBoardLocalId]?.takeIf { item.account.id == state.account.id }?.board?.title,
            onDismiss = { actionsFor = null },
        )
    }
}

@Composable
private fun UpcomingCard(activity: MainActivity, item: UpcomingCardsAdapterItem, board: it.niedermann.nextcloud.deck.model.full.FullBoard?, onLongClick: () -> Unit) {
    val account = item.account
    val supportsDone = account.serverDeckVersionAsObject.supportsDone() && item.currentBoardHasEditPermission()
    CardItem(
        fullCard = item.fullCard,
        account = account,
        onClick = { activity.openCard(account, item.currentBoardLocalId, item.fullCard) },
        onLongClick = onLongClick,
        onToggleDone = if (supportsDone) ({ activity.toggleDone(item.fullCard) }) else null,
        style = CardStyle(coverImages = false),
        context = if (board == null) null else ({
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorDot(Color(board.board.color), size = 8.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    board.board.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }),
    )
}
