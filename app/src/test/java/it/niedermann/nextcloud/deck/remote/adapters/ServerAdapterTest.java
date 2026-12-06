package it.niedermann.nextcloud.deck.remote.adapters;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.time.Duration;

import it.niedermann.nextcloud.deck.model.Board;
import it.niedermann.nextcloud.deck.model.Card;
import it.niedermann.nextcloud.deck.model.Stack;
import it.niedermann.nextcloud.deck.remote.api.ApiProvider;
import it.niedermann.nextcloud.deck.remote.api.RequestHelper;
import it.niedermann.nextcloud.deck.remote.api.ResponseCallback;
import it.niedermann.nextcloud.deck.remote.helpers.util.ConnectivityUtil;

@RunWith(RobolectricTestRunner.class)
public class ServerAdapterTest {

    private RequestHelper requestHelper;
    private ServerAdapter serverAdapter;

    @Before
    public void setup() {
        requestHelper = mock(RequestHelper.class);
        serverAdapter = new ServerAdapter(RuntimeEnvironment.getApplication(), mock(ApiProvider.class), mock(ConnectivityUtil.class), requestHelper);
    }

    /**
     * The down-sync only reads, so a request the Files app never answers can safely be ended by a timeout instead of
     * letting the synchronization hang forever.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void readsWithTimeout() {
        final ResponseCallback callback = mock(ResponseCallback.class);

        serverAdapter.getBoards(callback);
        serverAdapter.getStacks(1L, callback);
        serverAdapter.getCard(1L, 2L, 3L, callback);
        serverAdapter.searchGroupMembers("group", callback);
        serverAdapter.getSingleUserData("user", callback);
        serverAdapter.getCommentsForRemoteCardId(3L, callback);

        verify(requestHelper, times(6)).request(any(), eq(callback), (Duration) notNull());
        verify(requestHelper, never()).request(any(), any());
    }

    /**
     * A request which changes something on the server may still succeed after a timeout. Reporting it as failed would
     * make the local state diverge from the server (e.g. a card created twice), so writes never get a timeout.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void writesWithoutTimeout() {
        final ResponseCallback callback = mock(ResponseCallback.class);
        final var board = new Board();
        board.setId(1L);
        final var stack = new Stack();
        stack.setId(2L);
        final var card = new Card();
        card.setId(3L);

        serverAdapter.createBoard(board, callback);
        serverAdapter.createStack(board, stack, callback);
        serverAdapter.createCard(1L, 2L, card, callback);
        serverAdapter.deleteCard(1L, 2L, card, callback);

        verify(requestHelper, times(4)).request(any(), eq(callback));
        verify(requestHelper, never()).request(any(), any(), any());
    }
}
