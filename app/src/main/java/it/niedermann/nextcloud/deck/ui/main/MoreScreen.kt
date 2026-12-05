package it.niedermann.nextcloud.deck.ui.main

import androidx.core.net.toUri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.model.User
import it.niedermann.nextcloud.deck.ui.compose.components.AppCard
import it.niedermann.nextcloud.deck.ui.compose.components.Avatar
import it.niedermann.nextcloud.deck.ui.compose.components.GroupDivider
import it.niedermann.nextcloud.deck.ui.compose.components.Ico
import it.niedermann.nextcloud.deck.ui.compose.components.ScreenTitle
import it.niedermann.nextcloud.deck.ui.compose.components.SectionHeader
import it.niedermann.nextcloud.deck.ui.compose.components.observeAsState

/**
 * Accounts, archive, settings and information about the app as a calm list.
 */
@Composable
fun MoreScreen(activity: MainActivity, state: BoardState) {
    val account = state.account
    val accounts by remember { activity.accountViewModel.readAccounts() }.observeAsState()
    val debug by remember { activity.preferencesViewModel.`isDebugModeEnabled$`() }.observeAsState()
    val otherAccounts = accounts.orEmpty().filter { it.id != account.id }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitle(stringResource(R.string.nav_more), Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        }
        item {
            AppCard(padding = PaddingValues(vertical = 4.dp)) {
                AccountRow(account, selected = true, onClick = null)
                otherAccounts.forEach { other ->
                    GroupDivider(inset = 72.dp)
                    AccountRow(other, selected = false, onClick = { activity.switchAccount(other) })
                }
                GroupDivider(inset = 72.dp)
                ActionRow(R.drawable.sym_person_add, stringResource(R.string.add_account), onClick = activity::addAccount)
                ActionRow(R.drawable.sym_manage_accounts, stringResource(R.string.manage_accounts), onClick = activity::openManageAccounts)
            }
        }
        item {
            SectionHeader(stringResource(R.string.app_name_short), Modifier.padding(horizontal = 4.dp))
            AppCard(padding = PaddingValues(vertical = 4.dp)) {
                if (state.hasArchivedBoards) {
                    ActionRow(R.drawable.sym_archive, stringResource(R.string.archived_boards), onClick = { activity.openArchivedBoards(account) })
                }
                ActionRow(R.drawable.sym_settings, stringResource(R.string.simple_settings), onClick = { activity.openSettings(account) })
                ActionRow(R.drawable.sym_info, stringResource(R.string.about), onClick = { activity.openAbout(account) })
                if (debug == true) {
                    ActionRow(R.drawable.sym_share, stringResource(R.string.copy_logs), onClick = activity::shareDebugLogs)
                }
            }
        }
    }
}

@Composable
private fun AccountRow(account: Account, selected: Boolean, onClick: (() -> Unit)?) {
    val name = account.userDisplayName?.takeIf { it.isNotBlank() } ?: account.userName
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(account, User(account.userName, account.userName, name), size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // The host helps to tell apart accounts with the same user name
            Text(
                account.url.toUri().host.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) Ico(R.drawable.sym_check, tint = MaterialTheme.colorScheme.primary, size = 20.dp)
    }
}
