package it.niedermann.nextcloud.deck.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.niedermann.nextcloud.sso.glide.SingleSignOnUrl
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.model.enums.DBStatus
import it.niedermann.nextcloud.deck.model.full.FullCard
import it.niedermann.nextcloud.deck.ui.compose.components.AvatarStack
import it.niedermann.nextcloud.deck.ui.compose.components.Ico
import it.niedermann.nextcloud.deck.ui.compose.components.LabelPill
import it.niedermann.nextcloud.deck.ui.compose.components.Meta
import it.niedermann.nextcloud.deck.ui.compose.components.color
import it.niedermann.nextcloud.deck.ui.compose.components.dayLabel
import it.niedermann.nextcloud.deck.ui.compose.components.dueOf
import it.niedermann.nextcloud.deck.ui.compose.components.rememberGlideBitmap
import it.niedermann.nextcloud.deck.ui.compose.components.softShadow
import it.niedermann.nextcloud.deck.ui.compose.theme.LocalDark
import it.niedermann.nextcloud.deck.ui.compose.theme.Tone
import it.niedermann.nextcloud.deck.ui.compose.theme.onTone
import it.niedermann.nextcloud.deck.util.AttachmentUtil
import it.niedermann.nextcloud.deck.util.MimeTypeUtil

/**
 * How a card is displayed, derived from the settings.
 */
data class CardStyle(
    val compact: Boolean = false,
    val coverImages: Boolean = true,
)

/**
 * A card in a list. Hierarchy: the title first, then labels, then quiet meta information. A custom card colour is
 * shown as a stripe on the leading edge instead of colouring the whole card.
 *
 * @param onToggleDone shows a round check in front of the title if the server supports marking cards as done
 * @param context optional line above the title, e. g. board and list in the overview of upcoming cards
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun CardItem(
    fullCard: FullCard,
    account: Account,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: CardStyle = CardStyle(),
    onLongClick: (() -> Unit)? = null,
    onToggleDone: (() -> Unit)? = null,
    context: (@Composable () -> Unit)? = null,
    dragging: Boolean = false,
) {
    val card = fullCard.card
    val isDone = card.done != null
    val shape = RoundedCornerShape(18.dp)
    val dark = LocalDark.current
    val borderColor by animateColorAsState(
        if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        label = "cardBorder"
    )
    val stripe = card.color?.let { Color(it) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (dark) Modifier else Modifier.softShadow(shape, alpha = if (dragging) 0.14f else 0.05f, radius = if (dragging) 24.dp else 16.dp))
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = shape,
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            if (stripe != null) {
                Box(Modifier.width(4.dp).fillMaxHeight().background(stripe))
            }
            Column(Modifier.weight(1f)) {
                if (style.coverImages && !style.compact) {
                    CoverImage(fullCard, account)
                }
                if (context != null) {
                    // Above the check, so the check stays on the line of the title
                    Box(Modifier.padding(start = if (onToggleDone != null) 44.dp else 16.dp, end = 14.dp, top = 12.dp)) { context() }
                }
                Row(
                    Modifier.padding(
                        start = if (onToggleDone != null) 4.dp else 16.dp,
                        end = 14.dp,
                        top = if (context != null) 0.dp else if (style.compact) 6.dp else 10.dp,
                        bottom = if (style.compact) 6.dp else 12.dp,
                    ),
                    verticalAlignment = if (style.compact) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (onToggleDone != null) {
                        DoneCheck(isDone, onToggleDone)
                    }
                    Column(Modifier.weight(1f).padding(top = if (onToggleDone != null && !style.compact) 8.dp else if (context != null) 2.dp else 0.dp)) {
                        Text(
                            card.title?.trim().orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            textDecoration = if (isDone) TextDecoration.LineThrough else null,
                            maxLines = if (style.compact) 1 else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (style.compact) {
                            CompactLabels(fullCard)
                        } else {
                            val labels = fullCard.labels.orEmpty()
                            if (labels.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    labels.forEach { label ->
                                        LabelPill(label.title.orEmpty(), Color(label.color ?: 0xFF888888.toInt()))
                                    }
                                }
                            }
                            MetaRow(fullCard, account, isDone)
                        }
                    }
                    if (style.compact) {
                        CompactMeta(fullCard, isDone)
                    }
                }
            }
        }
    }
}

/**
 * The round check in front of a card, which fills and pops when tapped.
 */
