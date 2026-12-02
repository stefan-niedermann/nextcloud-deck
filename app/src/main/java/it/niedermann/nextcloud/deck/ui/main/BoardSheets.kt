package it.niedermann.nextcloud.deck.ui.main

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.model.Stack
import it.niedermann.nextcloud.deck.model.full.FullCard
import it.niedermann.nextcloud.deck.ui.compose.components.ColorDot
import it.niedermann.nextcloud.deck.ui.compose.components.GroupDivider
import it.niedermann.nextcloud.deck.ui.compose.components.Ico
import it.niedermann.nextcloud.deck.ui.compose.components.SectionHeader
import it.niedermann.nextcloud.deck.ui.compose.components.SelectChip
import it.niedermann.nextcloud.deck.ui.compose.theme.Tone

/**
 * A modal sheet in the style of the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = androidx.compose.foundation.shape.CornerSize(0.dp), bottomEnd = androidx.compose.foundation.shape.CornerSize(0.dp)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
            content = content,
        )
    }
}

@Composable
fun SheetTitle(title: String, subtitle: String? = null) {
    Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A calm row with an icon and a label, the standard entry of sheets and the "More" screen.
 */
@Composable
fun ActionRow(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    trailing: @Composable () -> Unit = {},
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) leading() else Ico(icon, tint = if (enabled) tint else tint.copy(alpha = 0.4f), size = 22.dp)
        Spacer(Modifier.width(18.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) textColor else textColor.copy(alpha = 0.4f),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
    }
}

/**
 * Switches between the boards of the current account.
 */
@Composable
fun BoardSwitcherSheet(activity: MainActivity, state: BoardState, onDismiss: () -> Unit) {
    val account = state.account
    AppSheet(onDismiss) {
        SheetTitle(stringResource(R.string.nav_boards), account.userDisplayName?.takeIf { it.isNotBlank() } ?: account.name)
        state.boards.forEach { board ->
            val selected = board.localId == state.board?.localId
            ActionRow(
                icon = R.drawable.sym_view_kanban,
                label = board.board.title,
                onClick = {
                    activity.selectBoard(account, board.localId)
                    onDismiss()
                },
                textColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                leading = { ColorDot(Color(board.board.color), size = 14.dp, modifier = Modifier.padding(horizontal = 4.dp)) },
                trailing = { if (selected) Ico(R.drawable.sym_check, tint = MaterialTheme.colorScheme.primary, size = 20.dp) },
            )
        }
        if (!activity.isSelectionMode) {
            GroupDivider()
            if (account.serverDeckVersionAsObject.isSupported) {
                ActionRow(R.drawable.sym_add, stringResource(R.string.add_board), onClick = {
                    onDismiss()
                    activity.addBoard(account)
                })
            }
            if (state.hasArchivedBoards) {
                ActionRow(R.drawable.sym_archive, stringResource(R.string.archived_boards), onClick = {
                    onDismiss()
                    activity.openArchivedBoards(account)
                })
            }
        }
    }
}

/**
 * Actions of the current list and the current board.
 */
@Composable
fun BoardMenuSheet(activity: MainActivity, state: BoardState, onDismiss: () -> Unit) {
    val account = state.account
    val board = state.board ?: return
    val stack = state.currentStack
    val supported = account.serverDeckVersionAsObject.isSupported
    fun run(action: () -> Unit) {
        onDismiss()
        action()
    }

    AppSheet(onDismiss) {
        if (stack != null && state.canEdit) {
            SectionHeader(stringResource(R.string.list_with_title, stack.title), Modifier.padding(horizontal = 24.dp))
            ActionRow(R.drawable.sym_edit, stringResource(R.string.rename_list), onClick = { run { activity.renameList(stack.localId, stack.title) } })
            val index = state.stacks.indexOfFirst { it.localId == stack.localId }
            ActionRow(R.drawable.sym_chevron_right, stringResource(R.string.move_list_right), enabled = index < state.stacks.size - 1, onClick = {
                run { activity.moveList(account, board, stack.localId, true) }
            })
            ActionRow(R.drawable.sym_chevron_right, stringResource(R.string.move_list_left), enabled = index > 0, onClick = {
                run { activity.moveList(account, board, stack.localId, false) }
            }, leading = {
                Ico(R.drawable.sym_chevron_right, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (index > 0) 1f else 0.4f), size = 22.dp, modifier = Modifier.graphicsMirror())
            })
            ActionRow(R.drawable.sym_archive, stringResource(R.string.archive_cards), onClick = { run { activity.archiveCardsInList(account, stack.localId, stack.title) } })
            ActionRow(R.drawable.sym_delete, stringResource(R.string.delete_list), tint = Tone.danger, textColor = Tone.danger, onClick = {
                run { activity.deleteList(account, board, stack.localId) }
            })
            ActionRow(R.drawable.sym_add, stringResource(R.string.add_list), onClick = { run { activity.addList(account, board) } })
        }

        SectionHeader(stringResource(R.string.board_with_title, board.board.title), Modifier.padding(horizontal = 24.dp))
        if (supported && board.board.isPermissionManage) {
            ActionRow(R.drawable.sym_edit, stringResource(R.string.edit_board), onClick = { run { activity.editBoard(account, board) } })
            ActionRow(R.drawable.sym_label, stringResource(R.string.manage_tags), onClick = { run { activity.manageLabels(account, board) } })
        }
        if (supported && (board.board.isPermissionShare || board.board.isPermissionManage)) {
            ActionRow(R.drawable.sym_group, stringResource(R.string.share_board), onClick = { run { activity.shareBoard(account, board) } })
        }
        if (board.board.id != null) {
            ActionRow(R.drawable.sym_link, stringResource(R.string.share_link), onClick = { run { activity.onShareBoardLink(board.board) } })
        }
        if (supported && board.board.isPermissionManage) {
            ActionRow(R.drawable.sym_content_copy, stringResource(R.string.clone_board), onClick = { run { activity.onClone(account, board.board) } })
            ActionRow(R.drawable.sym_archive, stringResource(R.string.archive_board), onClick = { run { activity.onArchive(board.board) } })
            ActionRow(R.drawable.sym_delete, stringResource(R.string.delete_board), tint = Tone.danger, textColor = Tone.danger, onClick = { run { activity.deleteBoard(board) } })
        }
    }
}

