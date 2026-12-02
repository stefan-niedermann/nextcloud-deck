package it.niedermann.nextcloud.deck.remote.helpers.providers;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.remote.api.ResponseCallback;
import okhttp3.Headers;

@RunWith(RobolectricTestRunner.class)
public class BoardDataProviderTest {

    /**
     * The last children of the boards finish on different response threads at the same time. Exactly one of them must
     * see that all children are done, otherwise the whole sync is reported as finished twice.
     */
    @Test
    public void reportsTheSyncAsFinishedExactlyOnceWhenTheLastChildrenFinishConcurrently() throws Exception {
        final var account = new Account(1L, "Test", "Peter", "example.com");
        final int runs = 2_000;

        for (int run = 0; run < runs; run++) {
            final var finished = new AtomicInteger();
            final var callback = new ResponseCallback<Boolean>(account) {
                @Override
                public void onResponse(Boolean response, Headers headers) {
                    finished.incrementAndGet();
                }
            };
            final var root = new BoardDataProvider();
            final AbstractSyncDataProvider<?> first = mock(AbstractSyncDataProvider.class);
            final AbstractSyncDataProvider<?> second = mock(AbstractSyncDataProvider.class);

            root.goingDeeper();
            root.addChild(first);
            root.addChild(second);
            // All boards have been handled, only the two children are still running
            root.doneGoingDeeper(callback, true);

            final var barrier = new CyclicBarrier(2);
            final var firstThread = new Thread(() -> finishAfter(barrier, () -> root.childDone(first, callback, true)));
            final var secondThread = new Thread(() -> finishAfter(barrier, () -> root.childDone(second, callback, true)));
            firstThread.start();
            secondThread.start();
            firstThread.join(TimeUnit.SECONDS.toMillis(5));
            secondThread.join(TimeUnit.SECONDS.toMillis(5));

            assertEquals("Finished reports in run " + run, 1, finished.get());
        }
    }

    private static void finishAfter(CyclicBarrier barrier, Runnable runnable) {
        try {
            barrier.await(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        runnable.run();
    }
}
