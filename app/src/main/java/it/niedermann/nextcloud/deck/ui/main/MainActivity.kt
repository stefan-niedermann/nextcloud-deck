package it.niedermann.nextcloud.deck.ui.main

import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.AnyThread
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nextcloud.android.sso.api.EmptyResponse
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppAccountNotFoundException
import com.nextcloud.android.sso.exceptions.NextcloudHttpRequestFailedException
import it.niedermann.nextcloud.deck.DeckLog
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.exceptions.OfflineException
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.model.Board
import it.niedermann.nextcloud.deck.model.full.FullBoard
import it.niedermann.nextcloud.deck.model.full.FullCard
import it.niedermann.nextcloud.deck.model.full.FullStack
import it.niedermann.nextcloud.deck.model.ocs.Capabilities
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback
import it.niedermann.nextcloud.deck.remote.api.ResponseCallback
import it.niedermann.nextcloud.deck.repository.SyncRepository
import it.niedermann.nextcloud.deck.ui.ImportAccountActivity
import it.niedermann.nextcloud.deck.ui.about.AboutActivity
import it.niedermann.nextcloud.deck.ui.accountswitcher.AccountViewModel
import it.niedermann.nextcloud.deck.ui.archivedboards.ArchivedBoardsActivity
import it.niedermann.nextcloud.deck.ui.board.ArchiveBoardListener
import it.niedermann.nextcloud.deck.ui.board.DeleteBoardDialogFragment
import it.niedermann.nextcloud.deck.ui.board.DeleteBoardListener
import it.niedermann.nextcloud.deck.ui.board.ShareBoardLinkListener
import it.niedermann.nextcloud.deck.ui.board.accesscontrol.AccessControlDialogFragment
import it.niedermann.nextcloud.deck.ui.board.edit.EditBoardDialogFragment
import it.niedermann.nextcloud.deck.ui.board.edit.EditBoardListener
import it.niedermann.nextcloud.deck.ui.board.managelabels.ManageLabelsDialogFragment
import it.niedermann.nextcloud.deck.ui.card.EditActivity
import it.niedermann.nextcloud.deck.ui.card.NewCardViewModel
import it.niedermann.nextcloud.deck.ui.card.SelectCardListener
import it.niedermann.nextcloud.deck.ui.exception.ExceptionDialogFragment
import it.niedermann.nextcloud.deck.ui.exception.ExceptionHandler
import it.niedermann.nextcloud.deck.ui.compose.theme.DeckTheme
import it.niedermann.nextcloud.deck.ui.filter.FilterViewModel
import it.niedermann.nextcloud.deck.ui.manageaccounts.ManageAccountsActivity
import it.niedermann.nextcloud.deck.ui.movecard.MoveCardDialogFragment
import it.niedermann.nextcloud.deck.ui.movecard.MoveCardListener
import it.niedermann.nextcloud.deck.ui.settings.PreferencesViewModel
import it.niedermann.nextcloud.deck.ui.settings.SettingsActivity
import it.niedermann.nextcloud.deck.ui.stack.DeleteStackDialogFragment
import it.niedermann.nextcloud.deck.ui.stack.DeleteStackListener
import it.niedermann.nextcloud.deck.ui.stack.EditStackDialogFragment
import it.niedermann.nextcloud.deck.ui.stack.EditStackListener
import it.niedermann.nextcloud.deck.ui.upcomingcards.UpcomingCardsViewModel
import it.niedermann.nextcloud.deck.ui.viewmodel.SyncViewModel
import it.niedermann.nextcloud.deck.util.CardUtil
import it.niedermann.nextcloud.deck.util.CustomAppGlideModule
import it.niedermann.nextcloud.deck.util.MimeTypeUtil
import kotlinx.coroutines.launch
import okhttp3.Headers
import java.net.HttpURLConnection
import java.time.Instant

/**
 * Entry point of the app. The user interface is built with Jetpack Compose ([MainScreen]), this activity provides the
 * actions of the screens and implements the listeners of the dialogs, which are still classic fragments.
 *
 * Subclasses which implement [SelectCardListener] show the boards only to let the user pick a card.
 */