/**
 * Everything that can be done with a card, opened by a long press.
 *
 * @param stacks the lists of the card's board to offer moving the card there directly, may be empty
 * @param canEdit whether the board of the card can be edited
 */
@Composable
fun CardActionsSheet(
    activity: MainActivity,
    account: Account,
    boardLocalId: Long,
    boardRemoteId: Long?,
    stacks: List<Stack>,
    canEdit: Boolean,
    fullCard: FullCard,
    subtitle: String?,
    onDismiss: () -> Unit,
) {
    val card = fullCard.card
    val supportsDone = account.serverDeckVersionAsObject.supportsDone()
    val assignedToMe = fullCard.assignedUsers.orEmpty().any { it.uid == account.userName }
    fun run(action: () -> Unit) {
        onDismiss()
        action()
    }

    AppSheet(onDismiss) {
        SheetTitle(card.title.orEmpty(), subtitle)

        if (canEdit) {
            val otherStacks = stacks.filter { it.localId != card.stackId }
            if (otherStacks.isNotEmpty()) {
                SectionHeader(stringResource(R.string.move_to_list), Modifier.padding(horizontal = 24.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(otherStacks, key = { it.localId }) { stack ->
                        SelectChip(stack.title, selected = false, onClick = { run { activity.moveCardToStack(account, boardLocalId, fullCard, stack.localId) } })
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            ActionRow(R.drawable.sym_drive_file_move, stringResource(R.string.move_to_other_board), onClick = { run { activity.moveCardToOtherBoard(boardLocalId, fullCard) } })
            if (supportsDone) {
                val done = card.done != null
                ActionRow(
                    if (done) R.drawable.sym_remove_done else R.drawable.sym_check_circle,
                    stringResource(if (done) R.string.label_clear_done else R.string.mark_as_done),
                    onClick = { run { activity.toggleDone(fullCard) } },
                )
            }
            ActionRow(
                if (assignedToMe) R.drawable.sym_person_remove else R.drawable.sym_person_add,
                stringResource(if (assignedToMe) R.string.action_card_unassign else R.string.action_card_assign),
                onClick = { run { if (assignedToMe) activity.unassignFromMe(account, fullCard) else activity.assignToMe(account, fullCard) } },
            )
        }
        if (boardRemoteId != null && card.id != null) {
            ActionRow(R.drawable.sym_link, stringResource(R.string.share_link), onClick = { run { activity.shareCardLink(account, boardRemoteId, fullCard) } })
        }
        ActionRow(R.drawable.sym_share, stringResource(R.string.share_content), onClick = { run { activity.shareCardContent(fullCard) } })
        if (canEdit) {
            ActionRow(R.drawable.sym_archive, stringResource(R.string.action_card_archive), onClick = { run { activity.archiveCard(fullCard) } })
            ActionRow(R.drawable.sym_delete, stringResource(R.string.action_card_delete), tint = Tone.danger, textColor = Tone.danger, onClick = {
                run { activity.deleteCard(fullCard) }
            })
        }
    }
}

private fun Modifier.graphicsMirror(): Modifier = graphicsLayer(scaleX = -1f)
