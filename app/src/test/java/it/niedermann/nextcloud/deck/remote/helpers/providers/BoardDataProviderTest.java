package it.niedermann.nextcloud.deck.remote.helpers.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.model.Board;
import it.niedermann.nextcloud.deck.model.Label;
import it.niedermann.nextcloud.deck.model.Stack;
import it.niedermann.nextcloud.deck.model.full.FullBoard;
import it.niedermann.nextcloud.deck.remote.api.ResponseCallback;
import it.niedermann.nextcloud.deck.remote.helpers.SyncHelper;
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

    private static final Account ACCOUNT = new Account(1L, "Test", "Peter", "example.com");

    /**
     * The initial import synchronizes the boards one after another (see SyncHelper: it waits for the step-by-step
     * callback of a board before it starts the next one). Labels and access control are synchronized without a
     * request, so they finish while the board is still starting its children. That must not release the board while
     * its stacks (and their cards, comments, ...) are still being synchronized, otherwise all boards end up being
     * synchronized in parallel again.
     */
    @Test
    public void releasesABoardOnlyAfterItsStacksHaveBeenSynchronized() {
        final var syncHelper = new FakeSyncHelper();
        final var boards = new BoardDataProvider(null, false);
        final var releasedBoards = new AtomicInteger();

        boards.goingDeeper();
        boards.goDeeper(syncHelper.mock, existingBoard(), boardFromServer(true), countingCallback(releasedBoards));

        assertEquals("Board released before its stacks have been synchronized", 0, releasedBoards.get());
        assertEquals(1, syncHelper.pendingStacks.size());

        syncHelper.finish(syncHelper.pendingStacks.get(0));

        assertEquals(1, releasedBoards.get());
    }

    /**
     * Counterpart to {@link #releasesABoardOnlyAfterItsStacksHaveBeenSynchronized()}: a board without stacks only has
     * children which finish synchronously. It must still be released, otherwise the import waits forever.
     */
    @Test
    public void releasesABoardWithoutStacksOnceAllOfItsChildrenHaveBeenStarted() {
        final var syncHelper = new FakeSyncHelper();
        final var boards = new BoardDataProvider(null, false);
        final var releasedBoards = new AtomicInteger();

        boards.goingDeeper();
        boards.goDeeper(syncHelper.mock, existingBoard(), boardFromServer(false), countingCallback(releasedBoards));

        assertEquals(1, releasedBoards.get());
    }

    /**
     * The stacks of a board can finish on their response thread while the board is still busy starting its children.
     * The board must then be released exactly once, and never before its stacks have finished.
     */
    @Test
    public void releasesABoardExactlyOnceWhenItsStacksFinishWhileItIsStartingItsChildren() throws Exception {
        final int runs = 2_000;

        for (int run = 0; run < runs; run++) {
            final var boards = new BoardDataProvider(null, false);
            final var stackFinished = new AtomicBoolean();
            final var releasedBoards = new AtomicInteger();
            final var releasedBeforeStacksFinished = new AtomicBoolean();
            final var barrier = new CyclicBarrier(2);
            final var stackThread = new BackgroundThread();

            final var syncHelper = new FakeSyncHelper(stack -> stackThread.start(() -> finishAfter(barrier, () -> {
                stackFinished.set(true);
                FakeSyncHelper.finishProvider(stack);
            })));
            final var callback = new ResponseCallback<Boolean>(ACCOUNT) {
                @Override
                public void onResponse(Boolean response, Headers headers) {
                    if (!stackFinished.get()) {
                        releasedBeforeStacksFinished.set(true);
                    }
                    releasedBoards.incrementAndGet();
                }
            };

            boards.goingDeeper();
            // The stacks are started last, so meet them right after starting them, at the end of goDeeper()
            syncHelper.afterStartingStacks = () -> finishAfter(barrier, () -> { /* let both threads race from here */ });
            boards.goDeeper(syncHelper.mock, existingBoard(), boardFromServer(true), callback);
            stackThread.join();

            assertEquals("Releases of the board in run " + run, 1, releasedBoards.get());
            assertFalse("Board released before its stacks finished in run " + run, releasedBeforeStacksFinished.get());
        }
    }

    private static ResponseCallback<Boolean> countingCallback(AtomicInteger counter) {
        return new ResponseCallback<>(ACCOUNT) {
            @Override
            public void onResponse(Boolean response, Headers headers) {
                counter.incrementAndGet();
            }
        };
    }

    private static FullBoard existingBoard() {
        final var board = new Board();
        board.setLocalId(1L);
        board.setId(1L);
        final var fullBoard = new FullBoard();
        fullBoard.setBoard(board);
        return fullBoard;
    }

    private static FullBoard boardFromServer(boolean withStacks) {
        final var board = new Board();
        board.setId(1L);
        final var fullBoard = new FullBoard();
        fullBoard.setBoard(board);
        fullBoard.setLabels(new ArrayList<>(List.of(new Label())));
        fullBoard.setParticipants(new ArrayList<>());
        fullBoard.setStacks(withStacks ? new ArrayList<>(List.of(new Stack())) : Collections.emptyList());
        return fullBoard;
    }

    /**
     * Behaves like {@link SyncHelper#doSyncFor(AbstractSyncDataProvider)} for the children of a board: every child
     * registers at its parent first. Labels and access control are synchronized without a request and finish right
     * away on the calling thread, stacks need a request and finish later (see {@link #pendingStacks}).
     */
    private static class FakeSyncHelper {
        final SyncHelper mock = mock(SyncHelper.class);
        final List<AbstractSyncDataProvider<?>> pendingStacks = new CopyOnWriteArrayList<>();
        Runnable afterStartingStacks = () -> { };

        FakeSyncHelper() {
            this(null);
        }

        FakeSyncHelper(Consumer<AbstractSyncDataProvider<?>> onStackStarted) {
            doAnswer(invocation -> {
                final AbstractSyncDataProvider<?> child = invocation.getArgument(0);
                child.registerChildInParent(child);
                if (child instanceof StackDataProvider) {
                    pendingStacks.add(child);
                    if (onStackStarted != null) {
                        onStackStarted.accept(child);
                    }
                    afterStartingStacks.run();
                } else {
                    finishProvider(child);
                }
                return null;
            }).when(mock).doSyncFor(any());
        }

        void finish(AbstractSyncDataProvider<?> provider) {
            pendingStacks.remove(provider);
            finishProvider(provider);
        }

        /**
         * Like {@link SyncHelper} once the response of a provider has been handled and it has no children.
         */
        @SuppressWarnings("unchecked")
        static void finishProvider(AbstractSyncDataProvider<?> provider) {
            final ResponseCallback<Boolean> syncCallback = mock(ResponseCallback.class);
            provider.goingDeeper();
            provider.doneGoingDeeper(syncCallback, true);
        }
    }

    private static class BackgroundThread {
        private volatile Thread thread;

        void start(Runnable runnable) {
            thread = new Thread(runnable);
            thread.start();
        }

        void join() throws InterruptedException {
            final var t = thread;
            if (t != null) {
                t.join(TimeUnit.SECONDS.toMillis(5));
            }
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