open class MainActivity : AppCompatActivity(),
    DeleteStackListener,
    EditStackListener,
    DeleteBoardListener,
    EditBoardListener,
    ArchiveBoardListener,
    ShareBoardLinkListener,
    MoveCardListener {

    protected lateinit var mainViewModel: MainViewModel
    lateinit var filterViewModel: FilterViewModel
        private set
    lateinit var accountViewModel: AccountViewModel
        private set
    lateinit var preferencesViewModel: PreferencesViewModel
        private set

    val snackbarHostState = SnackbarHostState()

    /** Set while a manual synchronization (pull to refresh) is running */
    val refreshing = mutableStateOf(false)

    /** The current account could not be found in the Nextcloud Files app */
    val accountBroken = mutableStateOf(false)

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var appliedAccountId: Long? = null

    private val importAccountLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) {
            finish()
        }
    }

    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            ActivityCompat.recreate(this)
        }
    }

    /** Title shown instead of the board title when a card should be picked, see [SelectCardListener] */
    open val selectionTitle: String? get() = null

    /** Optional second line in selection mode, e. g. the shared text */
    open val selectionSubtitle: String? get() = null

    val isSelectionMode: Boolean get() = this is SelectCardListener

    /**
     * Changes single cards with the account the card belongs to: the overview of upcoming cards shows cards of all
     * accounts, not only of the current one.
     */
    private val cards: UpcomingCardsViewModel by lazy { ViewModelProvider(this)[UpcomingCardsViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        Thread.setDefaultUncaughtExceptionHandler(ExceptionHandler(this))

        // Status and navigation bar icons follow the theme of the app, which can differ from the system's
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val barStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)

        mainViewModel = ViewModelProvider(this)[MainViewModel::class.java]
        preferencesViewModel = ViewModelProvider(this)[PreferencesViewModel::class.java]
        filterViewModel = ViewModelProvider(this)[FilterViewModel::class.java]
        accountViewModel = ViewModelProvider(this)[AccountViewModel::class.java]

        val restoreAccountId = preferencesViewModel.restoreAccount
        if (restoreAccountId != -1L) {
            preferencesViewModel.clearRestoreAccount()
            importAccountLauncher.launch(
                ImportAccountActivity.createIntent(this).putExtra(ImportAccountActivity.EXTRA_RESTORE_ACCOUNT_ID, restoreAccountId)
            )
        }

        mainViewModel.hasAccounts().observe(this) { hasAccounts ->
            if (hasAccounts == false) {
                importAccountLauncher.launch(ImportAccountActivity.createIntent(this))
            }
        }
        mainViewModel.`getCurrentAccountIfAvailable$`().observe(this) { account -> account?.let(::applyAccount) }

        setContent {
            DeckTheme(dark = dark) {
                MainScreen(this, mainViewModel)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterAutoSyncOnNetworkAvailable()
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Account and synchronization
    // -----------------------------------------------------------------------------------------------------------------

    private fun applyAccount(account: Account) {
        DeckLog.verbose("= Apply Account", account)
        try {
            mainViewModel.recreateSyncManager(account)
            accountBroken.value = false
        } catch (e: NextcloudFilesAppAccountNotFoundException) {
            accountBroken.value = true
            showExceptionDialog(e, account)
            return
        }
        if (appliedAccountId != account.id) {
            appliedAccountId = account.id
            registerAutoSyncOnNetworkAvailable(account)
        }
        if (account.isMaintenanceEnabled) {
            refreshCapabilities(account, null)
        }
    }

    /**
     * Manual synchronization, triggered by pulling the list down.
     */
    fun refresh(account: Account) {
        DeckLog.info("Triggered manual refresh")
        refreshing.value = true
        CustomAppGlideModule.clearCache(this)
        refreshCapabilities(account) {
            mainViewModel.synchronize(account, object : IResponseCallback<Boolean> {
                override fun onResponse(response: Boolean?, headers: Headers?) {
                    runOnUiThread { refreshing.value = false }
                }

                override fun onError(throwable: Throwable) {
                    super.onError(throwable)
                    runOnUiThread { refreshing.value = false }
                    showSyncFailed(account, throwable)
                }
            })
        }
    }

    private fun refreshCapabilities(account: Account, runAfter: Runnable?) {
        mainViewModel.refreshCapabilities(object : ResponseCallback<Capabilities>(account) {
            override fun onResponse(response: Capabilities, headers: Headers?) {
                if (!response.isMaintenanceEnabled && account.serverDeckVersionAsObject.isSupported && !response.deckVersion.isSupported) {
                    // All edit elements must be disabled now, which the recreated activity takes care of
                    runOnUiThread { ActivityCompat.recreate(this@MainActivity) }
                }
                runAfter?.run()
            }

            override fun onError(throwable: Throwable) {
                if (throwable !is OfflineException) {
                    super.onError(throwable)
                    showExceptionDialog(throwable, account)
                }
                runAfter?.run()
            }
        })
    }

    private fun registerAutoSyncOnNetworkAvailable(account: Account) {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        unregisterAutoSyncOnNetworkAvailable()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                DeckLog.log("Got Network connection")
                mainViewModel.synchronize(account, object : IResponseCallback<Boolean> {
                    override fun onResponse(response: Boolean?, headers: Headers?) {
                        DeckLog.log("Auto-Sync after connection available successful")
                    }

                    override fun onError(throwable: Throwable) {
                        super.onError(throwable)
                        // Offline (e. g. "sync only on Wi-Fi") and unreachable servers are expected here
                        if (throwable !is OfflineException && throwable !is com.nextcloud.android.sso.exceptions.UnknownErrorException) {
                            showSyncFailed(account, throwable)
                        }
                    }
                })
            }
        }
        connectivityManager.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
        networkCallback = callback
    }

    private fun unregisterAutoSyncOnNetworkAvailable() {
        val callback = networkCallback ?: return
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        try {
            connectivityManager?.unregisterNetworkCallback(callback)
        } catch (e: IllegalArgumentException) {
            DeckLog.warn("NetworkCallback has already been unregistered:", e.message)
        }
        networkCallback = null
    }

    @AnyThread
    private fun showSyncFailed(account: Account, throwable: Throwable) {
        // Maintenance mode is shown permanently in the header instead
        if (throwable is NextcloudHttpRequestFailedException && throwable.statusCode == HttpURLConnection.HTTP_UNAVAILABLE) {
            return
        }
        showMessage(R.string.synchronization_failed, R.string.simple_more) { showExceptionDialog(throwable, account) }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Messages and dialogs
    // -----------------------------------------------------------------------------------------------------------------

    @AnyThread
    fun showMessage(@StringRes message: Int, @StringRes action: Int? = null, onAction: () -> Unit = {}) =
        showMessage(getString(message), action?.let(::getString), onAction)

    /** Card titles can be up to 255 characters long, too long to quote them in a message */
    private fun shorten(title: String?): String = title.orEmpty().let { if (it.length > 60) it.take(59).trimEnd() + "…" else it }

    @AnyThread
    fun showMessage(message: String, action: String? = null, onAction: () -> Unit = {}) {
        runOnUiThread {
            lifecycleScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(message, action, duration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) {
                    onAction()
                }
            }
        }
    }

    @AnyThread
    fun showExceptionDialog(throwable: Throwable, account: Account?) {
        runOnUiThread {
            if (!isDestroyed && !supportFragmentManager.isStateSaved) {
                ExceptionDialogFragment.newInstance(throwable, account).show(supportFragmentManager, ExceptionDialogFragment::class.java.simpleName)
            }
        }
    }

    @AnyThread
    fun showExceptionDialog(throwable: Throwable, accountId: Long) {
        mainViewModel.getAccount(accountId).thenAccept { account -> showExceptionDialog(throwable, account) }
    }

    private fun <T> errorCallback(accountId: Long, onSuccess: (T) -> Unit = {}) = object : IResponseCallback<T> {
        override fun onResponse(response: T, headers: Headers?) = onSuccess(response)

        override fun onError(throwable: Throwable) {
            if (SyncRepository.isNoOnVoidError(throwable)) {
                super.onError(throwable)
                showExceptionDialog(throwable, accountId)
            }
        }
    }

    private fun showDialog(dialog: androidx.fragment.app.DialogFragment) {
        if (!supportFragmentManager.isStateSaved) {
            dialog.show(supportFragmentManager, dialog.javaClass.simpleName)
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Navigation
    // -----------------------------------------------------------------------------------------------------------------

    fun openCard(account: Account, boardLocalId: Long, fullCard: FullCard) {
        val selectCardListener = this as? SelectCardListener
        if (selectCardListener != null) {
            selectCardListener.onCardSelected(fullCard, boardLocalId)
        } else {
            startActivity(EditActivity.createEditCardIntent(this, account, boardLocalId, fullCard.localId))
        }
    }

    fun openSettings(account: Account) = settingsLauncher.launch(SettingsActivity.createIntent(this, account))
    fun openAbout(account: Account) = startActivity(AboutActivity.createIntent(this, account))
    fun openArchivedBoards(account: Account) = startActivity(ArchivedBoardsActivity.createIntent(this, account))
    fun openManageAccounts() = startActivity(ManageAccountsActivity.createIntent(this))
    fun addAccount() = importAccountLauncher.launch(ImportAccountActivity.createIntent(this))

    fun switchAccount(account: Account) {
        filterViewModel.clearFilterInformation(true)
        accountViewModel.saveCurrentAccount(account)
    }

    fun selectBoard(account: Account, boardLocalId: Long) = mainViewModel.saveCurrentBoardId(account.id, boardLocalId)

    fun selectStack(account: Account, boardLocalId: Long, stackLocalId: Long) =
        mainViewModel.saveCurrentStackId(account.id, boardLocalId, stackLocalId)

    fun shareDebugLogs() {
        try {
            DeckLog.shareLogAsFile(this)
        } catch (e: Exception) {
            showExceptionDialog(e, null as Account?)
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Boards
    // -----------------------------------------------------------------------------------------------------------------

    fun addBoard(account: Account) = showDialog(EditBoardDialogFragment.newInstance(account))
    fun editBoard(account: Account, board: FullBoard) = showDialog(EditBoardDialogFragment.newInstance(account, board.localId))
    fun manageLabels(account: Account, board: FullBoard) = showDialog(ManageLabelsDialogFragment.newInstance(account, board.localId))
    fun shareBoard(account: Account, board: FullBoard) = showDialog(AccessControlDialogFragment.newInstance(account, board.localId))
    fun deleteBoard(board: FullBoard) = showDialog(DeleteBoardDialogFragment.newInstance(board.board))

    override fun onCreateBoard(account: Account, title: String, color: Int) {
        val board = Board(title, color).apply {
            isPermissionEdit = true
            isPermissionManage = true
        }
        mainViewModel.createBoard(account, board, object : IResponseCallback<FullBoard> {
            override fun onResponse(response: FullBoard?, headers: Headers?) {
                if (response == null) return
                runOnUiThread {
                    mainViewModel.saveCurrentBoardId(response.accountId, response.localId)
                    // A board without lists is useless: offer to create the first one right away
                    showDialog(EditStackDialogFragment.newInstance(response.accountId, response.localId))
                }
            }

            override fun onError(throwable: Throwable) {
                super.onError(throwable)
                showMessage(R.string.synchronization_failed, R.string.simple_more) { showExceptionDialog(throwable, account) }
            }
        })
    }

    override fun onUpdateBoard(fullBoard: FullBoard) =
        mainViewModel.updateBoard(fullBoard, errorCallback(fullBoard.accountId))

    override fun onArchive(board: Board) =
        mainViewModel.archiveBoard(board, errorCallback(board.accountId))

    override fun onBoardDeleted(board: Board) =
        mainViewModel.deleteBoard(board, errorCallback<EmptyResponse>(board.accountId))

    override fun onClone(account: Account, board: Board) {
        val checked = booleanArrayOf(false)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.clone_board)
            .setMultiChoiceItems(arrayOf(getString(R.string.clone_cards)), checked) { _, _, isChecked -> checked[0] = isChecked }
            .setPositiveButton(R.string.simple_clone) { _, _ ->
                showMessage(getString(R.string.cloning_board, board.title))
                mainViewModel.cloneBoard(board.accountId, board.localId, board.accountId, board.color, checked[0], object : IResponseCallback<FullBoard> {
                    override fun onResponse(response: FullBoard, headers: Headers?) {
                        runOnUiThread {
                            mainViewModel.saveCurrentBoardId(response.accountId, response.localId)
                            showMessage(getString(R.string.successfully_cloned_board, response.board.title), getString(R.string.edit)) {
                                showDialog(EditBoardDialogFragment.newInstance(account, response.localId))
                            }
                        }
                    }

                    override fun onError(throwable: Throwable) {
                        super.onError(throwable)
                        showExceptionDialog(throwable, board.accountId)
                    }
                })
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    override fun onShareBoardLink(board: Board) {
        mainViewModel.getAccountFuture(board.accountId).thenAcceptAsync({ account ->
            val shareLinkRes = account.serverDeckVersionAsObject.shareBoardLinkResource
            share(board.title, account.url + getString(shareLinkRes, board.id))
        }, ContextCompat.getMainExecutor(this))
    }

    // -----------------------------------------------------------------------------------------------------------------
    // Lists
    // -----------------------------------------------------------------------------------------------------------------

    fun addList(account: Account, board: FullBoard) = showDialog(EditStackDialogFragment.newInstance(account.id, board.localId))

    fun renameList(stackLocalId: Long, title: String) = showDialog(EditStackDialogFragment.newInstance(stackLocalId, title))

    fun moveList(account: Account, board: FullBoard, stackLocalId: Long, toRight: Boolean) =
        mainViewModel.reorderStack(account.id, board.localId, stackLocalId, toRight)

    fun deleteList(account: Account, board: FullBoard, stackLocalId: Long) {
        mainViewModel.countCardsInStack(account.id, stackLocalId, object : IResponseCallback<Int> {
            override fun onResponse(numberOfCards: Int?, headers: Headers?) {
                runOnUiThread {
                    if (numberOfCards != null && numberOfCards > 0) {
                        showDialog(DeleteStackDialogFragment.newInstance(account.id, board.localId, stackLocalId, numberOfCards))
                    } else {
                        onDeleteStack(account.id, board.localId, stackLocalId)
                    }
                }
            }
        })
    }

    fun archiveCardsInList(account: Account, stackLocalId: Long, stackTitle: String) {
        val filter = filterViewModel.filterInformation.value
        val filtered = it.niedermann.nextcloud.deck.model.internal.FilterInformation.hasActiveFilter(filter)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.archive_cards)
            .setMessage(getString(if (filtered) R.string.do_you_want_to_archive_all_cards_of_the_filtered_list else R.string.do_you_want_to_archive_all_cards_of_the_list, stackTitle))
            .setPositiveButton(R.string.simple_archive) { _, _ ->
                mainViewModel.archiveCardsInStack(
                    account.id, stackLocalId, filter ?: it.niedermann.nextcloud.deck.model.internal.FilterInformation(),
                    errorCallback<EmptyResponse>(account.id)
                )
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    override fun onCreateStack(accountId: Long, boardId: Long, title: String) {
        mainViewModel.createStack(accountId, boardId, title, object : IResponseCallback<FullStack> {
            override fun onResponse(response: FullStack, headers: Headers?) {
                mainViewModel.saveCurrentStackId(response.entity.accountId, response.entity.boardId, response.entity.localId)
            }

            override fun onError(throwable: Throwable) {
                super.onError(throwable)
                showMessage(throwable.localizedMessage ?: getString(R.string.synchronization_failed), getString(R.string.simple_more)) {
                    showExceptionDialog(throwable, accountId)
                }
            }
        })
    }

    override fun onUpdateStack(stackId: Long, title: String) =
        mainViewModel.updateStackTitle(stackId, title, object : IResponseCallback<FullStack> {
            override fun onResponse(response: FullStack?, headers: Headers?) = Unit

            override fun onError(throwable: Throwable) {
                super.onError(throwable)
                showExceptionDialog(throwable, null as Account?)
            }
        })

    override fun onDeleteStack(accountId: Long, boardId: Long, stackId: Long) =
        mainViewModel.deleteStack(accountId, boardId, stackId, errorCallback<EmptyResponse>(accountId))

    override fun onDismiss(dialog: DialogInterface?) = Unit

    // -----------------------------------------------------------------------------------------------------------------
    // Cards
    // -----------------------------------------------------------------------------------------------------------------

    fun createCard(account: Account, boardLocalId: Long, stackLocalId: Long, title: String, dueDate: Instant?, assignToMe: Boolean, openAfterwards: Boolean) {
        val viewModel = SyncViewModel.Provider(this, application, account).get(NewCardViewModel::class.java)
        viewModel.createFullCard(account.id, boardLocalId, stackLocalId, title, dueDate, assignToMe).whenCompleteAsync({ fullCard, throwable ->
            when {
                throwable is OfflineException -> showMessage(throwable.reason.message)
                throwable != null -> showMessage(R.string.synchronization_failed, R.string.simple_more) { showExceptionDialog(throwable, account) }
                fullCard != null && openAfterwards -> openCard(account, boardLocalId, fullCard)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    fun toggleDone(fullCard: FullCard) {
        val card = fullCard.card
        val wasDone = card.done != null
        card.done = if (wasDone) null else Instant.now()
        cards.updateCard(fullCard, errorCallback(fullCard.accountId))
        if (!wasDone) {
            showMessage(getString(R.string.card_marked_as_done, shorten(card.title)), getString(R.string.simple_undo)) { toggleDone(fullCard) }
        }
    }

    fun archiveCard(fullCard: FullCard) {
        cards.archiveCard(fullCard, errorCallback<FullCard>(fullCard.accountId) { archived ->
            showMessage(getString(R.string.card_archived, shorten(fullCard.card.title)), getString(R.string.simple_undo)) {
                cards.dearchiveCard(archived, errorCallback(fullCard.accountId))
            }
        })
    }

    fun deleteCard(fullCard: FullCard) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.delete_something, fullCard.card.title))
            .setMessage(R.string.delete_card_message)
            .setPositiveButton(R.string.simple_delete) { _, _ ->
                cards.deleteCard(fullCard.card, errorCallback<EmptyResponse>(fullCard.accountId))
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    fun assignToMe(account: Account, fullCard: FullCard) = try {
        cards.assignUser(account, fullCard.card)
    } catch (e: NextcloudFilesAppAccountNotFoundException) {
        showExceptionDialog(e, account)
    }

    fun unassignFromMe(account: Account, fullCard: FullCard) = try {
        cards.unassignUser(account, fullCard.card)
    } catch (e: NextcloudFilesAppAccountNotFoundException) {
        showExceptionDialog(e, account)
    }

    fun reorderCard(fullCard: FullCard, stackLocalId: Long, position: Int) = mainViewModel.reorder(fullCard, stackLocalId, position)

    fun moveCardToStack(account: Account, boardLocalId: Long, fullCard: FullCard, stackLocalId: Long) =
        move(account.id, fullCard.localId, account.id, boardLocalId, stackLocalId)

    fun moveCardToOtherBoard(boardLocalId: Long, fullCard: FullCard) = showDialog(
        MoveCardDialogFragment.newInstance(fullCard.accountId, boardLocalId, fullCard.card.title, fullCard.localId, CardUtil.cardHasCommentsOrAttachments(fullCard))
    )

    override fun move(originAccountId: Long, originCardLocalId: Long, targetAccountId: Long, targetBoardLocalId: Long, targetStackLocalId: Long) =
        cards.moveCard(originAccountId, originCardLocalId, targetAccountId, targetBoardLocalId, targetStackLocalId, errorCallback<EmptyResponse>(originAccountId))

    fun shareCardLink(account: Account, boardRemoteId: Long, fullCard: FullCard) {
        val shareLinkRes = account.serverDeckVersionAsObject.shareLinkResource
        share(fullCard.card.title, account.url + getString(shareLinkRes, boardRemoteId, fullCard.card.id))
    }

    fun shareCardContent(fullCard: FullCard) = share(fullCard.card.title, CardUtil.getCardContentAsString(this, fullCard))

    private fun share(title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND)
            .setType(MimeTypeUtil.TEXT_PLAIN)
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .putExtra(Intent.EXTRA_TITLE, title)
            .putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(intent, title))
    }
}
