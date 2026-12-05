package it.niedermann.nextcloud.deck.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.accounts.NetworkErrorException;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.MutableLiveData;
import androidx.test.core.app.ApplicationProvider;

import com.google.common.util.concurrent.MoreExecutors;
import com.nextcloud.android.sso.exceptions.NextcloudHttpRequestFailedException;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.robolectric.RobolectricTestRunner;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;

import it.niedermann.nextcloud.deck.TestUtil;
import it.niedermann.nextcloud.deck.database.DataBaseAdapter;
import it.niedermann.nextcloud.deck.exceptions.OfflineException;
import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.model.Board;
import it.niedermann.nextcloud.deck.model.Card;
import it.niedermann.nextcloud.deck.model.Stack;
import it.niedermann.nextcloud.deck.model.full.FullBoard;
import it.niedermann.nextcloud.deck.model.full.FullStack;
import it.niedermann.nextcloud.deck.model.interfaces.IRemoteEntity;
import it.niedermann.nextcloud.deck.model.ocs.Capabilities;
import it.niedermann.nextcloud.deck.model.ocs.Version;
import it.niedermann.nextcloud.deck.remote.adapters.ServerAdapter;
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback;
import it.niedermann.nextcloud.deck.remote.api.LastSyncUtil;
import it.niedermann.nextcloud.deck.remote.api.ResponseCallback;
import it.niedermann.nextcloud.deck.remote.helpers.SyncHelper;
import it.niedermann.nextcloud.deck.remote.helpers.providers.AbstractSyncDataProvider;
import it.niedermann.nextcloud.deck.remote.helpers.providers.CardDataProvider;
import it.niedermann.nextcloud.deck.remote.helpers.providers.StackDataProvider;
import it.niedermann.nextcloud.deck.remote.helpers.util.ConnectivityUtil;
import okhttp3.Headers;

@RunWith(RobolectricTestRunner.class)
public class SyncRepositoryTest {

    @Rule
    public InstantTaskExecutorRule instantTaskExecutorRule = new InstantTaskExecutorRule();

    private final Context context = ApplicationProvider.getApplicationContext();
    private final ServerAdapter serverAdapter = mock(ServerAdapter.class);
    private final DataBaseAdapter dataBaseAdapter = mock(DataBaseAdapter.class);
    private final SyncHelper.Factory syncHelperFactory = mock(SyncHelper.Factory.class);
    private final ConnectivityUtil connectivityUtil = mock(ConnectivityUtil.class);

    private SyncRepository syncRepository;

    @Before
    public void setup() {
        when(dataBaseAdapter.getCurrentAccountId$()).thenReturn(new MutableLiveData<>());
        syncRepository = new SyncRepository(context, serverAdapter, connectivityUtil, syncHelperFactory, dataBaseAdapter, MoreExecutors.newDirectExecutorService());
    }

    @Test
    public void testHasAccounts() throws InterruptedException {
        when(dataBaseAdapter.hasAccounts()).thenReturn(new MutableLiveData<>(true));
        final var hasAccountsPositive = syncRepository.hasAccounts();
        assertTrue(TestUtil.getOrAwaitValue(hasAccountsPositive));
        verify(dataBaseAdapter, times(1)).hasAccounts();

        reset(dataBaseAdapter);

        when(dataBaseAdapter.hasAccounts()).thenReturn(new MutableLiveData<>(false));
        final var hasAccountsNegative = syncRepository.hasAccounts();
        assertFalse(TestUtil.getOrAwaitValue(hasAccountsNegative));
        verify(dataBaseAdapter, times(1)).hasAccounts();
    }

    @Test
    public void testReadAccount() throws InterruptedException {
        final var account = new Account();
        account.setId(5L);
        account.setName("text@example.com");

        when(dataBaseAdapter.readAccount(5)).thenReturn(new MutableLiveData<>(account));
        assertEquals(account, TestUtil.getOrAwaitValue(syncRepository.readAccount(5)));
        verify(dataBaseAdapter, times(1)).readAccount(5);

        reset(dataBaseAdapter);

        when(dataBaseAdapter.readAccount("test@example.com")).thenReturn(new MutableLiveData<>(account));
        assertEquals(account, TestUtil.getOrAwaitValue(syncRepository.readAccount("test@example.com")));
        verify(dataBaseAdapter, times(1)).readAccount("test@example.com");

        reset(dataBaseAdapter);

        when(dataBaseAdapter.readAccount(5)).thenReturn(new MutableLiveData<>(null));
        assertNull(TestUtil.getOrAwaitValue(syncRepository.readAccount(5)));
        verify(dataBaseAdapter, times(1)).readAccount(5);

        reset(dataBaseAdapter);

        when(dataBaseAdapter.readAccount("test@example.com")).thenReturn(new MutableLiveData<>(null));
        assertNull(TestUtil.getOrAwaitValue(syncRepository.readAccount("test@example.com")));
        verify(dataBaseAdapter, times(1)).readAccount("test@example.com");
    }

