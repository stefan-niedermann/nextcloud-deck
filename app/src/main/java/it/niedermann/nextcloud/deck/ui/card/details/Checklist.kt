package it.niedermann.nextcloud.deck.ui.card.details

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.ui.compose.components.AppCard
import it.niedermann.nextcloud.deck.ui.compose.components.GroupDivider
import it.niedermann.nextcloud.deck.ui.compose.components.Ico
import it.niedermann.nextcloud.deck.ui.compose.components.SectionHeader
import it.niedermann.nextcloud.deck.ui.compose.theme.Tone
import it.niedermann.nextcloud.deck.ui.compose.theme.onTone

/**
 * Tasks are stored as Markdown task list items in the description ("- [ ] Task", "- [x] Done"), the format of the
 * Deck web app. The app shows them as a real checklist and the rest of the description as text.
 */
internal object TaskMarkdown {

    private val TASK = Regex("""^(\s*[-*+]\s+\[)([ xX])(]\s?)(.*)$""")

    data class Task(val line: Int, val done: Boolean, val text: String)

    private fun lines(description: String?): List<String> = description.orEmpty().split("\n")

    fun tasks(description: String?): List<Task> = lines(description).mapIndexedNotNull { index, line ->
        TASK.find(line)?.let { Task(index, it.groupValues[2].isNotBlank(), it.groupValues[4]) }
    }

    /** The description without its tasks */
    fun prose(description: String?): String = lines(description)
        .filterNot { TASK.matches(it) }
        .joinToString("\n")
        .trim()

    fun toggle(description: String?, line: Int): String = lines(description).mapIndexed { index, text ->
        if (index != line) text else TASK.replace(text) { m ->
            m.groupValues[1] + (if (m.groupValues[2].isBlank()) "x" else " ") + m.groupValues[3] + m.groupValues[4]
        }
    }.joinToString("\n")

    fun remove(description: String?, line: Int): String = lines(description)
        .filterIndexed { index, _ -> index != line }
        .joinToString("\n")
        .trim()

    /** Adds a task after the last one, or at the end of the description */
    fun add(description: String?, text: String): String {
        val all = lines(description).toMutableList()
        val lastTask = all.indexOfLast { TASK.matches(it) }
        val task = "- [ ] ${text.trim()}"
        if (lastTask >= 0) {
            all.add(lastTask + 1, task)
            return all.joinToString("\n")
        }
        val current = description.orEmpty().trimEnd()
        return if (current.isEmpty()) task else "$current\n\n$task"
    }

    /** Replaces the text of the description, the tasks follow it */
    fun replaceProse(description: String?, prose: String): String {
        val taskLines = lines(description).filter { TASK.matches(it) }
        val text = prose.trimEnd()
        return when {
            taskLines.isEmpty() -> text
            text.isEmpty() -> taskLines.joinToString("\n")
            else -> text + "\n\n" + taskLines.joinToString("\n")
        }
    }
}

/**
 * The tasks of a card: tap to tick off (they are struck through), add new ones below.
 */
@Composable
internal fun Checklist(description: String?, canEdit: Boolean, onChange: (String) -> Unit) {
    val tasks = TaskMarkdown.tasks(description)
    if (tasks.isEmpty() && !canEdit) return
    val done = tasks.count { it.done }
    val haptics = LocalHapticFeedback.current
    var newTask by rememberSaveable { mutableStateOf("") }

    fun add() {
        val text = newTask.trim()
        if (text.isNotEmpty()) {
            onChange(TaskMarkdown.add(description, text))
            newTask = ""
        }
    }

    val title = stringResource(R.string.checklist)
    SectionHeader(if (tasks.isEmpty()) title else "$title $done/${tasks.size}", Modifier.padding(horizontal = 4.dp))
    AppCard(padding = PaddingValues(vertical = 4.dp)) {
        tasks.forEachIndexed { index, task ->
            if (index > 0) GroupDivider(inset = 56.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canEdit) {
                        if (!task.done) haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        onChange(TaskMarkdown.toggle(description, task.line))
                    }
                    .padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TaskCheck(task.done)
                Spacer(Modifier.width(16.dp))
                Text(
                    task.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 12.dp),
                )
                if (canEdit) {
                    IconButton(onClick = { onChange(TaskMarkdown.remove(description, task.line)) }) {
                        Ico(R.drawable.sym_close, size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant, contentDescription = stringResource(R.string.simple_delete))
                    }
                }
            }
        }
        if (canEdit) {
            if (tasks.isNotEmpty()) GroupDivider(inset = 56.dp)
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Ico(R.drawable.sym_add, size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                TextField(
                    value = newTask,
                    onValueChange = { newTask = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.add_task)) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                )
            }
        }
    }
}

@Composable
private fun TaskCheck(done: Boolean) {
    val fill by animateColorAsState(if (done) Tone.success else Color.Transparent, label = "taskFill")
    Box(
        Modifier
            .size(22.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(fill)
            .then(if (done) Modifier else Modifier.border(2.dp, Tone.faint, RoundedCornerShape(7.dp))),
        contentAlignment = Alignment.Center,
    ) {
        if (done) Ico(R.drawable.sym_check, tint = onTone, size = 16.dp)
    }
}
