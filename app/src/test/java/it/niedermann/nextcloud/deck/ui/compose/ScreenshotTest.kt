package it.niedermann.nextcloud.deck.ui.compose

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.model.Card
import it.niedermann.nextcloud.deck.model.Label
import it.niedermann.nextcloud.deck.model.User
import it.niedermann.nextcloud.deck.model.full.FullCard
import it.niedermann.nextcloud.deck.ui.compose.components.ColorDot
import it.niedermann.nextcloud.deck.ui.compose.components.ScreenTitle
import it.niedermann.nextcloud.deck.ui.compose.components.SectionHeader
import it.niedermann.nextcloud.deck.ui.compose.components.SelectChip
import it.niedermann.nextcloud.deck.ui.compose.theme.DeckTheme
import it.niedermann.nextcloud.deck.ui.compose.theme.Tone
import it.niedermann.nextcloud.deck.ui.main.ActionRow
import it.niedermann.nextcloud.deck.ui.main.BoardHeader
import it.niedermann.nextcloud.deck.ui.main.CardItem
import it.niedermann.nextcloud.deck.ui.main.CardStyle
import it.niedermann.nextcloud.deck.ui.main.Dock
import it.niedermann.nextcloud.deck.ui.main.MainTab
import it.niedermann.nextcloud.deck.ui.main.SheetTitle
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Renders the Compose screens with sample data into PNG files to review the design without a Nextcloud account.
 *
 * Only runs when the environment variable <code>DECK_SCREENSHOTS</code> is set, e. g.
 * <code>DECK_SCREENSHOTS=1 ./gradlew :app:testDevDebugUnitTest --tests "*ScreenshotTest*"</code>.
 * The images are written to <code>app/build/screenshots</code>.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val account = Account(1L, "jan@cloud.example.com", "jan", "https://cloud.example.com")

    private fun capture(name: String, dark: Boolean, content: @Composable () -> Unit) {
        assumeTrue(System.getenv("DECK_SCREENSHOTS") != null)
        compose.setContent {
            DeckTheme(dark = dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name-${if (dark) "dark" else "light"}.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun cardsLight() = capture("cards", false) { Cards() }

    @Test
    fun cardsDark() = capture("cards", true) { Cards() }

    @Test
    fun boardLight() = capture("board", false) { Board() }

    @Test
    fun boardDark() = capture("board", true) { Board() }

    @Test
    fun todayLight() = capture("today", false) { Today() }

    @Test
    fun sheetLight() = capture("sheet", false) { Sheet() }

    @Test
    fun detailsLight() = capture("details", false) { Details() }

    @Test
    fun detailsDark() = capture("details", true) { Details() }

    @Composable
    private fun Details() {
        val viewModel = androidx.compose.runtime.remember {
            it.niedermann.nextcloud.deck.ui.card.EditCardViewModel(androidx.test.core.app.ApplicationProvider.getApplicationContext()).apply {
                // There is no Nextcloud app in tests, so the sync repository can not be created: set the account only
                it.niedermann.nextcloud.deck.ui.card.EditCardViewModel::class.java.getDeclaredField("account").apply { isAccessible = true }.set(this, this@ScreenshotTest.account)
                val card = it.niedermann.nextcloud.deck.model.full.FullCardWithProjects().apply {
                    val sample = SampleData.cards()[0]
                    this.card = sample.card.apply { localId = 1L }
                    this.labels = sample.labels.toMutableList()
                    this.assignedUsers = sample.assignedUsers.toMutableList()
                    this.attachments = mutableListOf()
                }
                initializeExistingCard(1L, card, true)
                setCanEdit(true)
            }
        }
        val activity = androidx.compose.runtime.remember {
            org.robolectric.Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup().get()
        }
        it.niedermann.nextcloud.deck.ui.card.details.CardDetailsScreen(viewModel, activity.supportFragmentManager)
    }

    @Composable
    private fun Cards() {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SampleData.cards().forEach { card ->
                CardItem(card, account, onClick = {}, onToggleDone = {})
            }
            CardItem(SampleData.cards()[0], account, onClick = {}, style = CardStyle(compact = true), onToggleDone = {})
        }
    }

    @Composable
    private fun Board() {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
                BoardHeader(
                    boardTitle = "Haushalt", boardColor = 0xFF3794AC.toInt(), overline = "Boards", subtitle = null,
                    canSwitchBoard = true, showMenu = true, filterActive = true, searching = false,
                    onBoardSwitcher = {}, onSearch = {}, onFilter = {}, onMenu = {},
                )
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectChip("Offen", selected = true, onClick = {})
                    SelectChip("In Arbeit", selected = false, onClick = {})
                    SelectChip("Erledigt", selected = false, onClick = {})
                    SelectChip("Liste", selected = false, icon = R.drawable.sym_add, onClick = {})
                }
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SampleData.cards().take(3).forEach { CardItem(it, account, onClick = {}, onToggleDone = {}) }
                }
            }
            Dock(MainTab.BOARDS, onSelect = {}, onAdd = {}, addLabel = "Karte hinzufügen", modifier = Modifier.align(Alignment.BottomCenter))
        }
    }

    @Composable
    private fun Today() {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ScreenTitle("Heute", Modifier.padding(horizontal = 4.dp, vertical = 8.dp), subtitle = "Mittwoch, 2. Dezember")
                Text(
                    "2 Karten brauchen deine Aufmerksamkeit",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                SectionHeader("Überfällig", Modifier.padding(horizontal = 4.dp), count = 1, color = Tone.danger)
                CardItem(SampleData.cards()[1], account, onClick = {}, onToggleDone = {}, style = CardStyle(coverImages = false),
                    context = { BoardContext("Haus & Garten", 0xFF6EA68F) })
                SectionHeader("Morgen", Modifier.padding(horizontal = 4.dp), count = 1)
                CardItem(SampleData.cards()[0], account, onClick = {}, onToggleDone = {}, style = CardStyle(coverImages = false),
                    context = { BoardContext("Haushalt", 0xFF3794AC) })
            }
            Dock(MainTab.TODAY, onSelect = {}, onAdd = {}, addLabel = "Karte hinzufügen", modifier = Modifier.align(Alignment.BottomCenter))
        }
    }

    @Composable
    private fun BoardContext(title: String, color: Long) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorDot(Color(color.toInt()), size = 8.dp)
            Spacer(Modifier.width(6.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    @Composable
    private fun Sheet() {
        Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))) {
            Spacer(Modifier.weight(1f))
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.padding(top = 24.dp, bottom = 24.dp)) {
                    SheetTitle("Neuen Fernseher kaufen", "Offen")
                    SectionHeader("Verschieben nach", Modifier.padding(horizontal = 24.dp))
                    Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectChip("In Arbeit", selected = false, onClick = {})
                        SelectChip("Erledigt", selected = false, onClick = {})
                    }
                    Spacer(Modifier.height(8.dp))
                    ActionRow(R.drawable.sym_drive_file_move, "In anderes Board verschieben …", onClick = {})
                    ActionRow(R.drawable.sym_check_circle, "Als erledigt markieren", onClick = {})
                    ActionRow(R.drawable.sym_person_add, "Karte mir zuweisen", onClick = {})
                    ActionRow(R.drawable.sym_link, "Link teilen", onClick = {})
                    ActionRow(R.drawable.sym_archive, "Karte archivieren", onClick = {})
                    ActionRow(R.drawable.sym_delete, "Karte löschen", onClick = {}, tint = Tone.danger, textColor = Tone.danger)
                }
            }
        }
    }
}