@Composable
private fun DoneCheck(done: Boolean, onToggle: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val fill by animateColorAsState(if (done) Tone.success else Color.Transparent, label = "doneFill")
    val scale by animateFloatAsState(if (done) 1f else 0.92f, spring(dampingRatio = 0.4f, stiffness = 600f), label = "donePop")
    val description = stringResource(if (done) R.string.label_clear_done else R.string.mark_as_done)
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                onToggle()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .scale(scale)
                .size(22.dp)
                .clip(CircleShape)
                .background(fill)
                .then(if (done) Modifier else Modifier.border(2.dp, Tone.faint, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Ico(R.drawable.sym_check, tint = onTone, size = 16.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetaRow(fullCard: FullCard, account: Account, isDone: Boolean) {
    val context = LocalContext.current
    val card = fullCard.card
    val due = dueOf(card.dueDate, card.done)
    val taskStatus = card.taskStatus
    val comments = fullCard.commentCount
    val attachments = fullCard.attachments.orEmpty().size
    val users = fullCard.assignedUsers.orEmpty()
    val notSynced = DBStatus.LOCAL_EDITED == fullCard.statusEnum
    val hasMeta = due != null || taskStatus.taskCount > 0 || comments > 0 || attachments > 0 || users.isNotEmpty() || notSynced ||
            !card.description.isNullOrBlank()
    if (!hasMeta) return

    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (due != null) {
                val date = if (isDone) card.done else card.dueDate
                if (date != null) {
                    Meta(
                        if (isDone) R.drawable.sym_event_available else R.drawable.sym_event,
                        dayLabel(context, date),
                        due.color()
                    )
                }
            }
            if (taskStatus.taskCount > 0) {
                Meta(
                    R.drawable.sym_checklist,
                    "${taskStatus.doneCount}/${taskStatus.taskCount}",
                    if (taskStatus.doneCount == taskStatus.taskCount) Tone.success else MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!card.description.isNullOrBlank()) {
                Meta(R.drawable.sym_notes, null, contentDescription = stringResource(R.string.label_description))
            }
            if (comments > 0) {
                Meta(R.drawable.sym_chat_bubble, comments.toString(), contentDescription = stringResource(R.string.card_edit_comments))
            }
            if (attachments > 0) {
                Meta(R.drawable.sym_attach_file, attachments.toString(), contentDescription = stringResource(R.string.attachments))
            }
            if (notSynced) {
                Meta(R.drawable.sym_sync, null, MaterialTheme.colorScheme.primary, contentDescription = stringResource(R.string.not_synced_yet))
            }
        }
        if (users.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            AvatarStack(account, users, size = 24.dp)
        }
    }
}

/**
 * In compact mode labels are small coloured dots below the title.
 */
@Composable
private fun CompactLabels(fullCard: FullCard) {
    val labels = fullCard.labels.orEmpty()
    if (labels.isEmpty()) return
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.take(8).forEach { label ->
            Box(
                Modifier
                    .size(width = 18.dp, height = 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(label.color ?: 0xFF888888.toInt()))
            )
        }
    }
}

@Composable
private fun CompactMeta(fullCard: FullCard, isDone: Boolean) {
    val context = LocalContext.current
    val card = fullCard.card
    val due = dueOf(card.dueDate, card.done) ?: return
    val date = (if (isDone) card.done else card.dueDate) ?: return
    Spacer(Modifier.width(8.dp))
    Text(dayLabel(context, date, withTime = false), style = MaterialTheme.typography.labelMedium, color = due.color(), maxLines = 1)
}

/**
 * The first image attachment as a cover. Only one, more pictures would push the content out of view.
 */
@Composable
private fun CoverImage(fullCard: FullCard, account: Account) {
    val attachment = remember(fullCard) {
        fullCard.attachments.orEmpty().firstOrNull { MimeTypeUtil.isImage(it.mimetype) }
    } ?: return
    val height = 120.dp
    val density = LocalDensity.current
    val widthPx = with(density) { 360.dp.roundToPx() }
    val heightPx = with(density) { height.roundToPx() }
    val model = remember(attachment, account) {
        AttachmentUtil.getThumbnailUrl(account, fullCard.card.id, attachment, widthPx, heightPx)
            .map { uri -> if (uri.scheme == "file" || uri.scheme == null) uri.toString() else SingleSignOnUrl(account.name, uri.toString()) }
            .orElse(null)
    }
    val bitmap = rememberGlideBitmap(model, 360.dp, height)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(height))
        } else {
            Ico(R.drawable.sym_image, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), size = 28.dp)
        }
    }
}
