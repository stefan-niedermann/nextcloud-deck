package it.niedermann.nextcloud.deck.ui.card.details

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import it.niedermann.nextcloud.deck.DeckLog
import it.niedermann.nextcloud.deck.R
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.ui.card.EditActivity
import it.niedermann.nextcloud.deck.ui.card.EditCardViewModel
import it.niedermann.nextcloud.deck.ui.compose.theme.DeckTheme
import it.niedermann.nextcloud.deck.ui.main.ContentWidth

/**
 * The "Details" tab of a card, see [CardDetailsScreen].
 */
class CardDetailsFragment : Fragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val viewModel = ViewModelProvider(requireActivity())[EditCardViewModel::class.java]

        // This might be a zombie fragment with an empty EditCardViewModel after Android killed the activity (but not the
        // fragment instance), see https://github.com/stefan-niedermann/nextcloud-deck/issues/478
        if (viewModel.fullCard == null) {
            DeckLog.logError(IllegalStateException("Cannot populate " + CardDetailsFragment::class.java.simpleName + " because viewModel.getFullCard() is null"))
            val activity = requireActivity()
            if (activity is EditActivity) {
                Toast.makeText(activity, R.string.error_edit_activity_killed_by_android, Toast.LENGTH_LONG).show()
                activity.directFinish()
            } else {
                activity.finish()
            }
            return View(requireContext())
        }

        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                DeckTheme {
                    // The pager of the activity already keeps clear of the system bars
                    ContentWidth(applyInsets = false) { CardDetailsScreen(viewModel, childFragmentManager) }
                }
            }
        }
    }

    companion object {
        private const val KEY_ACCOUNT = "account"

        @JvmStatic
        fun newInstance(account: Account): Fragment = CardDetailsFragment().apply {
            arguments = Bundle().apply { putSerializable(KEY_ACCOUNT, account) }
        }
    }
}
