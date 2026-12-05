package it.niedermann.nextcloud.deck.ui.main

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.model.enums.EDoneType
import it.niedermann.nextcloud.deck.model.enums.EDueType
import it.niedermann.nextcloud.deck.model.internal.FilterInformation
import it.niedermann.nextcloud.deck.ui.compose.components.Avatar
import it.niedermann.nextcloud.deck.ui.compose.components.ColorDot
import it.niedermann.nextcloud.deck.ui.compose.components.SectionHeader
import it.niedermann.nextcloud.deck.ui.compose.components.SelectChip
import it.niedermann.nextcloud.deck.ui.compose.components.observeAsState
import it.niedermann.nextcloud.deck.ui.filter.FilterViewModel

/**
 * All filter criteria on one page as chips. The selection is a draft until "Apply" is tapped.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(filterViewModel: FilterViewModel, account: Account, onDismiss: () -> Unit) {
    // Only when the sheet gets opened, not when it is recreated (e. g. on rotation) with a selection not yet applied
    var draftCreated by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!draftCreated) {
            filterViewModel.createFilterInformationDraft()
            draftCreated = true
        }
    }
    val draft by remember { filterViewModel.filterInformationDraft }.observeAsState()
    val labels by remember { filterViewModel.findProposalsForLabelsToAssign() }.observeAsState()
    val users by remember { filterViewModel.findProposalsForUsersToAssign() }.observeAsState()
    val current = draft ?: FilterInformation()

    AppSheet(onDismiss) {
        SheetTitle(stringResource(R.string.simple_filter))

        Section(stringResource(R.string.filter_tags_title)) {
            SelectChip(
                stringResource(R.string.no_assigned_label),
                selected = current.isNoAssignedLabel,
                onClick = { filterViewModel.setNotAssignedLabel(!current.isNoAssignedLabel) },
            )
            labels.orEmpty().forEach { label ->
                val selected = current.labels.any { it.localId == label.localId }
                SelectChip(
                    label.title,
                    selected = selected,
                    leading = { ColorDot(Color(label.color ?: 0xFF888888.toInt())) },
                    onClick = {
                        if (selected) filterViewModel.removeFilterInformationLabel(label) else filterViewModel.addFilterInformationDraftLabel(label)
                    },
                )
            }
        }

        Section(stringResource(R.string.filter_user_title)) {
            SelectChip(
                stringResource(R.string.simple_unassigned),
                selected = current.isNoAssignedUser,
                onClick = { filterViewModel.setNotAssignedUser(!current.isNoAssignedUser) },
            )
            users.orEmpty().forEach { user ->
                val selected = current.users.any { it.localId == user.localId }
                SelectChip(
                    user.displayname ?: user.uid,
                    selected = selected,
                    leading = { Avatar(account, user, size = 20.dp) },
                    onClick = {
                        if (selected) filterViewModel.removeFilterInformationUser(user) else filterViewModel.addFilterInformationUser(user)
                    },
                )
            }
        }

        val context = LocalContext.current
        Section(stringResource(R.string.filter_duedate_title)) {
            EDueType.entries.forEach { type ->
                SelectChip(type.toString(context), selected = current.dueType == type, onClick = { filterViewModel.setFilterInformationDraftDueType(type) })
            }
        }

        if (account.serverDeckVersionAsObject.supportsDone()) {
            Section(stringResource(R.string.filter_done_title)) {
                EDoneType.entries.forEach { type ->
                    SelectChip(type.toString(context), selected = current.doneType == type, onClick = { filterViewModel.setFilterInformationDraftDoneType(type) })
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                filterViewModel.clearFilterInformation(false)
                onDismiss()
            }) { Text(stringResource(R.string.simple_reset)) }
            Spacer(Modifier.weight(1f))
            Button(onClick = {
                filterViewModel.publishFilterInformationDraft()
                onDismiss()
            }) { Text(stringResource(R.string.apply_filter)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    SectionHeader(title, Modifier.padding(horizontal = 24.dp))
    FlowRow(
        Modifier.padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/**
 * A short, readable summary of an active filter, e. g. "Urgent, Anna · Overdue".
 */
fun filterSummary(context: Context, filter: FilterInformation): List<String> = buildList {
    val labels = filter.labels.mapNotNull { it.title } + listOfNotNull(if (filter.isNoAssignedLabel) context.getString(R.string.no_assigned_label) else null)
    if (labels.isNotEmpty()) add(labels.joinToString(", "))
    val users = filter.users.mapNotNull { it.displayname ?: it.uid } + listOfNotNull(if (filter.isNoAssignedUser) context.getString(R.string.simple_unassigned) else null)
    if (users.isNotEmpty()) add(users.joinToString(", "))
    if (filter.dueType != EDueType.NO_FILTER) add(filter.dueType.toString(context))
    if (filter.doneType != EDoneType.NO_FILTER) add(filter.doneType.toString(context))
    if (isEmpty()) add(context.getString(R.string.simple_filter))
}

@Composable
fun filterSummary(filter: FilterInformation): List<String> = filterSummary(LocalContext.current, filter)
