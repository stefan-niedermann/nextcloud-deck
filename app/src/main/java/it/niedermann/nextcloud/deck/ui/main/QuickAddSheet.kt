package it.niedermann.nextcloud.deck.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.ui.compose.components.ColorDot
import it.niedermann.nextcloud.deck.ui.compose.components.Ico
import it.niedermann.nextcloud.deck.ui.compose.components.SelectChip
import it.niedermann.nextcloud.deck.ui.compose.components.dayLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Quick entry for new cards: type, press enter, type the next one. Due date, assignment and the list are chips.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(activity: MainActivity, target: QuickAddTarget, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val account = target.account
    val board = target.board
    var title by rememberSaveable { mutableStateOf("") }
    var stackId by rememberSaveable { mutableLongStateOf(target.stackLocalId) }
    var dueEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var assignToMe by rememberSaveable { mutableStateOf(false) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var added by rememberSaveable { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    val maxLength = account.serverDeckVersionAsObject.cardTitleMaxLength

    fun dueInstant(): Instant? = dueEpochDay?.let { LocalDate.ofEpochDay(it).atStartOfDay(ZoneId.systemDefault()).toInstant() }

    fun create(openAfterwards: Boolean) {
        val text = title.trim()
        if (text.isEmpty()) return
        activity.createCard(account, board.localId, stackId, text, dueInstant(), assignToMe, openAfterwards)
        title = ""
        added++
        if (openAfterwards) onDismiss()
    }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    AppSheet(onDismiss) {
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            ColorDot(Color(board.board.color), size = 10.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                board.board.title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (added > 0) {
                Text(
                    pluralStringResource(R.plurals.cards_added, added, added),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        TextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .focusRequester(focusRequester),
            placeholder = { Text(stringResource(R.string.new_card_placeholder), style = MaterialTheme.typography.headlineSmall) },
            textStyle = MaterialTheme.typography.headlineSmall,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { create(false) }),
            singleLine = true,
            supportingText = if (title.trim().length > maxLength) ({ Text(stringResource(R.string.title_overflow_to_description, maxLength)) }) else null,
        )

        // Target list
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(target.stacks, key = { it.localId }) { stack ->
                SelectChip(stack.title, selected = stack.localId == stackId, onClick = { stackId = stack.localId })
            }
        }
        Spacer(Modifier.height(10.dp))

        // Due date and assignment
        val today = LocalDate.now().toEpochDay()
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                SelectChip(stringResource(R.string.filter_today), selected = dueEpochDay == today, icon = R.drawable.sym_event,
                    onClick = { dueEpochDay = if (dueEpochDay == today) null else today })
            }
            item {
                SelectChip(stringResource(R.string.filter_tomorrow), selected = dueEpochDay == today + 1, icon = R.drawable.sym_event_upcoming,
                    onClick = { dueEpochDay = if (dueEpochDay == today + 1) null else today + 1 })
            }
            item {
                val custom = dueEpochDay != null && dueEpochDay != today && dueEpochDay != today + 1
                SelectChip(
                    if (custom) dayLabel(context, dueInstant()!!, withTime = false) else stringResource(R.string.pick_date),
                    selected = custom,
                    icon = R.drawable.sym_calendar_month,
                    onClick = { pickDate = true },
                )
            }
            item {
                SelectChip(stringResource(R.string.action_card_assign), selected = assignToMe, icon = R.drawable.sym_person,
                    onClick = { assignToMe = !assignToMe })
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .imePadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { create(true) }, enabled = title.isNotBlank()) {
                Ico(R.drawable.sym_edit, size = 18.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.add_with_details))
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { create(false) }, enabled = title.isNotBlank()) {
                Text(stringResource(R.string.simple_add))
            }
        }
    }

    if (pickDate) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (dueEpochDay ?: today()).let { LocalDate.ofEpochDay(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { dueEpochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                    pickDate = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(android.R.string.cancel)) } },
        ) {
            Box { DatePicker(state = pickerState) }
        }
    }
}

private fun today(): Long = LocalDate.now().toEpochDay()
