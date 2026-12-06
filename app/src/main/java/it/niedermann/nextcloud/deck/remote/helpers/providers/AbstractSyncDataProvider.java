package it.niedermann.nextcloud.deck.remote.helpers.providers;

import androidx.annotation.Nullable;

import com.nextcloud.android.sso.api.EmptyResponse;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import it.niedermann.nextcloud.deck.DeckLog;
import it.niedermann.nextcloud.deck.database.DataBaseAdapter;
import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.model.interfaces.IRemoteEntity;
import it.niedermann.nextcloud.deck.remote.adapters.ServerAdapter;
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback;
import it.niedermann.nextcloud.deck.remote.api.ResponseCallback;
import it.niedermann.nextcloud.deck.remote.helpers.SyncHelper;

public abstract class AbstractSyncDataProvider<T extends IRemoteEntity> {

    @Nullable
    protected final AbstractSyncDataProvider<?> parent;
    /**
     * Children are added and removed from many request callback threads at once. Every access to {@link #children}
     * and {@link #stillGoingDeeper}, including the "all done?" check, must hold this lock; otherwise a lost
     * remove leaves a child behind forever and the sync never reports this provider as done.
     */
    private final Object childrenLock = new Object();
    protected final List<AbstractSyncDataProvider<?>> children = new ArrayList<>();
    protected boolean stillGoingDeeper = false;

    public AbstractSyncDataProvider(@Nullable AbstractSyncDataProvider<?> parent) {
        this.parent = parent;
    }

    public void registerChildInParent(AbstractSyncDataProvider<?> child) {
        if (parent != null) {
            parent.addChild(child);
        }
    }

    public void handleDeletes(ServerAdapter serverAdapter, DataBaseAdapter dataBaseAdapter, long accountId, List<T> entitiesFromServer) {
        // do nothing as a default.
    }

    /**
     * Searches each entry of <code>listB</code> in list <code>listA</code> and returns the missing ones
     *
     * @param listA List
     * @param listB List
     * @return all entries of <code>listB</code> missing in <code>listA</code>
     */
    public static <T extends IRemoteEntity> List<T> findDelta(List<T> listA, List<T> listB) {
        List<T> delta = new ArrayList<>();
        for (T b : listB) {
            if (b == null) {
                DeckLog.error("Entry in listB is null! skipping...");
                continue;
            }
            boolean found = false;
            for (T a : listA) {
                if (a == null) {
                    DeckLog.error("Entry in listA is null! skipping...");
                    continue;
                }
                if ((a.getLocalId() != null && b.getLocalId() != null ? (a.getLocalId().equals(b.getLocalId()))
                        : a.getId().equals(b.getId())) && b.getAccountId() == a.getAccountId()) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                delta.add(b);
            }
        }
        return delta;
    }

    public void addChild(AbstractSyncDataProvider<?> child) {
        synchronized (childrenLock) {
            children.add(child);
        }
    }

    @SuppressWarnings("UnnecessaryReturnStatement")
    public void getAllFromServer(ServerAdapter serverAdapter, long accountId, ResponseCallback<List<T>> responder, Instant lastSync) {
        return;
    }

    public void getAllFromServer(ServerAdapter serverAdapter, DataBaseAdapter dataBaseAdapter, long accountId, ResponseCallback<List<T>> responder, Instant lastSync) {
        // Overridden, because we also need the DB-Adapter at some points here (see ACL data provider)
        getAllFromServer(serverAdapter, accountId, responder, lastSync);
    }

    public abstract T getSingleFromDB(DataBaseAdapter dataBaseAdapter, long accountId, T entity);

    public abstract long createInDB(DataBaseAdapter dataBaseAdapter, long accountId, T b);

    public void updateInDB(DataBaseAdapter dataBaseAdapter, long accountId, T t) {
        updateInDB(dataBaseAdapter, accountId, t, true);
    }

    public abstract void updateInDB(DataBaseAdapter dataBaseAdapter, long accountId, T t, boolean setStatus);

