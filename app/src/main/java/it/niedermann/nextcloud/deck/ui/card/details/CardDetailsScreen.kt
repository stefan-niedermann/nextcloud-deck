package it.niedermann.nextcloud.deck.ui.card.details

import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentManager
import it.niedermann.android.markdown.MarkdownEditorImpl
import it.niedermann.android.markdown.MarkdownViewerImpl
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Card
import it.niedermann.nextcloud.deck.model.Label
import it.niedermann.nextcloud.deck.model.User
import it.niedermann.nextcloud.deck.model.full.FullCardWithProjects
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback
import it.niedermann.nextcloud.deck.ui.card.EditCardViewModel
import it.niedermann.nextcloud.deck.ui.card.projectresources.CardProjectResourcesDialog
import it.niedermann.nextcloud.deck.ui.compose.components.AppCard
import it.niedermann.nextcloud.deck.ui.compose.components.Avatar
import it.niedermann.nextcloud.deck.ui.compose.components.ColorDot
import it.niedermann.nextcloud.deck.ui.compose.components.Due
import it.niedermann.nextcloud.deck.ui.compose.components.GroupDivider
import it.niedermann.nextcloud.deck.ui.compose.components.Ico
import it.niedermann.nextcloud.deck.ui.compose.components.LabelPill
import it.niedermann.nextcloud.deck.ui.compose.components.SectionHeader
import it.niedermann.nextcloud.deck.ui.compose.components.color
import it.niedermann.nextcloud.deck.ui.compose.components.dayLabel
import it.niedermann.nextcloud.deck.ui.compose.components.dueOf
import it.niedermann.nextcloud.deck.ui.compose.components.observeAsState
import it.niedermann.nextcloud.deck.ui.compose.theme.Tone
import it.niedermann.nextcloud.deck.ui.main.ActionRow
import it.niedermann.nextcloud.deck.ui.main.AppSheet
import it.niedermann.nextcloud.deck.ui.main.SheetTitle
import okhttp3.Headers
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

