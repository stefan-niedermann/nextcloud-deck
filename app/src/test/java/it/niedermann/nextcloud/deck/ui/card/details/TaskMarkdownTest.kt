package it.niedermann.nextcloud.deck.ui.card.details

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskMarkdownTest {

    private val description = """
        Compare offers first.

        - [x] Check models
        - [ ] Decide
        * [X] Ask Anna
        - Not a task
    """.trimIndent()

    @Test
    fun tasks() {
        val tasks = TaskMarkdown.tasks(description)
        assertEquals(listOf("Check models", "Decide", "Ask Anna"), tasks.map { it.text })
        assertEquals(listOf(true, false, true), tasks.map { it.done })
    }

    @Test
    fun prose() {
        assertEquals("Compare offers first.\n\n- Not a task", TaskMarkdown.prose(description))
        assertEquals("", TaskMarkdown.prose(null))
    }

    @Test
    fun toggleKeepsEverythingElse() {
        val decide = TaskMarkdown.tasks(description)[1]
        val toggled = TaskMarkdown.toggle(description, decide.line)
        assertEquals(description.replace("- [ ] Decide", "- [x] Decide"), toggled)
        assertEquals(description, TaskMarkdown.toggle(toggled, decide.line))
    }

    @Test
    fun removeTask() {
        val decide = TaskMarkdown.tasks(description)[1]
        assertEquals(description.replace("- [ ] Decide\n", ""), TaskMarkdown.remove(description, decide.line))
    }

    @Test
    fun addTask() {
        // After the last task
        assertEquals(description.replace("* [X] Ask Anna", "* [X] Ask Anna\n- [ ] Order"), TaskMarkdown.add(description, " Order "))
        // To a description without tasks
        assertEquals("Some text\n\n- [ ] Order", TaskMarkdown.add("Some text\n", "Order"))
        assertEquals("- [ ] Order", TaskMarkdown.add(null, "Order"))
    }

    @Test
    fun replaceProseKeepsTasks() {
        assertEquals(
            "New text\n\n- [x] Check models\n- [ ] Decide\n* [X] Ask Anna",
            TaskMarkdown.replaceProse(description, "New text")
        )
        assertEquals("Only text", TaskMarkdown.replaceProse("Old", "Only text"))
        assertEquals("- [ ] Task", TaskMarkdown.replaceProse("Old\n- [ ] Task", ""))
    }
}
