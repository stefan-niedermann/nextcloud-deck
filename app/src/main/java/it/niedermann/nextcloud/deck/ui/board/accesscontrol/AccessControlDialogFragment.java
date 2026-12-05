package it.niedermann.nextcloud.deck.ui.board.accesscontrol;

import static it.niedermann.nextcloud.deck.ui.board.accesscontrol.AccessControlAdapter.HEADER_ITEM_LOCAL_ID;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemClickListener;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.LiveData;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.nextcloud.android.sso.api.EmptyResponse;
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppAccountNotFoundException;

import java.util.ArrayList;
import java.util.List;

import it.niedermann.nextcloud.deck.DeckLog;
import it.niedermann.nextcloud.deck.R;
import it.niedermann.nextcloud.deck.databinding.DialogBoardShareBinding;
import it.niedermann.nextcloud.deck.model.AccessControl;
import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.model.User;
import it.niedermann.nextcloud.deck.model.full.FullBoard;
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback;
import it.niedermann.nextcloud.deck.repository.SyncRepository;
import it.niedermann.nextcloud.deck.ui.card.UserAutoCompleteAdapter;
import it.niedermann.nextcloud.deck.ui.exception.ExceptionDialogFragment;
import it.niedermann.nextcloud.deck.ui.theme.ThemeUtils;
import it.niedermann.nextcloud.deck.ui.theme.ThemedSnackbar;
import it.niedermann.nextcloud.deck.ui.viewmodel.SyncViewModel;
import okhttp3.Headers;

public class AccessControlDialogFragment extends DialogFragment implements AccessControlChangedListener, OnItemClickListener {

    private AccessControlViewModel accessControlViewModel;
    private DialogBoardShareBinding binding;

    private static final String KEY_ACCOUNT = "account";
    private static final String KEY_BOARD_ID = "board_id";

    private Account account;
    private long boardId;
    private UserAutoCompleteAdapter userAutoCompleteAdapter;
    private AccessControlAdapter adapter;
    @Nullable
    private FullBoard fullBoard;
    @Nullable
    private LiveData<List<AccessControl>> accessControl$;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        final Bundle args = getArguments();

        if (args == null || !args.containsKey(KEY_ACCOUNT) || !args.containsKey(KEY_BOARD_ID)) {
            throw new IllegalArgumentException(KEY_ACCOUNT + " and " + KEY_BOARD_ID + " must be provided as arguments");
        }

        this.account = (Account) args.getSerializable(KEY_ACCOUNT);

        if (this.account == null) {
            throw new IllegalArgumentException(KEY_ACCOUNT + " must not be null");
        }

        this.boardId = args.getLong(KEY_BOARD_ID);

        if (this.boardId <= 0L) {
            throw new IllegalArgumentException(KEY_BOARD_ID + " must be a valid local id and not be less or equal 0");
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        accessControlViewModel = new SyncViewModel.Provider(requireActivity(), requireActivity().getApplication(), account).get(AccessControlViewModel.class);
        final var dialogBuilder = new MaterialAlertDialogBuilder(requireContext());

        binding = DialogBoardShareBinding.inflate(requireActivity().getLayoutInflater());

        adapter = new AccessControlAdapter(account, this, requireContext());
        binding.peopleList.setAdapter(adapter);

        // Created once: the proposals are queried reactively and therefore follow changes of the ACL. Recreating it on
        // every change would replace the adapter while the user is typing and leak the previous one.
        try {
            userAutoCompleteAdapter = new UserAutoCompleteAdapter(requireActivity(), account, boardId);
            binding.people.setAdapter(userAutoCompleteAdapter);
            binding.people.setOnItemClickListener(this);
        } catch (NextcloudFilesAppAccountNotFoundException e) {
            ExceptionDialogFragment.newInstance(e, account).show(getChildFragmentManager(), ExceptionDialogFragment.class.getSimpleName());
        }

        accessControlViewModel.getFullBoardById(account.getId(), boardId).observe(this, (FullBoard fullBoard) -> {
            if (fullBoard != null) {
                this.fullBoard = fullBoard;
                if (accessControl$ == null) {
                    // Observed only once: the board changes e. g. whenever the ACL changes, which would otherwise add
                    // one more observer on every change
                    accessControl$ = accessControlViewModel.getAccessControlByLocalBoardId(fullBoard.getAccountId(), fullBoard.getLocalId());
                    accessControl$.observe(this, this::renderAccessControl);
                } else {
                    // Owner or permissions might have changed
                    renderAccessControl(accessControl$.getValue());
                }
                applyTheme(fullBoard.getBoard().getColor());
            } else {
                // Happens when someone revokes his own access → board gets deleted locally → LiveData fires, but no board
                // see https://github.com/stefan-niedermann/nextcloud-deck/issues/410
                dismiss();
            }
        });

        return dialogBuilder
                .setTitle(R.string.share_board)
                .setView(binding.getRoot())
                .setPositiveButton(R.string.simple_close, null)
                .create();
    }

