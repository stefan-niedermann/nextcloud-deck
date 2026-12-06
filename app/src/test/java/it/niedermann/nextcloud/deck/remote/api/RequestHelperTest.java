package it.niedermann.nextcloud.deck.remote.api;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.robolectric.RobolectricTestRunner;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import it.niedermann.nextcloud.deck.exceptions.OfflineException;
import it.niedermann.nextcloud.deck.remote.helpers.util.ConnectivityUtil;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

@RunWith(RobolectricTestRunner.class)
public class RequestHelperTest {

    /**
     * Requests are also started from the response threads of other requests (e.g. the comments of a card while
     * synchronizing its stack). An exception thrown there is not caught by anyone and crashes the app, so being offline
     * has to be reported to the callback like every other failed request.
     */
    @Test
    @SuppressWarnings("unchecked")
    public void reportsMissingInternetConnectionToTheCallbackInsteadOfThrowing() {
        final var apiProvider = mock(ApiProvider.class);
        final var connectivityUtil = mock(ConnectivityUtil.class);
        when(connectivityUtil.hasInternetConnection()).thenReturn(false);
        final Supplier<Call<Object>> callProvider = mock(Supplier.class);
        final ResponseCallback<Object> callback = mock(ResponseCallback.class);

        new RequestHelper(apiProvider, connectivityUtil).request(callProvider, callback);

        final var error = ArgumentCaptor.forClass(Throwable.class);
        verify(callback, times(1)).onError(error.capture());
        assertEquals(OfflineException.class, error.getValue().getClass());
        verify(callback, never()).onResponse(any(), any());
        verifyNoInteractions(callProvider, apiProvider);
    }

    /**
     * The Files app answers on a pipe which is read without any timeout. If it never answers, nobody calls the callback
     * and a synchronization waiting for it hangs forever without any error. With a timeout, the callback gets an error.
     */
    @Test
    public void reportsATimeoutWhenTheFilesAppNeverAnswers() {
        final Call<Object> call = mockCall(neverAnswers());
        final ResponseCallback<Object> callback = mockCallback();

        new RequestHelper(mock(ApiProvider.class), online()).request(() -> call, callback, Duration.ofMillis(200));

        final var error = ArgumentCaptor.forClass(Throwable.class);
        verify(callback, timeout(5_000)).onError(error.capture());
        assertEquals(SocketTimeoutException.class, error.getValue().getClass());
        verify(callback, never()).onResponse(any(), any());
    }

    /**
     * After a timeout has been reported, the caller already continued (e.g. the synchronization treated the request as
     * failed). A late answer must not reach the callback a second time.
     */
    @Test
    public void ignoresAnAnswerWhichArrivesAfterTheTimeout() throws Exception {
        final var answer = new AtomicReference<Callback<Object>>();
        final Call<Object> call = mockCall(invocation -> {
            answer.set(invocation.getArgument(0));
            return null;
        });
        final ResponseCallback<Object> callback = mockCallback();

        new RequestHelper(mock(ApiProvider.class), online()).request(() -> call, callback, Duration.ofMillis(200));
        verify(callback, timeout(5_000)).onError(any(SocketTimeoutException.class));

        answer.get().onResponse(call, Response.success("too late"));
        answer.get().onFailure(call, new IllegalStateException("too late"));

        verify(callback, never()).onResponse(any(), any());
        verify(callback, times(1)).onError(any());
    }

    @Test
    public void deliversAnAnswerWithinTheTimeoutExactlyOnceAndNoTimeoutAfterwards() throws Exception {
        final Call<Object> call = mockCall(invocation -> {
            final Callback<Object> answer = invocation.getArgument(0);
            answer.onResponse(null, Response.success("answer"));
            return null;
        });
        final ResponseCallback<Object> callback = mockCallback();

        new RequestHelper(mock(ApiProvider.class), online()).request(() -> call, callback, Duration.ofMillis(200));

        verify(callback, timeout(5_000)).onResponse(eq("answer"), any());
        Thread.sleep(600);
        verify(callback, times(1)).onResponse(any(), any());
        verify(callback, never()).onError(any());
    }

    /**
     * Requests which change something on the server (or transfer files) must never be reported as failed while they may
     * still succeed, so they don't get a timeout.
     */
    @Test
    public void doesNotReportATimeoutForRequestsWithoutTimeout() throws Exception {
        final var answer = new AtomicReference<Callback<Object>>();
        final Call<Object> call = mockCall(invocation -> {
            answer.set(invocation.getArgument(0));
            return null;
        });
        final ResponseCallback<Object> callback = mockCallback();

        new RequestHelper(mock(ApiProvider.class), online()).request(() -> call, callback);

        verify(call, timeout(5_000)).enqueue(any());
        Thread.sleep(1_000);
        verify(callback, never()).onError(any());
        verify(callback, never()).onResponse(any(), any());

        // A slow answer is still delivered (and frees the executor thread waiting for it for the following tests)
        answer.get().onResponse(call, Response.success("slow answer"));
        verify(callback, times(1)).onResponse(eq("slow answer"), any());
        verify(callback, never()).onError(any());
    }

    private static ConnectivityUtil online() {
        final var connectivityUtil = mock(ConnectivityUtil.class);
        when(connectivityUtil.hasInternetConnection()).thenReturn(true);
        return connectivityUtil;
    }

    private static Answer<Void> neverAnswers() {
        return invocation -> null;
    }

    @SuppressWarnings("unchecked")
    private static Call<Object> mockCall(Answer<?> onEnqueue) {
        final Call<Object> call = mock(Call.class);
        doAnswer(onEnqueue).when(call).enqueue(any());
        return call;
    }

    @SuppressWarnings("unchecked")
    private static ResponseCallback<Object> mockCallback() {
        return mock(ResponseCallback.class);
    }
}
