package it.niedermann.nextcloud.deck.ui.theme;

import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import it.niedermann.android.reactivelivedata.ReactiveLiveData;
import it.niedermann.nextcloud.deck.repository.BaseRepository;

public abstract class ThemedDialogFragment extends DialogFragment implements Themed {

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Registered once per instance: an observer added in onStart() would be added again every time the dialog
        // comes back from the background. The observer only receives values once the fragment is started, so the
        // dialog's views do already exist when applyTheme gets called.
        final var baseRepository = new BaseRepository(requireContext());

        new ReactiveLiveData<>(baseRepository.getCurrentAccountId$())
                .combineWith(baseRepository::getCurrentBoardId$)
                .flatMap(ids -> baseRepository.getBoardColor$(ids.first, ids.second))
                .observe(this, this::applyTheme);
    }
}