    private void renderAccessControl(@Nullable List<AccessControl> accessControlList) {
        if (accessControlList == null || fullBoard == null) {
            return;
        }
        final AccessControl ownerControl = new AccessControl();
        ownerControl.setLocalId(HEADER_ITEM_LOCAL_ID);
        ownerControl.setUser(fullBoard.getOwner());
        // Copy, because the list is the current value of the LiveData and might be rendered again
        final var items = new ArrayList<AccessControl>(accessControlList.size() + 1);
        items.add(ownerControl);
        items.addAll(accessControlList);
        adapter.update(items, fullBoard.getBoard().isPermissionManage());
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        this.binding = null;
    }

    @Override
    public void updateAccessControl(AccessControl accessControl) {
        accessControlViewModel.updateAccessControl(accessControl, new IResponseCallback<>() {
            @Override
            public void onResponse(AccessControl response, Headers headers) {
                DeckLog.info("Successfully updated", AccessControl.class.getSimpleName(), "for user", accessControl.getUser().getDisplayname());
            }

            @Override
            public void onError(Throwable throwable) {
                IResponseCallback.super.onError(throwable);
                showExceptionDialog(throwable);
            }
        });
    }

    @Override
    public void deleteAccessControl(AccessControl ac) {
        accessControlViewModel.deleteAccessControl(ac, new IResponseCallback<>() {
            @Override
            public void onResponse(EmptyResponse response, Headers headers) {
                DeckLog.info("Successfully deleted access control for user", ac.getUser().getDisplayname());
            }

            @Override
            public void onError(Throwable throwable) {
                if (SyncRepository.isNoOnVoidError(throwable)) {
                    IResponseCallback.super.onError(throwable);

                    // This dialog has no own view (getView() is null), so the snackbar is shown in the dialog's layout.
                    // The row has already been removed: show it again, the revocation did not succeed.
                    accessControlViewModel.getCurrentBoardColor(ac.getAccountId(), ac.getBoardId())
                            .thenAcceptAsync(color -> {
                                if (binding == null) {
                                    return;
                                }
                                if (accessControl$ != null) {
                                    renderAccessControl(accessControl$.getValue());
                                }
                                ThemedSnackbar.make(binding.getRoot(), binding.getRoot().getContext().getString(R.string.error_revoking_ac, ac.getUser().getDisplayname()), Snackbar.LENGTH_LONG, color)
                                        .setAction(R.string.simple_more, v -> showExceptionDialog(throwable))
                                        .show();
                            }, mainHandler::post);
                }
            }
        });
        adapter.remove(ac);
    }

    /**
     * Callbacks of the repository are invoked on worker threads, but the dialog must be shown on the UI thread and only
     * as long as this fragment is able to show it.
     */
    private void showExceptionDialog(@NonNull Throwable throwable) {
        mainHandler.post(() -> {
            if (isAdded() && !getChildFragmentManager().isStateSaved()) {
                ExceptionDialogFragment.newInstance(throwable, account).show(getChildFragmentManager(), ExceptionDialogFragment.class.getSimpleName());
            }
        });
    }

    @Override
    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
        final AccessControl ac = new AccessControl();
        final User user = userAutoCompleteAdapter.getItem(position);
        ac.setPermissionEdit(true);
        ac.setBoardId(boardId);
        ac.setType(user.getType()); // https://github.com/nextcloud/deck/blob/master/docs/API.md#post-boardsboardidacl---add-new-acl-rule
        ac.setUserId(user.getLocalId());
        ac.setUser(user);
        accessControlViewModel.createAccessControl(account, ac, new IResponseCallback<>() {
            @Override
            public void onResponse(AccessControl response, Headers headers) {
                DeckLog.info("Successfully created", AccessControl.class.getSimpleName(), "for user", user.getDisplayname());
            }

            @Override
            public void onError(Throwable throwable) {
                IResponseCallback.super.onError(throwable);
                showExceptionDialog(throwable);
            }
        });
        binding.people.setText("");
        userAutoCompleteAdapter.exclude(user);
    }

    public void applyTheme(@ColorInt int color) {
        final var utils = ThemeUtils.of(color, requireContext());

        utils.material.colorTextInputLayout(binding.peopleWrapper);

        adapter.applyTheme(color);
    }

    public static DialogFragment newInstance(@NonNull Account account, long boardLocalId) {
        final DialogFragment dialog = new AccessControlDialogFragment();

        final Bundle args = new Bundle();
        args.putSerializable(KEY_ACCOUNT, account);
        args.putLong(KEY_BOARD_ID, boardLocalId);
        dialog.setArguments(args);

        return dialog;
    }
}