/**
 * The details of a card read like a note: the description first, then the properties as calm rows.
 * Changes are written to the card held by the [EditCardViewModel], which is saved when leaving the card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardDetailsScreen(viewModel: EditCardViewModel, fragmentManager: FragmentManager) {
    val fullCard = viewModel.fullCard ?: return
    val card = fullCard.card
    val account = viewModel.account
    val version = account.serverDeckVersionAsObject
    val canEdit = viewModel.canEdit()
    val context = LocalContext.current

    // The card is a mutable Java object: every change bumps the revision to update the screen
    var revision by remember { mutableIntStateOf(0) }
    fun changed() = revision++
    revision.let { }

    var showLabels by rememberSaveable { mutableStateOf(false) }
    var showUsers by rememberSaveable { mutableStateOf(false) }
    var showDependents by rememberSaveable { mutableStateOf(false) }
    val cardColor by remember { viewModel.cardColor }.observeAsState()

    Column(
        Modifier
            .fillMaxSize()
            // Lets the header of the activity scroll away together with the details
            .nestedScroll(rememberNestedScrollInteropConnection())
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Description(viewModel, canEdit, revision)

        Checklist(card.description, canEdit) {
            card.description = it
            changed()
        }

        Spacer(Modifier.height(12.dp))
        AppCard(padding = PaddingValues(vertical = 4.dp)) {
            val done = card.done
            if (done == null) {
                DateRow(
                    icon = R.drawable.sym_event,
                    label = stringResource(R.string.hint_due_date_date),
                    value = card.dueDate,
                    // Only overdue and today stand out, other dates are plain text
                    tone = dueOf(card.dueDate, null)?.takeIf { it == Due.OVERDUE || it == Due.TODAY }?.color(),
                    enabled = canEdit,
                    onChange = {
                        card.dueDate = it
                        changed()
                    },
                )
                if (version.supportsStartDate()) {
                    GroupDivider(inset = 56.dp)
                    DateRow(
                        icon = R.drawable.sym_start,
                        label = stringResource(R.string.hint_start_date_date),
                        value = card.startDate,
                        tone = null,
                        enabled = canEdit,
                        onChange = {
                            card.startDate = it
                            changed()
                        },
                    )
                }
            } else {
                PropertyRow(R.drawable.sym_event_available, stringResource(R.string.filter_done_done), tint = Tone.success) {
                    Text(dayLabel(context, done), style = MaterialTheme.typography.bodyLarge, color = Tone.success)
                    card.dueDate?.let {
                        Text(stringResource(R.string.label_due_at, dayLabel(context, it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            GroupDivider(inset = 56.dp)
            PropertyRow(R.drawable.sym_label, stringResource(R.string.filter_tags_title), onClick = if (canEdit) ({ showLabels = true }) else null) {
                val labels = fullCard.labels.orEmpty()
                if (labels.isEmpty()) {
                    Placeholder(stringResource(if (canEdit) R.string.add_tags else R.string.no_tags))
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        labels.forEach { label -> LabelPill(label.title.orEmpty(), Color(label.color ?: 0xFF888888.toInt())) }
                    }
                }
            }

            GroupDivider(inset = 56.dp)
            PropertyRow(R.drawable.sym_group, stringResource(R.string.assigned_users), onClick = if (canEdit) ({ showUsers = true }) else null) {
                val users = fullCard.assignedUsers.orEmpty()
                if (users.isEmpty()) {
                    Placeholder(stringResource(if (canEdit) R.string.hint_assign_people else R.string.simple_unassigned))
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        users.forEach { user ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(account, user, size = 24.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(user.displayname ?: user.uid, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            if (version.supportsCardColor()) {
                GroupDivider(inset = 56.dp)
                PropertyRow(
                    R.drawable.sym_palette,
                    stringResource(R.string.label_color),
                    onClick = if (canEdit) ({
                        PickColorDialogFragment.newInstance(viewModel.cardColor.value).show(fragmentManager, PickColorDialogFragment::class.java.simpleName)
                    }) else null,
                ) {
                    val color = cardColor
                    if (color == null) {
                        Placeholder(stringResource(R.string.no_color))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(Color(color), size = 16.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(String.format("#%06X", 0xFFFFFF and color), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        if (version.supportsDependents()) {
            Dependents(fullCard, canEdit && card.done == null, onAdd = { showDependents = true }, onChange = ::changed)
        }

        val projects = fullCard.projects.orEmpty()
        if (projects.isNotEmpty()) {
            SectionHeader(stringResource(R.string.projects_title), Modifier.padding(horizontal = 4.dp))
            AppCard(padding = PaddingValues(vertical = 4.dp)) {
                projects.forEachIndexed { index, project ->
                    if (index > 0) GroupDivider(inset = 56.dp)
                    ActionRow(R.drawable.sym_link, project.name, onClick = {
                        CardProjectResourcesDialog.newInstance(project.name, project.resources).show(fragmentManager, CardProjectResourcesDialog::class.java.simpleName)
                    })
                }
            }
        }

        if (version.supportsDone() && canEdit) {
            Spacer(Modifier.height(20.dp))
            OutlinedButton(
                onClick = {
                    card.done = if (card.done == null) Instant.now() else null
                    changed()
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Ico(if (card.done == null) R.drawable.sym_check_circle else R.drawable.sym_remove_done, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (card.done == null) R.string.mark_as_done else R.string.label_clear_done))
            }
        }
        // System bars and keyboard are handled by the pager of the activity
        Spacer(Modifier.height(24.dp))
    }

    if (showLabels) {
        LabelSheet(viewModel, fullCard, onChange = ::changed, onDismiss = { showLabels = false })
    }
    if (showUsers) {
        UserSheet(viewModel, fullCard, onChange = ::changed, onDismiss = { showUsers = false })
    }
    if (showDependents) {
        DependentSheet(viewModel, fullCard, onChange = ::changed, onDismiss = { showDependents = false })
    }
}

@Composable
private fun Placeholder(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/**
 * A property: icon, small label and the value below; tapping it changes the value.
 */
@Composable
private fun PropertyRow(
    @DrawableRes icon: Int,
    label: String,
    onClick: (() -> Unit)? = null,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(icon, tint = tint, size = 22.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            content()
        }
        trailing()
    }
}