object SampleData {

    private fun label(title: String, color: Long) = Label().apply {
        this.title = title
        this.color = color.toInt()
    }

    private fun user(uid: String, name: String) = User(uid, uid, name)

    private fun card(
        title: String,
        description: String? = null,
        due: Instant? = null,
        done: Instant? = null,
        labels: List<Label> = emptyList(),
        users: List<User> = emptyList(),
        comments: Int = 0,
        color: Int? = null,
    ) = FullCard().apply {
        card = Card().apply {
            this.title = title
            this.description = description
            this.dueDate = due
            this.done = done
            this.color = color
        }
        this.labels = labels
        this.assignedUsers = users
        this.commentIDs = (1..comments).map { it.toLong() }
        this.attachments = emptyList()
    }

    fun cards(): List<FullCard> {
        val now = Instant.now()
        return listOf(
            card(
                "Neuen Fernseher kaufen",
                description = "- [x] Modelle vergleichen\n- [ ] Entscheiden\n- [ ] Bestellen",
                due = now.plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.DAYS),
                labels = listOf(label("Prüfen", 0xFF2D73BE), label("Haushalt", 0xFFDDCB55)),
                users = listOf(user("jan", "Jan Becker"), user("anna", "Anna Schmidt")),
                comments = 2,
            ),
            card(
                "Dach reparieren lassen",
                due = now.minus(2, ChronoUnit.DAYS),
                labels = listOf(label("Haus", 0xFF4B4B4B), label("Später", 0xFF6EA68F)),
                color = 0xFFB6469D.toInt(),
            ),
            card("Steuererklärung abgeben", done = now.minus(1, ChronoUnit.HOURS), users = listOf(user("jan", "Jan Becker"))),
            card("Hausaufgaben"),
        )
    }
}