    @Test
    public void testDeleteAccount() {
        doNothing().when(dataBaseAdapter).deleteAccount(anyLong());
        syncRepository.deleteAccount(1337L);
        verify(dataBaseAdapter, times(1)).deleteAccount(1337L);
    }

    /**
     * When {@link SyncRepository#synchronizeBoard(long, ResponseCallback)} is triggered, it should
     * trigger a {@link SyncHelper#doSyncFor(AbstractSyncDataProvider)} and pass its result to the given
     * {@link ResponseCallback}.
     * {@link OfflineException} should be caught and passed to the {@link ResponseCallback}
     */
    @Test
    public void testSynchronizeBoard() {
        final var syncHelper = mock(SyncHelper.class);

        when(dataBaseAdapter.getFullBoardByLocalIdDirectly(anyLong(), anyLong())).thenReturn(new FullBoard());
        when(syncHelper.setResponseCallback(any())).thenReturn(syncHelper);
        doNothing().when(syncHelper).doSyncFor(any());
        when(syncHelperFactory.create(any(), any(), any())).thenReturn(syncHelper);

        final var responseCallback = spy(new ResponseCallback<Boolean>(new Account(1L)) {
            @Override
            public void onResponse(Boolean response, Headers headers) {

            }
        });

        syncRepository.synchronizeBoard(1L, responseCallback);

        final var syncHelperCallback = ArgumentCaptor.forClass(ResponseCallback.class);
        verify(syncHelper, times(1)).setResponseCallback(syncHelperCallback.capture());
        verify(syncHelper, times(1)).doSyncFor(any(StackDataProvider.class));
        //noinspection unchecked
        syncHelperCallback.getValue().onResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(responseCallback, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);

        doThrow(OfflineException.class).when(syncHelper).doSyncFor(any());

        syncRepository.synchronizeBoard(1L, responseCallback);

        verify(responseCallback, times(1)).onError(any(OfflineException.class));
    }

