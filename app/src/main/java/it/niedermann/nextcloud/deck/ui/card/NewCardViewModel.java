package it.niedermann.nextcloud.deck.ui.card;

import static java.util.concurrent.CompletableFuture.supplyAsync;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.nextcloud.android.sso.exceptions.NextcloudFilesAppAccountNotFoundException;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;

import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.model.Card;
import it.niedermann.nextcloud.deck.model.full.FullCard;
import it.niedermann.nextcloud.deck.model.ocs.Version;
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback;
import it.niedermann.nextcloud.deck.ui.viewmodel.SyncViewModel;
import okhttp3.Headers;

public class NewCardViewModel extends SyncViewModel {

    /**
     * Held here instead of in the {@link NewCardDialog}, because the dialog might get recreated (e. g. on rotation)
     * while the card is being created. A recreated dialog must neither allow to create the card a second time nor miss
     * the result.
     */
    private final MutableLiveData<Boolean> creationPending = new MutableLiveData<>(false);
    private final MutableLiveData<CreationResult> creationResult = new MutableLiveData<>(null);

    public NewCardViewModel(@NonNull Application application, @NonNull Account account) throws NextcloudFilesAppAccountNotFoundException {
        super(application, account);
    }

    @MainThread
    public void createCard(long accountId, long boardId, long stackId, @NonNull String content, boolean openOnSuccess) {
        creationPending.setValue(true);
        createFullCard(accountId, boardId, stackId, content).whenComplete((fullCard, throwable) -> {
            // Posted in this order, so the result is known before the dialog shows the input again
            creationResult.postValue(new CreationResult(fullCard, throwable, boardId, openOnSuccess));
            creationPending.postValue(false);
        });
    }

    public LiveData<Boolean> isCreationPending() {
        return creationPending;
    }

    public LiveData<CreationResult> getCreationResult() {
        return creationResult;
    }

    /**
     * Must be called once a {@link CreationResult} has been handled, otherwise the next dialog would handle it again.
     */
    @MainThread
    public void consumeCreationResult() {
        creationResult.setValue(null);
    }

    public static class CreationResult {
        @Nullable
        public final FullCard fullCard;
        @Nullable
        public final Throwable throwable;
        public final long boardId;
        public final boolean openOnSuccess;

        private CreationResult(@Nullable FullCard fullCard, @Nullable Throwable throwable, long boardId, boolean openOnSuccess) {
            this.fullCard = fullCard;
            this.throwable = throwable;
            this.boardId = boardId;
            this.openOnSuccess = openOnSuccess;
        }
    }

    public CompletableFuture<Account> getCurrentAccount() {
        return baseRepository.getCurrentAccountId().thenApplyAsync(baseRepository::readAccountDirectly);
    }

    public CompletableFuture<FullCard> createFullCard(long accountId, long boardId, long stackId, String content) {
        final var result = new CompletableFuture<FullCard>();

        supplyAsync(() -> baseRepository.readAccountDirectly(accountId))
                .thenAcceptAsync(account -> syncRepository.createFullCard(accountId, boardId, stackId, createFullCard(account.getServerDeckVersionAsObject(), content),
                        new IResponseCallback<>() {
                            @Override
                            public void onResponse(FullCard response, Headers headers) {
                                result.complete(response);
                            }

                            @Override
                            public void onError(Throwable throwable) {
                                IResponseCallback.super.onError(throwable);
                                result.completeExceptionally(throwable);
                            }
                        }))
                // E. g. reading the account failed: without this, the result would never complete and the dialog would
                // show its progress indicator forever
                .exceptionally(throwable -> {
                    result.completeExceptionally(throwable instanceof CompletionException && throwable.getCause() != null
                            ? throwable.getCause()
                            : throwable);
                    return null;
                });
        return result;
    }

    private FullCard createFullCard(@NonNull Version version, @NonNull String content) {
        if (TextUtils.isEmpty(content)) {
            throw new IllegalArgumentException("Content must not be empty.");
        }
        final var fullCard = new FullCard();
        final var card = new Card();
        final int maxLength = version.getCardTitleMaxLength();
        if (content.length() > maxLength) {
            card.setTitle(content.substring(0, maxLength).trim());
            card.setDescription(content.substring(maxLength).trim());
        } else {
            card.setTitle(content);
            card.setDescription(null);
        }
        fullCard.setCard(card);
        return fullCard;
    }

    public CompletionStage<Intent> createEditIntent(@NonNull Context context, long accountId, long boardId, long cardId) {
        return supplyAsync(() -> baseRepository.readAccountDirectly(accountId))
                .thenApplyAsync(account -> EditActivity.createEditCardIntent(context, account, boardId, cardId));
    }
}