/**
 * A date with a menu of quick choices (today, tomorrow, next week), a calendar and the time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRow(
    @DrawableRes icon: Int,
    label: String,
    value: Instant?,
    tone: Color?,
    enabled: Boolean,
    onChange: (Instant?) -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val currentTime = value?.atZone(zone)?.toLocalTime() ?: LocalTime.MIDNIGHT

    fun setDate(date: LocalDate) = onChange(date.atTime(currentTime).atZone(zone).toInstant())

    Box {
        PropertyRow(
            icon, label,
            onClick = if (enabled) ({ menu = true }) else null,
            tint = tone ?: MaterialTheme.colorScheme.onSurfaceVariant,
            trailing = {
                if (enabled && value != null) {
                    IconButton(onClick = { onChange(null) }) {
                        Ico(R.drawable.sym_close, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 18.dp, contentDescription = stringResource(R.string.simple_reset))
                    }
                }
            },
        ) {
            if (value == null) {
                Placeholder(stringResource(R.string.no_date))
            } else {
                Text(dayLabel(context, value), style = MaterialTheme.typography.bodyLarge, color = tone ?: MaterialTheme.colorScheme.onSurface)
            }
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            val today = LocalDate.now()
            DropdownMenuItem(text = { Text(stringResource(R.string.filter_today)) }, onClick = { setDate(today); menu = false },
                leadingIcon = { Ico(R.drawable.sym_today) })
            DropdownMenuItem(text = { Text(stringResource(R.string.filter_tomorrow)) }, onClick = { setDate(today.plusDays(1)); menu = false },
                leadingIcon = { Ico(R.drawable.sym_event_upcoming) })
            DropdownMenuItem(text = { Text(stringResource(R.string.next_week)) }, onClick = {
                setDate(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)))
                menu = false
            }, leadingIcon = { Ico(R.drawable.sym_event) })
            DropdownMenuItem(text = { Text(stringResource(R.string.pick_date)) }, onClick = { pickDate = true; menu = false },
                leadingIcon = { Ico(R.drawable.sym_calendar_month) })
            DropdownMenuItem(text = { Text(stringResource(R.string.hint_due_date_time)) }, onClick = { pickTime = true; menu = false },
                leadingIcon = { Ico(R.drawable.sym_schedule) })
        }
    }

    if (pickDate) {
        val initial = (value?.atZone(zone)?.toLocalDate() ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { setDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    pickDate = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(android.R.string.cancel)) } },
        ) { DatePicker(state = state) }
    }

    if (pickTime) {
        val state = rememberTimePickerState(currentTime.hour, currentTime.minute, android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = {
                TextButton(onClick = {
                    val date = value?.atZone(zone)?.toLocalDate() ?: LocalDate.now()
                    onChange(date.atTime(state.hour, state.minute).atZone(zone).toInstant())
                    pickTime = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text(stringResource(android.R.string.cancel)) } },
            text = { TimePicker(state = state) },
        )
    }
}

/**
 * The description as Markdown. The existing editor and viewer are used, which support mentions, links and checkboxes.
 */
