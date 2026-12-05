package it.niedermann.nextcloud.deck.ui.card;

import static java.util.concurrent.CompletableFuture.supplyAsync;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.nextcloud.android.sso.exceptions.NextcloudFilesAppAccountNotFoundException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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

    public NewCardViewModel(@NonNull Application application, @NonNull Account account) throws NextcloudFilesAppAccountNotFoundException {
        super(application, account);
    }

    public CompletableFuture<Account> getCurrentAccount() {
        return baseRepository.getCurrentAccountId().thenApplyAsync(baseRepository::readAccountDirectly);
    }

    public CompletableFuture<FullCard> createFullCard(long accountId, long boardId, long stackId, String content) {
        return createFullCard(accountId, boardId, stackId, content, null, false);
    }

    /**
     * @param dueDate    optional due date of the new card
     * @param assignToMe whether the new card should be assigned to the user of the given account
     */
    public CompletableFuture<FullCard> createFullCard(long accountId, long boardId, long stackId, String content, @Nullable Instant dueDate, boolean assignToMe) {
        final var result = new CompletableFuture<FullCard>();

        supplyAsync(() -> baseRepository.readAccountDirectly(accountId))
                .thenApplyAsync(account -> {
                    final var fullCard = createFullCard(account.getServerDeckVersionAsObject(), content);
                    fullCard.getCard().setDueDate(dueDate);
                    if (assignToMe) {
                        final var me = baseRepository.getUserByUidDirectly(accountId, account.getUserName());
                        if (me != null) {
                            fullCard.setAssignedUsers(new ArrayList<>(List.of(me)));
                        }
                    }
                    return fullCard;
                })
                .thenAcceptAsync(fullCard -> syncRepository.createFullCard(accountId, boardId, stackId, fullCard,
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
