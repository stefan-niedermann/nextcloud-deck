package it.niedermann.nextcloud.deck.repository;

import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.lifecycle.MutableLiveData;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import it.niedermann.nextcloud.deck.DeckLog;
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback;
import okhttp3.Headers;

/**
 * One run of {@link SyncRepository#synchronize} together with everyone who is waiting for its result.
 * <p>
 * The down-sync writes what it gets from the server with check-then-act sequences ("is this entity / join already
 * there? no → insert it", "delete all memberships of this group, then insert them again", ...). These are only safe as
 * long as nobody else writes the same rows at the same time. Otherwise they fail with
 * {@link android.database.sqlite.SQLiteConstraintException}s. This class makes sure that
 * <ul>
 *     <li>at most one full synchronization runs per account. Whoever asks for another one while one is running gets
 *     the result of the running one instead of starting a second one that interleaves with it.</li>
 *     <li>the result is delivered exactly once, and never while the down-sync is still writing. A single failed
 *     request does not stop the requests for all other entities, so an error is held back until the down-sync has
 *     finished. Callers may then safely act on it, e.g. the account import deletes the account when the sync failed.</li>
 * </ul>
 */
final class FullSynchronization {

    /**
     * Safety net: a synchronization which is not finished after this time most likely hangs (e.g. because of a request
     * which never called back). New callers are then not attached to it anymore, but start a new synchronization.
     */
    private static final Duration MAX_DURATION_TO_JOIN = Duration.ofMinutes(15);

    /**
     * Full synchronizations which are currently in their down-sync, by account id.
     * Also guards the state of every {@link FullSynchronization}.
     */
    private static final Map<Long, FullSynchronization> RUNNING = new HashMap<>();

    private final long accountId;
    private final Instant startedAt = Instant.now();
    private final MutableLiveData<Pair<Integer, Integer>> progress$ = new MutableLiveData<>();
    private final List<IResponseCallback<Boolean>> callbacks = new ArrayList<>();
    private final AtomicReference<Throwable> firstDownSyncError = new AtomicReference<>();
    private boolean downSyncFinished = false;
    private boolean resultDelivered = false;

    private FullSynchronization(long accountId, @NonNull IResponseCallback<Boolean> callback) {
        this.accountId = accountId;
        this.callbacks.add(callback);
    }

    /**
     * Attaches the callback to the full synchronization which is currently running for the account. If there is none,
     * a new one is registered and handed to {@param start}, which has to run it.
     *
     * @return the synchronization the callback has been attached to
     */
    @NonNull
    static FullSynchronization startOrJoin(long accountId,
                                           @NonNull IResponseCallback<Boolean> callback,
                                           @NonNull Consumer<FullSynchronization> start) {
        final FullSynchronization synchronization;
        synchronized (RUNNING) {
            final var running = RUNNING.get(accountId);
            if (running != null && Instant.now().isBefore(running.startedAt.plus(MAX_DURATION_TO_JOIN))) {
                DeckLog.info("A full synchronization of account", accountId, "is already running. Waiting for its result instead of starting another one.");
                running.callbacks.add(callback);
                return running;
            }
            if (running != null) {
                DeckLog.warn("The full synchronization of account", accountId, "is running since", running.startedAt, "- assuming it hangs and starting a new one.");
            }
            synchronization = new FullSynchronization(accountId, callback);
            RUNNING.put(accountId, synchronization);
        }
        try {
            start.accept(synchronization);
        } catch (Throwable t) {
            DeckLog.logError(t);
            synchronization.deliverError(t);
        }
        return synchronization;
    }

    @NonNull
    MutableLiveData<Pair<Integer, Integer>> getProgress$() {
        return progress$;
    }

    /**
     * A single request of the down-sync failed while the requests for all other entities go on.
     * The (first) error will be delivered by {@link #finishDownSync()}.
     */
    void onPartialDownSyncError(@NonNull Throwable throwable) {
        firstDownSyncError.compareAndSet(null, throwable);
    }

    /**
     * The down-sync has finished: nothing writes data from the server into the database for this synchronization
     * anymore, so a new full synchronization may be started for this account from now on.
     * If a request of the down-sync failed, the first error is delivered now.
     *
     * @return {@code false} if the down-sync has already been finished before, {@code true} otherwise
     */
    boolean finishDownSync() {
        synchronized (RUNNING) {
            if (downSyncFinished) {
                return false;
            }
            downSyncFinished = true;
            RUNNING.remove(accountId, this);
        }
        final var error = firstDownSyncError.get();
        if (error != null) {
            deliverError(error);
        }
        return true;
    }

    /**
     * Delivers the response to all attached callbacks, unless a result has already been delivered.
     */
    void deliverResponse(@Nullable Boolean response, @Nullable Headers headers) {
        for (final var callback : finish()) {
            callback.onResponse(response, headers);
        }
    }

    /**
     * Delivers the error to all attached callbacks, unless a result has already been delivered.
     * Must only be called when nothing of the down-sync is running (anymore).
     */
    void deliverError(@NonNull Throwable throwable) {
        for (final var callback : finish()) {
            callback.onError(throwable);
        }
    }

    /**
     * @return the callbacks the result has to be delivered to, or an empty {@link List} if it has already been delivered
     */
    @NonNull
    private List<IResponseCallback<Boolean>> finish() {
        synchronized (RUNNING) {
            downSyncFinished = true;
            RUNNING.remove(accountId, this);
            if (resultDelivered) {
                return Collections.emptyList();
            }
            resultDelivered = true;
            return new ArrayList<>(callbacks);
        }
    }

    @VisibleForTesting
    static boolean isRunning(long accountId) {
        synchronized (RUNNING) {
            return RUNNING.containsKey(accountId);
        }
    }
}
