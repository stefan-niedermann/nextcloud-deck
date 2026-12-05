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
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import it.niedermann.nextcloud.deck.DeckLog;
import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback;
import it.niedermann.nextcloud.deck.remote.api.ResponseCallback;
import it.niedermann.nextcloud.deck.remote.helpers.providers.AbstractSyncDataProvider;
import okhttp3.Headers;

/**
 * One run of {@link SyncRepository#synchronize} together with everyone who is waiting for its result, or one run of a
 * partial synchronization (e.g. {@link SyncRepository#synchronizeCard}).
 * <p>
 * The down-sync writes what it gets from the server with check-then-act sequences ("is this entity / join already
 * there? no → insert it", "delete all memberships of this group, then insert them again", ...). These are only safe as
 * long as nobody else writes the same rows at the same time. Otherwise they fail with
 * {@link android.database.sqlite.SQLiteConstraintException}s. This class makes sure that
 * <ul>
 *     <li>at most one full synchronization runs per account. Whoever asks for another one while one is running gets
 *     the result of the running one instead of starting a second one that interleaves with it.</li>
 *     <li>a full synchronization and a partial one of the same account do not run at the same time. A partial
 *     synchronization which is requested while a full one is running (or waiting) gets the result of the full one,
 *     which synchronizes everything anyway. A full synchronization which is requested while partial ones are running
 *     waits until they have finished.</li>
 *     <li>the result is delivered exactly once, and never while the down-sync is still writing. A single failed
 *     request does not stop the requests for all other entities, so an error is held back until the down-sync has
 *     finished. Callers may then safely act on it, e.g. the account import deletes the account when the sync failed.</li>
 * </ul>
 */
final class FullSynchronization {

    /**
     * Safety net: a synchronization which is not finished after this time most likely hangs (e.g. because of a request
     * which never called back). New callers are then neither attached to it nor wait for it anymore.
     */
    private static final Duration MAX_DURATION_TO_WAIT_FOR = Duration.ofMinutes(15);

    /**
     * Full synchronizations which are currently in their down-sync or waiting to start, by account id.
     * Also guards {@link #PARTIAL} and the state of every {@link FullSynchronization}.
     */
    private static final Map<Long, FullSynchronization> RUNNING = new HashMap<>();

    /**
     * Partial synchronizations which are currently in their down-sync, by account id.
     */
    private static final Map<Long, List<FullSynchronization>> PARTIAL = new HashMap<>();

    private final long accountId;
    private final boolean partial;
    private final Instant startedAt = Instant.now();
    private final MutableLiveData<Pair<Integer, Integer>> progress$ = new MutableLiveData<>();
    private final List<IResponseCallback<Boolean>> callbacks = new ArrayList<>();
    private final AtomicReference<Throwable> firstDownSyncError = new AtomicReference<>();
    private boolean downSyncFinished = false;
    private boolean resultDelivered = false;
    /**
     * Set while this full synchronization waits for partial synchronizations of the account to finish.
     */
    @Nullable
    private Consumer<FullSynchronization> deferredStart = null;

    private FullSynchronization(long accountId, boolean partial, @NonNull IResponseCallback<Boolean> callback) {
        this.accountId = accountId;
        this.partial = partial;
        this.callbacks.add(callback);
    }

    /**
     * Attaches the callback to the full synchronization which is currently running (or waiting) for the account.
     * If there is none, a new one is registered and handed to {@param start}, which has to run it. If partial
     * synchronizations of the account are running, {@param start} is called once they have finished.
     *
     * @return the synchronization the callback has been attached to
     */
    @NonNull
    static FullSynchronization startOrJoin(long accountId,
                                           @NonNull IResponseCallback<Boolean> callback,
                                           @NonNull Consumer<FullSynchronization> start) {
        final FullSynchronization synchronization;
        final boolean startNow;
        final Runnable startWaiting;
        synchronized (RUNNING) {
            final var running = RUNNING.get(accountId);
            if (running != null && running.isRecent()) {
                DeckLog.info("A full synchronization of account", accountId, "is already running. Waiting for its result instead of starting another one.");
                running.callbacks.add(callback);
                startWaiting = running.takeDeferredStartIfPossible();
                synchronization = running;
                startNow = false;
            } else {
                synchronization = new FullSynchronization(accountId, false, callback);
                if (running != null) {
                    DeckLog.warn("The full synchronization of account", accountId, "is running since", running.startedAt, "- assuming it hangs and starting a new one.");
                    if (running.deferredStart != null) {
                        // It has never been started, so it would never deliver anything to the callers waiting for it
                        running.deferredStart = null;
                        synchronization.callbacks.addAll(running.callbacks);
                    }
                }
                RUNNING.put(accountId, synchronization);
                startWaiting = null;
                startNow = !hasRecentPartialSynchronizations(accountId);
                if (!startNow) {
                    DeckLog.info("Partial synchronizations of account", accountId, "are running. Starting the full synchronization when they have finished.");
                    synchronization.deferredStart = start;
                }
            }
        }
        if (startWaiting != null) {
            startWaiting.run();
        }
        if (startNow) {
            synchronization.start(start);
        }
        return synchronization;
    }

