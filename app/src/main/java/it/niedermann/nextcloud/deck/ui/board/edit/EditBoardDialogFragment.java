package it.niedermann.nextcloud.deck.ui.board.edit;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import it.niedermann.nextcloud.deck.DeckLog;
import it.niedermann.nextcloud.deck.R;
import it.niedermann.nextcloud.deck.databinding.DialogTextColorInputBinding;
import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.model.full.FullBoard;
import it.niedermann.nextcloud.deck.ui.theme.ThemeUtils;
import it.niedermann.nextcloud.deck.ui.theme.Themed;
import it.niedermann.nextcloud.deck.util.KeyboardUtils;
import it.niedermann.nextcloud.deck.util.OnTextChangedWatcher;

public class EditBoardDialogFragment extends DialogFragment implements Themed {

    private DialogTextColorInputBinding binding;

    private static final String KEY_ACCOUNT = "account";
    private static final String KEY_BOARD_ID = "board_id";
    private static final String STATE_SELECTED_COLOR = "selected_color";

    private EditBoardListener editBoardListener;

    private Account account;

    private FullBoard fullBoard = null;

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof EditBoardListener) {
            this.editBoardListener = (EditBoardListener) context;
        } else {
            throw new ClassCastException("Caller must implement " + EditBoardListener.class.getCanonicalName());
        }

        final var args = getArguments();

        if (args == null || !args.containsKey(KEY_ACCOUNT)) {
            throw new IllegalArgumentException(KEY_ACCOUNT + " must be provided");
        }

        this.account = (Account) args.getSerializable(KEY_ACCOUNT);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = DialogTextColorInputBinding.inflate(requireActivity().getLayoutInflater());

        final var builder = new MaterialAlertDialogBuilder(requireContext())
                .setView(binding.getRoot())
                .setNeutralButton(android.R.string.cancel, null);
        final var viewModel = new ViewModelProvider(requireActivity()).get(EditBoardViewModel.class);

        final var args = getArguments();

        if (args == null || (!args.containsKey(KEY_BOARD_ID) && !args.containsKey(KEY_ACCOUNT))) {
            throw new IllegalArgumentException("Bundle must at least contain " + KEY_ACCOUNT + " or " + KEY_BOARD_ID);
        }

        // The color chooser does not save its state itself, the title input is restored by the dialog
        @Nullable final Integer restoredColor = savedInstanceState != null && savedInstanceState.containsKey(STATE_SELECTED_COLOR)
                ? savedInstanceState.getInt(STATE_SELECTED_COLOR)
                : null;

        if (args.containsKey(KEY_BOARD_ID)) {
            final long boardId = args.getLong(KEY_BOARD_ID);
            builder.setTitle(R.string.edit_board);
            builder.setPositiveButton(R.string.simple_save, (dialog, which) -> {
                if (this.fullBoard == null) {
                    DeckLog.warn("Can not save board because it has not been loaded yet.");
                    return;
                }
                this.fullBoard.board.setColor(binding.colorChooser.getSelectedColor());
                this.fullBoard.board.setTitle(binding.input.getText().toString());
                this.editBoardListener.onUpdateBoard(fullBoard);
            });

            viewModel.getFullBoardById(account.getId(), boardId).observe(this, fullBoard -> {
                if (fullBoard.board != null) {
                    final boolean firstValue = this.fullBoard == null;
                    this.fullBoard = fullBoard;
                    applyTheme(fullBoard.getBoard().getColor());

                    // Fill the inputs only once. Later values (e. g. after a synchronization changed the board's lists
                    // or labels) and a recreation of the dialog (e. g. rotation) must not overwrite the user's input.
                    if (firstValue) {
                        if (savedInstanceState == null) {
                            final String title = this.fullBoard.getBoard().getTitle();
                            binding.input.setText(title);
                            binding.input.setSelection(title.length());
                        }
                        binding.colorChooser.selectColor(restoredColor == null ? this.fullBoard.getBoard().getColor() : restoredColor);
                    }
                }
            });
        } else {
            builder.setTitle(R.string.add_board);
            builder.setPositiveButton(R.string.simple_add, (dialog, which) -> editBoardListener.onCreateBoard(account, binding.input.getText().toString(), binding.colorChooser.getSelectedColor()));
            binding.colorChooser.selectColor(restoredColor == null ? ContextCompat.getColor(requireContext(), R.color.board_default_color) : restoredColor);

            viewModel.getAccountColor(account.getId()).observe(this, this::applyTheme);
        }

        final var dialog = builder.create();

        dialog.setOnShowListener(d -> {
            final boolean inputIsValid = inputIsValid(binding.input.getText());
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(inputIsValid);
        });

        binding.input.addTextChangedListener(new OnTextChangedWatcher(s -> {
            final boolean inputIsValid = inputIsValid(binding.input.getText());
            if (inputIsValid) {
                binding.inputWrapper.setError(null);
            }
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(inputIsValid);
        }));

        return dialog;
    }

    private static boolean inputIsValid(@Nullable CharSequence input) {
        return input != null && !input.toString().trim().isEmpty();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        KeyboardUtils.showKeyboardForEditText(binding.input);
        return super.onCreateView(inflater, container, savedInstanceState);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        final var args = getArguments();
        final boolean colorSelected = fullBoard != null || (args != null && !args.containsKey(KEY_BOARD_ID));
        if (binding != null && colorSelected) {
            outState.putInt(STATE_SELECTED_COLOR, binding.colorChooser.getSelectedColor());
        }
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        editBoardListener.onDismiss(dialog);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        this.binding = null;
    }

    @Override
    public void applyTheme(int color) {
        final var utils = ThemeUtils.of(color, requireContext());

        utils.material.colorTextInputLayout(binding.inputWrapper);
    }

    public static DialogFragment newInstance(@NonNull Account account, long boardId) {
        final DialogFragment dialog = new EditBoardDialogFragment();

        final var args = new Bundle();
        args.putSerializable(KEY_ACCOUNT, account);
        args.putLong(KEY_BOARD_ID, boardId);
        dialog.setArguments(args);

        return dialog;
    }

    public static DialogFragment newInstance(@NonNull Account account) {
        final DialogFragment dialog = new EditBoardDialogFragment();

        final var args = new Bundle();
        args.putSerializable(KEY_ACCOUNT, account);
        dialog.setArguments(args);

        return dialog;
    }
}