    public abstract void deleteInDB(DataBaseAdapter dataBaseAdapter, long accountId, T t);

    public void deletePhysicallyInDB(DataBaseAdapter dataBaseAdapter, long accountId, T t) {
        deleteInDB(dataBaseAdapter, accountId, t);
    }

    public void goDeeper(SyncHelper syncHelper, T existingEntity, T entityFromServer, ResponseCallback<Boolean> callback) {
        childDone(this, callback, true);
    }

    public abstract void createOnServer(ServerAdapter serverAdapter, DataBaseAdapter dataBaseAdapter, long accountId, ResponseCallback<T> responder, T entity);

    public abstract void updateOnServer(ServerAdapter serverAdapter, DataBaseAdapter dataBaseAdapter, long accountId, ResponseCallback<T> callback, T entity);

    public abstract void deleteOnServer(ServerAdapter serverAdapter, long accountId, ResponseCallback<EmptyResponse> callback, T entity, DataBaseAdapter dataBaseAdapter);

    public final void childDone(AbstractSyncDataProvider<?> child, ResponseCallback<Boolean> responseCallback, boolean syncChangedSomething) {
        final boolean noChildrenLeft;
        final boolean allDone;
        synchronized (childrenLock) {
            removeChild(child);
            noChildrenLeft = children.isEmpty();
            allDone = !stillGoingDeeper && noChildrenLeft;
        }
        // Notify outside the lock, so that parent and child locks are never held at the same time.
        if (allDone) {
            if (parent != null) {
                parent.childDone(this, responseCallback, syncChangedSomething);
            } else {
                responseCallback.onResponse(syncChangedSomething, IResponseCallback.EMPTY_HEADERS);
            }
        } else if (noChildrenLeft) {
            onAllChildrenDoneWhileGoingDeeper(responseCallback, syncChangedSomething);
        }
    }

    /**
     * Called (outside of the lock) when the last child has finished, but this provider is still handling the response
     * of its own request, so it is not done yet. Does nothing by default.
     */
    protected void onAllChildrenDoneWhileGoingDeeper(ResponseCallback<Boolean> responseCallback, boolean syncChangedSomething) {
        // do nothing as a default.
    }

    /**
     * @return {@code true} if at least one child of this provider has not finished yet
     */
    protected boolean hasChildren() {
        synchronized (childrenLock) {
            return !children.isEmpty();
        }
    }

    protected boolean removeChild(AbstractSyncDataProvider<?> child) {
        synchronized (childrenLock) {
            return children.remove(child);
        }
    }

    public void doneGoingDeeper(ResponseCallback<Boolean> responseCallback, boolean syncChangedSomething) {
        synchronized (childrenLock) {
            stillGoingDeeper = false;
        }
        childDone(this, responseCallback, syncChangedSomething);
    }

    public void goingDeeper() {
        synchronized (childrenLock) {
            stillGoingDeeper = true;
        }
    }

    /**
     * @return {@code true} while this provider is still handling the response of its own request or is waiting for at
     * least one of its children to finish. A provider which failed or has not received its response yet is not in progress.
     */
    public boolean isInProgress() {
        synchronized (childrenLock) {
            return stillGoingDeeper || !children.isEmpty();
        }
    }

    public abstract List<T> getAllChangedFromDB(DataBaseAdapter dataBaseAdapter, long accountId, Instant lastSync);

    public void goDeeperForUpSync(SyncHelper syncHelper, ServerAdapter serverAdapter, DataBaseAdapter dataBaseAdapter, ResponseCallback<Boolean> callback) {
        //do nothing
    }

    public void onError(ResponseCallback<Boolean> responseCallback) {
        if (parent != null) {
            parent.childDone(this, responseCallback, false);
        }
    }

    public T applyUpdatesFromRemote(T localEntity, T remoteEntity, Long accountId) {
        return remoteEntity;
    }

    public void onInsertFailed(DataBaseAdapter dataBaseAdapter, RuntimeException cause, Account account, long accountId, List<T> response, T entityFromServer) {
        throw cause;
    }
}
