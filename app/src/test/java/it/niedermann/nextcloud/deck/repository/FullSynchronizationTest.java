package it.niedermann.nextcloud.deck.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.function.Consumer;

import it.niedermann.nextcloud.deck.remote.api.IResponseCallback;

@RunWith(RobolectricTestRunner.class)
public class FullSynchronizationTest {

    @Test
    public void attachesCallersToTheRunningSynchronizationOfTheSameAccount() {
        final var started = new ArrayList<FullSynchronization>();
        final IResponseCallback<Boolean> first = mockCallback();
        final IResponseCallback<Boolean> second = mockCallback();
        final IResponseCallback<Boolean> otherAccount = mockCallback();

        final var synchronization = FullSynchronization.startOrJoin(1001L, first, started::add);
        final var joined = FullSynchronization.startOrJoin(1001L, second, started::add);
        final var independent = FullSynchronization.startOrJoin(1002L, otherAccount, started::add);

        assertSame(synchronization, joined);
        assertNotSame(synchronization, independent);
        assertSame(synchronization.getProgress$(), joined.getProgress$());
        assertEquals(2, started.size());

        assertTrue(synchronization.finishDownSync());
        assertFalse("A new synchronization may start once the down-sync is finished", FullSynchronization.isRunning(1001L));
        synchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);
        synchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);

        verify(first, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(second, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(otherAccount, never()).onResponse(any(), any());

        independent.deliverResponse(false, IResponseCallback.EMPTY_HEADERS);
        verify(otherAccount, times(1)).onResponse(false, IResponseCallback.EMPTY_HEADERS);
        assertFalse(FullSynchronization.isRunning(1002L));

        final var next = FullSynchronization.startOrJoin(1001L, mockCallback(), started::add);
        assertNotSame(synchronization, next);
        assertEquals(3, started.size());
        next.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);
    }

    @Test
    public void holdsBackPartialErrorsUntilTheDownSyncHasFinished() {
        final IResponseCallback<Boolean> callback = mockCallback();
        final var firstError = new RuntimeException("first");
        final var secondError = new RuntimeException("second");

        final var synchronization = FullSynchronization.startOrJoin(1003L, callback, noop());
        synchronization.onPartialDownSyncError(firstError);
        synchronization.onPartialDownSyncError(secondError);

        verify(callback, never()).onError(any());
        assertTrue(FullSynchronization.isRunning(1003L));

        assertTrue(synchronization.finishDownSync());
        assertFalse(synchronization.finishDownSync());
        // e.g. the up-sync, which still runs after a partially failed down-sync
        synchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);

        verify(callback, times(1)).onError(firstError);
        verify(callback, never()).onError(secondError);
        verify(callback, never()).onResponse(any(), any());
        assertFalse(FullSynchronization.isRunning(1003L));
    }

    @Test
    public void deliversFatalErrorsImmediately() {
        final IResponseCallback<Boolean> callback = mockCallback();
        final var error = new RuntimeException("fatal");

        final var synchronization = FullSynchronization.startOrJoin(1004L, callback, noop());
        synchronization.deliverError(error);

        verify(callback, times(1)).onError(error);
        assertFalse(FullSynchronization.isRunning(1004L));
        assertFalse("The down-sync must not be finished again (e.g. by a late completion)", synchronization.finishDownSync());
        synchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(callback, never()).onResponse(any(), any());
    }

    @Test
    public void deliversAnErrorIfTheSynchronizationCanNotBeStarted() {
        final IResponseCallback<Boolean> callback = mockCallback();
        final var error = new IllegalStateException("rejected");

        FullSynchronization.startOrJoin(1005L, callback, synchronization -> {
            throw error;
        });

        verify(callback, times(1)).onError(error);
        assertFalse(FullSynchronization.isRunning(1005L));
    }

    @SuppressWarnings("unchecked")
    private static IResponseCallback<Boolean> mockCallback() {
        return mock(IResponseCallback.class);
    }

    private static Consumer<FullSynchronization> noop() {
        return synchronization -> {
        };
    }
}
