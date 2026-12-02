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

    @Test
    public void attachesPartialSynchronizationsToARunningFullSynchronization() {
        final var started = new ArrayList<FullSynchronization>();
        final IResponseCallback<Boolean> full = mockCallback();
        final IResponseCallback<Boolean> card = mockCallback();

        final var fullSynchronization = FullSynchronization.startOrJoin(1006L, full, started::add);
        final var cardSynchronization = FullSynchronization.startPartialOrJoin(1006L, card, started::add);

        assertSame("The full synchronization synchronizes the card as well", fullSynchronization, cardSynchronization);
        assertEquals(1, started.size());

        fullSynchronization.finishDownSync();
        fullSynchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);

        verify(full, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(card, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);
        assertFalse(FullSynchronization.isRunning(1006L));
    }

    @Test
    public void startsAFullSynchronizationOnlyAfterRunningPartialSynchronizationsHaveFinished() {
        final var started = new ArrayList<FullSynchronization>();
        final IResponseCallback<Boolean> firstCard = mockCallback();
        final IResponseCallback<Boolean> secondCard = mockCallback();
        final IResponseCallback<Boolean> full = mockCallback();
        final IResponseCallback<Boolean> anotherFull = mockCallback();

        final var firstCardSynchronization = FullSynchronization.startPartialOrJoin(1007L, firstCard, started::add);
        final var secondCardSynchronization = FullSynchronization.startPartialOrJoin(1007L, secondCard, started::add);
        assertNotSame(firstCardSynchronization, secondCardSynchronization);
        assertEquals(2, started.size());

        final var fullSynchronization = FullSynchronization.startOrJoin(1007L, full, started::add);
        final var joined = FullSynchronization.startOrJoin(1007L, anotherFull, started::add);
        assertSame(fullSynchronization, joined);
        assertEquals("Must wait for the partial synchronizations", 2, started.size());

        firstCardSynchronization.finishDownSync();
        firstCardSynchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);
        assertEquals("Must still wait for the second partial synchronization", 2, started.size());

        secondCardSynchronization.onPartialDownSyncError(new RuntimeException("HTTP 429"));
        secondCardSynchronization.finishDownSync();
        secondCardSynchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);
        assertEquals(3, started.size());
        assertSame(fullSynchronization, started.get(2));

        verify(firstCard, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(secondCard, times(1)).onError(any());
        verify(secondCard, never()).onResponse(any(), any());
        verify(full, never()).onResponse(any(), any());

        fullSynchronization.finishDownSync();
        fullSynchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(full, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(anotherFull, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);
        assertFalse(FullSynchronization.isRunning(1007L));
    }

    @Test
    public void releasesTheAccountWhenAPartialSynchronizationCanNotBeStarted() {
        final var started = new ArrayList<FullSynchronization>();
        final IResponseCallback<Boolean> card = mockCallback();
        final var error = new IllegalStateException("rejected");

        FullSynchronization.startPartialOrJoin(1008L, card, synchronization -> {
            throw error;
        });
        verify(card, times(1)).onError(error);
        assertFalse(FullSynchronization.isRunning(1008L));

        final var fullSynchronization = FullSynchronization.startOrJoin(1008L, mockCallback(), started::add);
        assertEquals("Must not wait for the failed partial synchronization", 1, started.size());
        fullSynchronization.deliverResponse(true, IResponseCallback.EMPTY_HEADERS);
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
