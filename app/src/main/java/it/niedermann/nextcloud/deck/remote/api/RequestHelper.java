package it.niedermann.nextcloud.deck.remote.api;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.nextcloud.android.sso.exceptions.NextcloudHttpRequestFailedException;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import it.niedermann.nextcloud.deck.DeckLog;
import it.niedermann.nextcloud.deck.exceptions.OfflineException;
import it.niedermann.nextcloud.deck.remote.helpers.util.ConnectivityUtil;
import it.niedermann.nextcloud.deck.util.ExecutorServiceProvider;
import okhttp3.Request;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class RequestHelper {

    /**
     * Fires the timeouts of requests. Only decides whether a request timed out; the callback is notified on a thread of
     * its own (like the answers of the Files app), so a long running callback can't delay other timeouts.
     */
    private static final ScheduledExecutorService TIMEOUTS = Executors.newSingleThreadScheduledExecutor(runnable -> {
        final var thread = new Thread(runnable, "deck-request-timeouts");
        thread.setDaemon(true);
        return thread;
    });

    @NonNull
    private final ApiProvider apiProvider;

    @NonNull
    private final ConnectivityUtil connectivityUtil;

    public RequestHelper(
            @NonNull ApiProvider apiProvider,
            @NonNull ConnectivityUtil connectivityUtil
    ) {
        this.apiProvider = apiProvider;
        this.connectivityUtil = connectivityUtil;
    }

    /**
     * Performs a request without timeout. Use this for requests which change something on the server or transfer files:
     * they may legitimately take long, and reporting them as failed while they still succeed would make the local state
     * diverge from the server.
     */
    public <T> void request(@NonNull final Supplier<Call<T>> callProvider,
                            @NonNull final ResponseCallback<T> callback) {
        request(callProvider, callback, null);
    }

    /**
     * @param timeout if the Files app does not answer within this time after the request has been started, the
     *                {@param callback} gets a {@link SocketTimeoutException} and a later answer is ignored.
     *                <p>
     *                The Files app answers on a pipe which is read without any timeout. If it never answers (e.g. after
     *                errors in its <code>InputStreamBinder</code>), nobody would ever call the {@param callback}, and a
     *                synchronization waiting for it would hang forever without any error. Only use this for requests
     *                which can safely be repeated, i.e. which do not change anything on the server.
     */
    public <T> void request(@NonNull final Supplier<Call<T>> callProvider,
                            @NonNull final ResponseCallback<T> callback,
                            @Nullable final Duration timeout) {

        if (!connectivityUtil.hasInternetConnection()) {
            // Report it like every other failed request (see ServerCommunicationErrorHandler). Thrown, it escapes from
            // wherever the request has been started, e.g. from the middle of a sync running on a response thread of
            // another request, where nobody catches it and the app crashes.
            callback.onError(new OfflineException());
            return;
        }

        if (this.apiProvider.getDeckAPI() == null) {
            this.apiProvider.initSsoApi(callback::onError);
        }

        final CountDownLatch latch = new CountDownLatch(1);
        final var cb = new ResponseConsumer<>(this.apiProvider.getContext(), callback, latch);
        ExecutorServiceProvider.getLinkedBlockingQueueExecutor().submit(() -> {
            // Started here and not when the request is queued: requests may wait a long time in the queue of the executor
            cb.startTimeout(timeout);
            callProvider.get().enqueue(cb);
            try {
                latch.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                DeckLog.logError(e);
            }
        });
        // use this to track Executor load:
        // DeckLog.log(DeckLog.Severity.DEBUG, "#Executor: " + ExecutorServiceProvider.getLinkedBlockingQueueExecutor().toString());
    }

    /**
     * Delivers exactly one result to the {@link #callback}: the answer of the Files app or a timeout, whichever comes first.
     */
    private static class ResponseConsumer<T> implements Callback<T> {
        @NonNull
        private final Context context;
        @NonNull
        private final ResponseCallback<T> callback;
        @NonNull
        private final CountDownLatch latch;
        @NonNull
        private final AtomicBoolean answered = new AtomicBoolean(false);
        @Nullable
        private volatile ScheduledFuture<?> timeoutTask;

        private ResponseConsumer(@NonNull Context context, @NonNull ResponseCallback<T> callback, @NonNull CountDownLatch latch) {
            this.context = context;
            this.callback = callback;
            this.latch = latch;
        }

        /**
         * Idempotent, because the executor retries the whole task if starting the request fails.
         */
        private synchronized void startTimeout(@Nullable Duration timeout) {
            if (timeout != null && timeoutTask == null && !answered.get()) {
                timeoutTask = TIMEOUTS.schedule(() -> onTimeout(timeout), timeout.toMillis(), TimeUnit.MILLISECONDS);
            }
        }

        private void onTimeout(@NonNull Duration timeout) {
            if (!answered.compareAndSet(false, true)) {
                return;
            }
            latch.countDown();
            final var error = new SocketTimeoutException("No answer from the Nextcloud Files app within " + timeout.getSeconds() + " seconds");
            DeckLog.logError(error);
            new Thread(() -> callback.onError(error)).start();
        }

        /**
         * @return {@code true} if this is the first result and should be delivered, {@code false} if the request has
         * already timed out
         */
        private boolean markAnswered() {
            if (!answered.compareAndSet(false, true)) {
                DeckLog.warn("Ignoring an answer of the Files app which arrived after the request timed out.");
                return false;
            }
            latch.countDown();
            final var task = timeoutTask;
            if (task != null) {
                task.cancel(false);
            }
            return true;
        }

        @Override
        public void onResponse(@NonNull Call<T> call, Response<T> response) {
            if (response.isSuccessful()) {
                if (!markAnswered()) {
                    return;
                }
                T responseObject = response.body();
                callback.fillAccountIDs(responseObject);
                callback.onResponse(responseObject, response.headers());
            } else {
                onFailure(call, new NextcloudHttpRequestFailedException(context, response.code(), buildCause(response)));
            }
        }

        private RuntimeException buildCause(Response<T> response) {
            Request request = response.raw().request();
            String url = request.url().toString();
            String method = request.method();
            int code = response.code();
            String responseBody = "<empty>";
            try (ResponseBody body = response.errorBody()) {
                if (body != null) {
                    responseBody = body.string();
                }
            } catch (Exception e) {
                responseBody = "<unable to build response body: " + e.getMessage() + ">";
            }
            return new RuntimeException("HTTP StatusCode wasn't 2xx:\n" +
                    "Got [HTTP " + code + "] for Call [" + method + " " + url + "] with Message:\n" +
                    "[" + responseBody + "]");
        }

        @Override
        public void onFailure(@NonNull Call<T> call, @NonNull Throwable t) {
            DeckLog.logError(t);
            if (!markAnswered()) {
                return;
            }
            callback.onError(ServerCommunicationErrorHandler.translateError(t));
        }
    }
}
