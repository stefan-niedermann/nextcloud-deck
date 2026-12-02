package it.niedermann.nextcloud.deck.remote.api;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.robolectric.RobolectricTestRunner;

import java.util.function.Supplier;

import it.niedermann.nextcloud.deck.exceptions.OfflineException;
import it.niedermann.nextcloud.deck.remote.helpers.util.ConnectivityUtil;
import retrofit2.Call;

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
}