    /**
     * Attaches the callback to the full synchronization which is currently running (or waiting) for the account,
     * because it synchronizes everything anyway. If there is none, a new partial synchronization is registered and
     * handed to {@param start}, which has to run it. Full synchronizations requested in the meantime wait for it.
     *
     * @return the synchronization the callback has been attached to
     */
    @NonNull
    static FullSynchronization startPartialOrJoin(long accountId,
                                                  @NonNull IResponseCallback<Boolean> callback,
                                                  @NonNull Consumer<FullSynchronization> start) {
        final FullSynchronization synchronization;
        final boolean joined;
        final Runnable startWaiting;
        synchronized (RUNNING) {
            final var running = RUNNING.get(accountId);
            if (running != null && running.isRecent()) {
                DeckLog.info("A full synchronization of account", accountId, "is running. Waiting for its result instead of starting a partial one.");
                running.callbacks.add(callback);
                startWaiting = running.takeDeferredStartIfPossible();
                synchronization = running;
                joined = true;
            } else {
                synchronization = new FullSynchronization(accountId, true, callback);
                PARTIAL.computeIfAbsent(accountId, id -> new ArrayList<>()).add(synchronization);
                startWaiting = null;
                joined = false;
            }
        }
        if (startWaiting != null) {
            startWaiting.run();
        }
        if (!joined) {
            synchronization.start(start);
        }
        return synchronization;
    }

    private void start(@NonNull Consumer<FullSynchronization> start) {
        try {
            start.accept(this);
        } catch (Throwable t) {
            DeckLog.logError(t);
            deliverError(t);
        }
    }

    @NonNull
    MutableLiveData<Pair<Integer, Integer>> getProgress$() {
        return progress$;
    }

    /**
     * Creates the callback for the {@link it.niedermann.nextcloud.deck.remote.helpers.SyncHelper} which runs the
     * down-sync of this synchronization, starting with {@param rootProvider}.
     *
     * @param onFinished called once when the down-sync has finished. If a request failed, the error has already been
     *                   delivered at this point, and every result delivered by {@param onFinished} will be ignored.
     */
    @NonNull
    ResponseCallback<Boolean> createDownSyncCallback(@NonNull Account account,
                                                     @NonNull AbstractSyncDataProvider<?> rootProvider,
                                                     @NonNull BiConsumer<Boolean, Headers> onFinished) {
        return new ResponseCallback<>(account) {
            @Override
            public void onResponse(Boolean response, Headers headers) {
                if (finishDownSync()) {
                    onFinished.accept(response, headers);
                } else {
                    DeckLog.warn("Down-sync of account", accountId, "reported to be finished more than once. Ignoring.");
                }
            }

            @Override
            public void onError(Throwable throwable) {
                super.onError(throwable);
                if (rootProvider.isInProgress()) {
                    // A single request failed, but the down-sync of all other entities is still running and will end
                    // up in onResponse. Delivering the error now would let the caller act on it (e.g. delete the
                    // account) while the down-sync is still writing.
                    onPartialDownSyncError(throwable);
                } else {
                    // Nothing has been started (e.g. the boards could not be fetched) or is running anymore
                    deliverError(throwable);
                }
            }
        };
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
     * anymore, so other synchronizations of this account may run from now on.
     * If a request of the down-sync failed, the first error is delivered now.
     *
     * @return {@code false} if the down-sync has already been finished before, {@code true} otherwise
     */
    boolean finishDownSync() {
        final Runnable startWaiting;
        synchronized (RUNNING) {
            if (downSyncFinished) {
                return false;
            }
            startWaiting = releaseAccount();
        }
        if (startWaiting != null) {
            startWaiting.run();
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
        final Runnable startWaiting;
        final List<IResponseCallback<Boolean>> receivers;
        synchronized (RUNNING) {
            startWaiting = downSyncFinished ? null : releaseAccount();
            if (resultDelivered) {
                receivers = Collections.emptyList();
            } else {
                resultDelivered = true;
                receivers = new ArrayList<>(callbacks);
            }
        }
        if (startWaiting != null) {
            startWaiting.run();
        }
        return receivers;
    }

    /**
     * Must be called while holding the lock on {@link #RUNNING}.
     *
     * @return a {@link Runnable} which starts the full synchronization that has been waiting for this one, if any
     */
    @Nullable
    private Runnable releaseAccount() {
        downSyncFinished = true;
        if (partial) {
            final var partials = PARTIAL.get(accountId);
            if (partials != null) {
                partials.remove(this);
                if (partials.isEmpty()) {
                    PARTIAL.remove(accountId);
                }
            }
            final var waiting = RUNNING.get(accountId);
            if (waiting != null) {
                return waiting.takeDeferredStartIfPossible();
            }
        } else {
            RUNNING.remove(accountId, this);
        }
        return null;
    }

    /**
     * Must be called while holding the lock on {@link #RUNNING}.
     *
     * @return a {@link Runnable} which starts this full synchronization if it has been waiting for partial
     * synchronizations which are all finished (or hang) now
     */
    @Nullable
    private Runnable takeDeferredStartIfPossible() {
        if (deferredStart == null || hasRecentPartialSynchronizations(accountId)) {
            return null;
        }
        final var start = deferredStart;
        deferredStart = null;
        return () -> start(start);
    }

    /**
     * Must be called while holding the lock on {@link #RUNNING}.
     */
    private static boolean hasRecentPartialSynchronizations(long accountId) {
        final var partials = PARTIAL.get(accountId);
        if (partials != null) {
            for (final var partial : partials) {
                if (partial.isRecent()) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isRecent() {
        return Instant.now().isBefore(startedAt.plus(MAX_DURATION_TO_WAIT_FOR));
    }

    @VisibleForTesting
    static boolean isRunning(long accountId) {
        synchronized (RUNNING) {
            return RUNNING.containsKey(accountId) || PARTIAL.containsKey(accountId);
        }
    }
}