@Composable
private fun Description(viewModel: EditCardViewModel, canEdit: Boolean, revision: Int) {
    val context = LocalContext.current
    val card = viewModel.fullCard?.card ?: return
    val preview by remember { viewModel.descriptionMode }.observeAsState()
    val boardColor by remember { viewModel.boardColor }.observeAsState()
    val ssoAccount = remember { viewModel.account.getSingleSignOnAccount(context).orElse(null) }
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val prose = TaskMarkdown.prose(card.description)
    val showViewer = !canEdit || (preview == true && prose.isNotBlank())
    // E. g. an attachment has been inserted into the description from the attachments tab
    val external by remember { viewModel.descriptionChangedFromExternal() }.observeAsState()
    var editor by remember { mutableStateOf<MarkdownEditorImpl?>(null) }
    androidx.compose.runtime.LaunchedEffect(external) {
        external?.let { editor?.setMarkdownString(TaskMarkdown.prose(it)) }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionHeader(stringResource(R.string.label_description), Modifier.weight(1f).padding(start = 4.dp))
        if (canEdit && prose.isNotBlank()) {
            TextButton(onClick = { viewModel.toggleDescriptionPreviewMode() }) {
                Ico(if (showViewer) R.drawable.sym_edit else R.drawable.sym_visibility, size = 18.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (showViewer) R.string.edit else R.string.preview))
            }
        }
    }

    AppCard(padding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
        if (showViewer) {
            AndroidView(
                factory = { ctx ->
                    MarkdownViewerImpl(ctx).apply {
                        setTextColor(textColor)
                        setLinkTextColor(accent)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        // More air between the lines than the default, it is read like a note
                        setLineSpacing(0f, 1.2f)
                        setPadding(40, 32, 40, 32)
                        setMarkdownStringChangedListener { card.description = TaskMarkdown.replaceProse(card.description, it?.toString() ?: "") }
                    }
                },
                update = { viewer ->
                    external.let { }
                    revision.let { }
                    viewer.setCurrentSingleSignOnAccount(ssoAccount, boardColor ?: accent)
                    viewer.setMarkdownString(TaskMarkdown.prose(card.description))
                },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    MarkdownEditorImpl(ctx).apply {
                        background = null
                        setTextColor(textColor)
                        setHintTextColor(hintColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        setLineSpacing(0f, 1.2f)
                        setPadding(40, 32, 40, 32)
                        hint = ctx.getString(R.string.add_description)
                        minLines = 3
                        setMarkdownString(TaskMarkdown.prose(card.description))
                        // The editor only holds the text, the tasks are kept in the description behind it
                        setMarkdownStringChangedListener { card.description = TaskMarkdown.replaceProse(card.description, it?.toString() ?: "") }
                        editor = this
                    }
                },
                update = { view -> view.setCurrentSingleSignOnAccount(ssoAccount, boardColor ?: accent) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Dependents(fullCard: FullCardWithProjects, enabled: Boolean, onAdd: () -> Unit, onChange: () -> Unit) {
    SectionHeader(
        stringResource(R.string.label_dependent_cards),
        Modifier.padding(horizontal = 4.dp),
        action = if (enabled) stringResource(R.string.simple_add) else null,
        onAction = onAdd,
    )
    val dependents = fullCard.dependents.orEmpty()
    if (dependents.isEmpty()) {
        Text(
            stringResource(R.string.no_dependent_cards),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        return
    }
    AppCard(padding = PaddingValues(vertical = 4.dp)) {
        dependents.toList().forEachIndexed { index, dependent ->
            if (index > 0) GroupDivider(inset = 56.dp)
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val done = dependent.done != null
                Ico(if (done) R.drawable.sym_check_circle else R.drawable.sym_radio_button_unchecked, tint = if (done) Tone.success else MaterialTheme.colorScheme.onSurfaceVariant, size = 22.dp)
                Spacer(Modifier.width(16.dp))
                Text(
                    dependent.title.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (enabled) {
                    IconButton(onClick = {
                        fullCard.dependentCardRemoteIDs.remove(dependent.id)
                        fullCard.dependents.remove(dependent)
                        onChange()
                    }) { Ico(R.drawable.sym_close, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 18.dp, contentDescription = stringResource(R.string.simple_delete)) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Pickers
// ---------------------------------------------------------------------------------------------------------------------

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, placeholder: String) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        singleLine = true,
        placeholder = { Text(placeholder) },
        leadingIcon = { Ico(R.drawable.sym_search, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        shape = RoundedCornerShape(28.dp),
    )
}

/**
 * All labels of the board with a check; new labels can be created from the search term.
 */
@Composable
private fun LabelSheet(viewModel: EditCardViewModel, fullCard: FullCardWithProjects, onChange: () -> Unit, onDismiss: () -> Unit) {
    val account = viewModel.account
    val board by remember { viewModel.getFullBoardById(account.id, viewModel.boardId) }.observeAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    revision.let { }
    val assigned = fullCard.labels
    val term = query.trim()
    val labels = board?.labels.orEmpty().filter { term.isEmpty() || it.title.orEmpty().contains(term, ignoreCase = true) }
    val canCreate = board?.board?.isPermissionManage == true && term.isNotEmpty() && board?.labels.orEmpty().none { it.title.equals(term, ignoreCase = true) }

    AppSheet(onDismiss) {
        SheetTitle(stringResource(R.string.filter_tags_title))
        SearchField(query, { query = it }, stringResource(R.string.search_or_create_tag))
        labels.forEach { label ->
            val selected = assigned.any { it.localId == label.localId }
            ActionRow(
                icon = R.drawable.sym_label,
                label = label.title.orEmpty(),
                onClick = {
                    if (selected) assigned.removeAll { it.localId == label.localId } else assigned.add(label)
                    revision++
                    onChange()
                },
                leading = { ColorDot(Color(label.color ?: 0xFF888888.toInt()), size = 14.dp, modifier = Modifier.padding(horizontal = 4.dp)) },
                trailing = { if (selected) Ico(R.drawable.sym_check, tint = MaterialTheme.colorScheme.primary, size = 20.dp) },
            )
        }
        if (canCreate) {
            ActionRow(R.drawable.sym_add, stringResource(R.string.create_tag, term), onClick = {
                val label = Label().apply {
                    title = term
                    setColor(board?.labels.orEmpty().size.let { DEFAULT_LABEL_COLORS[it % DEFAULT_LABEL_COLORS.size] })
                    boardId = viewModel.boardId
                }
                viewModel.createLabel(account.id, label, viewModel.boardId, object : IResponseCallback<Label> {
                    override fun onResponse(response: Label, headers: Headers?) {
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            assigned.add(response)
                            revision++
                            onChange()
                        }
                    }
                })
                query = ""
            }, tint = MaterialTheme.colorScheme.primary, textColor = MaterialTheme.colorScheme.primary)
        }
    }
}

private val DEFAULT_LABEL_COLORS = listOf("31CC7C", "317CCC", "FF7A66", "F1DB50", "7C31CC", "CC317C", "3A3B3D", "CACBCD")

/**
 * Users the board is shared with; the search also looks for users on the server.
 */
@Composable
private fun UserSheet(viewModel: EditCardViewModel, fullCard: FullCardWithProjects, onChange: () -> Unit, onDismiss: () -> Unit) {
    val account = viewModel.account
    var query by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    revision.let { }
    val proposals by remember(query.trim()) { viewModel.findUsersToAssign(query) }.observeAsState()
    val assigned = fullCard.assignedUsers

    AppSheet(onDismiss) {
        SheetTitle(stringResource(R.string.assigned_users))
        SearchField(query, { query = it }, stringResource(R.string.hint_assign_people))
        val candidates = (assigned.filter { query.isBlank() } + proposals.orEmpty().filter { proposal -> assigned.none { it.uid == proposal.uid } })
        candidates.forEach { user: User ->
            val selected = assigned.any { it.uid == user.uid }
            ActionRow(
                icon = R.drawable.sym_person,
                label = user.displayname ?: user.uid,
                onClick = {
                    if (selected) assigned.removeAll { it.uid == user.uid } else assigned.add(user)
                    revision++
                    onChange()
                },
                leading = { Avatar(account, user, size = 28.dp) },
                trailing = { if (selected) Ico(R.drawable.sym_check, tint = MaterialTheme.colorScheme.primary, size = 20.dp) },
            )
        }
    }
}

/**
 * Search for cards of the board the current card depends on.
 */
@Composable
private fun DependentSheet(viewModel: EditCardViewModel, fullCard: FullCardWithProjects, onChange: () -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val results by remember(query.trim()) { viewModel.findDependencyCandidates(query) }.observeAsState()

    AppSheet(onDismiss) {
        SheetTitle(stringResource(R.string.label_dependent_cards))
        SearchField(query, { query = it }, stringResource(R.string.simple_search))
        results.orEmpty()
            .filter { candidate -> fullCard.dependents.none { it.localId == candidate.localId } }
            .forEach { candidate: Card ->
                ActionRow(R.drawable.sym_add, candidate.title.orEmpty(), onClick = {
                    if (!fullCard.dependentCardRemoteIDs.contains(candidate.id)) fullCard.dependentCardRemoteIDs.add(candidate.id)
                    fullCard.dependents.add(candidate)
                    onChange()
                    onDismiss()
                })
            }
        if (query.isNotBlank() && results != null && results!!.isEmpty()) {
            Text(
                stringResource(R.string.no_search_results_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}