    @Test
    public void testSynchronizeCard() {
        final var syncHelper = mock(SyncHelper.class);
        final var fullStack = new FullStack();
        fullStack.setStack(new Stack("Test", 1L));

        when(dataBaseAdapter.getFullStackByLocalIdDirectly(anyLong())).thenReturn(fullStack);
        when(dataBaseAdapter.getBoardByLocalIdDirectly(anyLong())).thenReturn(new Board());
        when(syncHelper.setResponseCallback(any())).thenReturn(syncHelper);
        doNothing().when(syncHelper).doSyncFor(any());
        when(syncHelperFactory.create(any(), any(), any())).thenReturn(syncHelper);

        final var responseCallback = spy(new ResponseCallback<Boolean>(new Account(1L)) {
            @Override
            public void onResponse(Boolean response, Headers headers) {

            }
        });

        final var card = new Card();
        card.setStackId(5000L);

        syncRepository.synchronizeCard(responseCallback, card);

        final var syncHelperCallback = ArgumentCaptor.forClass(ResponseCallback.class);
        verify(syncHelper, times(1)).setResponseCallback(syncHelperCallback.capture());
        verify(syncHelper, times(1)).doSyncFor(any(CardDataProvider.class));
        //noinspection unchecked
        syncHelperCallback.getValue().onResponse(true, IResponseCallback.EMPTY_HEADERS);
        verify(responseCallback, times(1)).onResponse(true, IResponseCallback.EMPTY_HEADERS);

        doThrow(OfflineException.class).when(syncHelper).doSyncFor(any());

        syncRepository.synchronizeCard(responseCallback, card);

        verify(responseCallback, times(1)).onError(any(OfflineException.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testCreateAccountWithSuccessfulFirstBoardCall() {
        final var account = new Account(1337L, "Test", "Peter", "example.com");
        final var callback = mock(IResponseCallback.class);
        when(dataBaseAdapter.createAccountDirectly(any(Account.class))).thenReturn(account);
        doAnswer(invocation -> {
            ((ResponseCallback<List<FullBoard>>) invocation.getArgument(0))
                    .onResponse(Collections.emptyList(), IResponseCallback.EMPTY_HEADERS);
            return null;
        }).when(serverAdapter).getBoards(any());

        syncRepository.createAccount(account, callback);
        verify(dataBaseAdapter, times(1)).createAccountDirectly(account);
        verify(callback, times(1)).onResponse(account, IResponseCallback.EMPTY_HEADERS);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testCreateAccountWithFailingFirstBoardCall() {
        final var account = new Account(1337L, "Test", "Peter", "example.com");
        final var callback = mock(IResponseCallback.class);
        when(dataBaseAdapter.createAccountDirectly(any(Account.class))).thenReturn(account);
        doAnswer(invocation -> {
            ((ResponseCallback<Capabilities>) invocation.getArgument(0))
                    .onError(new NextcloudHttpRequestFailedException(ApplicationProvider.getApplicationContext(), 404, new RuntimeException()));
            return null;
        }).when(serverAdapter).getBoards(any());

        syncRepository.createAccount(account, callback);
        verify(dataBaseAdapter, times(1)).createAccountDirectly(account);
        verify(callback, times(1)).onResponse(account, IResponseCallback.EMPTY_HEADERS);
    }

    @Test
    public void testReadAccountDirectly() {
        final var account = new Account(1337L, "Test", "Peter", "example.com");
        when(dataBaseAdapter.readAccountDirectly(1337L)).thenReturn(account);
        assertEquals(account, syncRepository.readAccountDirectly(1337L));
    }

    @Test
    public void testReadAccounts() throws InterruptedException {
        final var accounts = Collections.singletonList(new Account(1337L, "Test", "Peter", "example.com"));
        final var wrappedAccounts = new MutableLiveData<List<Account>>();
        wrappedAccounts.setValue(accounts);
        when(dataBaseAdapter.readAccounts()).thenReturn(wrappedAccounts);

        final var result = TestUtil.getOrAwaitValue(syncRepository.readAccounts());

        verify(dataBaseAdapter, times(1)).readAccounts();
        assertEquals(1, result.size());
    }

    @Test
    public void testReadAccountsDirectly() {
        final var accounts = Collections.singletonList(new Account(1337L, "Test", "Peter", "example.com"));
        when(dataBaseAdapter.getAllAccountsDirectly()).thenReturn(accounts);
        assertEquals(1, syncRepository.readAccountsDirectly().size());
    }

    @Test
    public void testRefreshCapabilities() throws ExecutionException, InterruptedException {
        final var account = new Account(1337L, "Test", "Peter", "example.com");
        account.setEtag("This-Is-The-Old_ETag");
        final var serverResponse = new Capabilities();
        serverResponse.setDeckVersion(Version.of("1.0.0"));
        final var headers = Headers.of("ETag", "New-ETag");
        when(dataBaseAdapter.getAccountByIdDirectly(anyLong())).thenReturn(account);

        // Happy path

        doAnswer(invocation -> {
            assertEquals("The old eTag must be passed to the " + ServerAdapter.class.getSimpleName(),
                    "This-Is-The-Old_ETag", invocation.getArgument(0));
            //noinspection unchecked
            ((ResponseCallback<Capabilities>) invocation.getArgument(1))
                    .onResponse(serverResponse, headers);
            return null;
        }).when(serverAdapter).getCapabilities(anyString(), any());

        syncRepository.refreshCapabilities(new ResponseCallback<>(account) {
            @Override
            public void onResponse(Capabilities response, Headers headers) {
                assertEquals("Capabilities from server must be returned to the original callback",
                        Version.of("1.0.0"), response.getDeckVersion());
                verify(dataBaseAdapter).updateAccount(argThat(account -> "New-ETag".equals(account.getEtag())));
            }

            @Override
            public void onError(Throwable throwable) {
                fail(throwable.getMessage());
            }
        }).get();


        // HTTP 304 - Not modified

        account.setMaintenanceEnabled(true);
        doAnswer(invocation -> {
            //noinspection unchecked
            ((ResponseCallback<Capabilities>) invocation.getArgument(1))
                    .onError(new NextcloudHttpRequestFailedException(ApplicationProvider.getApplicationContext(), 304, new RuntimeException()));
            return null;
        }).when(serverAdapter).getCapabilities(anyString(), any());

        syncRepository.refreshCapabilities(new ResponseCallback<>(account) {
            @Override
            public void onResponse(Capabilities response, Headers headers) {
                assertEquals("Capabilities from server must be returned to the original callback",
                        Version.of("1.0.0"), response.getDeckVersion());
                assertFalse("The maintenance mode must be turned off after a HTTP 304 to avoid stucking \"offline\" and start a real request the next time - the maintenance mode might be off the next time.",
                        account.isMaintenanceEnabled());
                verify(dataBaseAdapter).updateAccount(argThat(account -> "This-Is-The-Old_ETag".equals(account.getEtag())));
            }

            @Override
            public void onError(Throwable throwable) {
                fail("HTTP 304 means nothing has been modified - This is not an error.");
            }
        }).get();


        // HTTP 500 - Server error

        doAnswer(invocation -> {
            //noinspection unchecked
            ((ResponseCallback<Capabilities>) invocation.getArgument(1))
                    .onError(new NextcloudHttpRequestFailedException(ApplicationProvider.getApplicationContext(), 500, new RuntimeException()));
            return null;
        }).when(serverAdapter).getCapabilities(anyString(), any());

        syncRepository.refreshCapabilities(new ResponseCallback<>(account) {
            @Override
            public void onResponse(Capabilities response, Headers headers) {
                fail("In case of an HTTP 500 the callback must not be responded successfully.");
            }

            @Override
            public void onError(Throwable throwable) {
                assertEquals(NextcloudHttpRequestFailedException.class, throwable.getClass());
                assertEquals(500, ((NextcloudHttpRequestFailedException) throwable).getStatusCode());
            }
        }).get();


        // HTTP 503 - Maintenance mode

        doAnswer(invocation -> {
            //noinspection unchecked
            ((ResponseCallback<Capabilities>) invocation.getArgument(1))
                    .onError(new NextcloudHttpRequestFailedException(ApplicationProvider.getApplicationContext(), 503, new RuntimeException("{\"ocs\": {\"meta\": {\"statuscode\": 503}, \"data\": {\"version\": {\"major\": 20, \"minor\": 0, \"patch\": 1}}}}")));
            return null;
        }).when(serverAdapter).getCapabilities(anyString(), any());

        syncRepository.refreshCapabilities(new ResponseCallback<>(account) {
            @Override
            public void onResponse(Capabilities response, Headers headers) {
                assertEquals(Version.of("20.0.1"), response.getNextcloudVersion());
            }

            @Override
            public void onError(Throwable throwable) {
                fail("Enabled maintenance mode should still return the capabilities");
            }
        }).get();


        // Anything else went wrong during the request

        doAnswer(invocation -> {
            //noinspection unchecked
            ((ResponseCallback<Capabilities>) invocation.getArgument(1))
                    .onError(new NetworkErrorException());
            return null;
        }).when(serverAdapter).getCapabilities(anyString(), any());

        syncRepository.refreshCapabilities(new ResponseCallback<>(account) {
            @Override
            public void onResponse(Capabilities response, Headers headers) {
                fail("In case of any other exception the callback must not be responded successfully.");
            }

            @Override
            public void onError(Throwable throwable) {
                assertEquals(NetworkErrorException.class, throwable.getClass());
            }
        }).get();


        // No network available

        doThrow(new OfflineException()).when(serverAdapter).getCapabilities(anyString(), any());

        syncRepository.refreshCapabilities(new ResponseCallback<>(account) {
            @Override
            public void onResponse(Capabilities response, Headers headers) {
                fail("In case of an " + OfflineException.class.getSimpleName() + " the callback must not be responded successfully.");
            }

            @Override
            public void onError(Throwable throwable) {
                assertEquals(OfflineException.class, throwable.getClass());
            }
        }).get();
    }

    @Test
    public void testSynchronize() {
        final var syncManagerSpy = spy(syncRepository);

        LastSyncUtil.init(ApplicationProvider.getApplicationContext());
        final var account = new Account(1337L, "Test", "Peter", "example.com");
        final var capabilities = new Capabilities();
        capabilities.setDeckVersion(Version.minimumSupported());
        // Act as if refreshing capabilities is always successful
        doAnswer((invocation -> {
            //noinspection unchecked
            ((IResponseCallback<Capabilities>) invocation.getArgument(0)).onResponse(capabilities, IResponseCallback.EMPTY_HEADERS);
            return null;
        })).when(syncManagerSpy).refreshCapabilities(any());

        // Actual method invocation
        final var finalCallback = spy(new ResponseCallback<Boolean>(account) {
            @Override
            public void onResponse(Boolean response, Headers headers) {
            }
        });


        // Happy path

        final var syncHelper_positive = new SyncHelperMock(true);
        when(syncHelperFactory.create(any(), any(), any())).thenReturn(syncHelper_positive);

        syncManagerSpy.synchronize(finalCallback);

        verify(finalCallback, times(1)).onResponse(any(), any(Headers.class));


        // Bad paths

        final var syncHelper_negative = new SyncHelperMock(false);
        when(syncHelperFactory.create(any(), any(), any())).thenReturn(syncHelper_negative);

        syncManagerSpy.synchronize(finalCallback);

        verify(finalCallback, times(1)).onError(any());
    }

    /**
     * The account import deletes the account when {@link SyncRepository#synchronize(ResponseCallback)} reports an error.
     * A single failed request (e.g. HTTP 429 for the comments of one card) must therefore not be reported while the
     * down-sync of all other entities is still running and writing into this account, otherwise the next insert fails
     * with a FOREIGN KEY constraint violation (see #1724).
     */
    @Test
    public void testSynchronizeReportsPartialErrorsOnlyAfterTheDownSyncHasFinished() {
        final var syncManagerSpy = spyWithSuccessfulCapabilities();
        final var account = new Account(4711L, "Partial", "Peter", "example.com");
        final var syncHelper = new ControllableSyncHelper();
        when(syncHelperFactory.create(any(), any(), any())).thenReturn(syncHelper);
        final var finalCallback = spy(new ResponseCallback<Boolean>(account) {
            @Override
            public void onResponse(Boolean response, Headers headers) {
            }
        });

        syncManagerSpy.synchronize(finalCallback);

        // The boards have been fetched, the down-sync of their content is running
        syncHelper.rootProvider.goingDeeper();
        // One request fails, all other ones are still running
        syncHelper.callback.onError(new RuntimeException("HTTP 429"));

        verify(finalCallback, never()).onError(any());
        verify(finalCallback, never()).onResponse(any(), any());

        // The down-sync of all other entities finishes
        syncHelper.rootProvider.doneGoingDeeper(syncHelper.callback, true);

        verify(finalCallback, times(1)).onError(any());
        verify(finalCallback, never()).onResponse(any(), any());
    }

    /**
     * Two full synchronizations of the same account interleave their check-then-insert sequences, which leads to
     * UNIQUE and FOREIGN KEY constraint violations. Asking for a second one while one is running must therefore
     * attach to the running one.
     */
    @Test
    public void testSynchronizeDoesNotRunTwoFullSynchronizationsOfTheSameAccountAtOnce() {
        final var syncManagerSpy = spyWithSuccessfulCapabilities();
        final var account = new Account(4712L, "Concurrent", "Peter", "example.com");
        final var syncHelper = new ControllableSyncHelper();
        when(syncHelperFactory.create(any(), any(), any())).thenReturn(syncHelper);
        final var first = spy(new ResponseCallback<Boolean>(account) {
            @Override
            public void onResponse(Boolean response, Headers headers) {
            }
        });
        final var second = spy(new ResponseCallback<Boolean>(account) {
            @Override
            public void onResponse(Boolean response, Headers headers) {
            }
        });

        final var progressOfFirst = syncManagerSpy.synchronize(first);
        final var progressOfSecond = syncManagerSpy.synchronize(second);

        assertSame(progressOfFirst, progressOfSecond);
        assertEquals(1, syncHelper.downSyncs);

        syncHelper.rootProvider.goingDeeper();
        syncHelper.rootProvider.doneGoingDeeper(syncHelper.callback, true);

        verify(first, times(1)).onResponse(any(), any());
        verify(second, times(1)).onResponse(any(), any());

        // Once it has finished, a new one can be started
        syncManagerSpy.synchronize(first);
        assertEquals(2, syncHelper.downSyncs);
        syncHelper.rootProvider.goingDeeper();
        syncHelper.rootProvider.doneGoingDeeper(syncHelper.callback, true);
        verify(first, times(2)).onResponse(any(), any());
    }

    /**
     * A card synchronization (e.g. for a push notification) handles the same cards as a full synchronization which is
     * running at the same time. It must not run in parallel, but get the result of the full synchronization.
     */
    @Test
    public void testSynchronizeCardWhileAFullSynchronizationIsRunningGetsItsResult() {
        final var syncManagerSpy = spyWithSuccessfulCapabilities();
        final var account = new Account(4713L, "Card", "Peter", "example.com");
        final var syncHelper = new ControllableSyncHelper();
        when(syncHelperFactory.create(any(), any(), any())).thenReturn(syncHelper);
        final var fullStack = new FullStack();
        fullStack.setStack(new Stack("Test", 1L));
        when(dataBaseAdapter.getFullStackByLocalIdDirectly(anyLong())).thenReturn(fullStack);
        when(dataBaseAdapter.getBoardByLocalIdDirectly(anyLong())).thenReturn(new Board());
        final var card = new Card();
        card.setStackId(5000L);
        final var fullCallback = spy(new ResponseCallback<Boolean>(account) {
            @Override
            public void onResponse(Boolean response, Headers headers) {
            }
        });
        final var cardCallback = spy(new ResponseCallback<Boolean>(account) {
            @Override
            public void onResponse(Boolean response, Headers headers) {
            }
        });

        syncManagerSpy.synchronize(fullCallback);
        syncManagerSpy.synchronizeCard(cardCallback, card);

        assertEquals("No down-sync for the card must run in parallel", 1, syncHelper.downSyncs);

        syncHelper.rootProvider.goingDeeper();
        syncHelper.rootProvider.doneGoingDeeper(syncHelper.callback, true);

        verify(fullCallback, times(1)).onResponse(any(), any());
        verify(cardCallback, times(1)).onResponse(any(), any());
    }

    private SyncRepository spyWithSuccessfulCapabilities() {
        final var syncManagerSpy = spy(syncRepository);
        LastSyncUtil.init(ApplicationProvider.getApplicationContext());
        final var capabilities = new Capabilities();
        capabilities.setDeckVersion(Version.minimumSupported());
        doAnswer((invocation -> {
            //noinspection unchecked
            ((IResponseCallback<Capabilities>) invocation.getArgument(0)).onResponse(capabilities, IResponseCallback.EMPTY_HEADERS);
            return null;
        })).when(syncManagerSpy).refreshCapabilities(any());
        return syncManagerSpy;
    }

    /**
     * A {@link SyncHelper} which remembers the root provider of the down-sync, so a test can decide when (and how) it
     * finishes. The up-sync responds directly.
     */
    private class ControllableSyncHelper extends SyncHelper {
        private ResponseCallback<Boolean> callback;
        private AbstractSyncDataProvider<?> rootProvider;
        private int downSyncs = 0;

        private ControllableSyncHelper() {
            super(serverAdapter, dataBaseAdapter, Instant.now());
        }

        @Override
        public SyncHelper setResponseCallback(@NonNull ResponseCallback<Boolean> callback) {
            this.callback = callback;
            return this;
        }

        @Override
        public <T extends IRemoteEntity> void doSyncFor(@NonNull AbstractSyncDataProvider<T> provider, boolean parallel) {
            downSyncs++;
            rootProvider = provider;
        }

        @Override
        public <T extends IRemoteEntity> void doUpSyncFor(@NonNull AbstractSyncDataProvider<T> provider) {
            callback.onResponse(true, IResponseCallback.EMPTY_HEADERS);
        }
    }

    /**
     * A simple {@link SyncHelper} implementation which directly responds to sync requests
     */
    private class SyncHelperMock extends SyncHelper {
        private IResponseCallback<Boolean> cb;
        private final boolean success;

        private SyncHelperMock(boolean success) {
            super(serverAdapter, dataBaseAdapter, Instant.now());
            this.success = success;
        }

        @Override
        public SyncHelper setResponseCallback(@NonNull ResponseCallback<Boolean> callback) {
            this.cb = callback;
            return this;
        }

        @Override
        public <T extends IRemoteEntity> void doSyncFor(@NonNull AbstractSyncDataProvider<T> provider, boolean parallel) {
            if (success) {
                cb.onResponse(true, IResponseCallback.EMPTY_HEADERS);
            } else {
                cb.onError(new RuntimeException("Bad path mocking"));
            }
        }

        @Override
        public <T extends IRemoteEntity> void doUpSyncFor(@NonNull AbstractSyncDataProvider<T> provider) {
            if (success) {
                cb.onResponse(true, IResponseCallback.EMPTY_HEADERS);
            } else {
                cb.onError(new RuntimeException("Bad path mocking"));
            }
        }
    }
}
