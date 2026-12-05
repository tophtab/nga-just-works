package sp.phone.task;

import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import com.justwent.androidnga.bu.UserManager;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.http.OnHttpCallBack;
import sp.phone.common.User;
import sp.phone.common.UserManagerImpl;
import sp.phone.mvp.model.entity.SubBoard;

/** Main-thread, process-local single-write owner, not an Android service or persistent queue. */
public final class SubBoardSubscriptionOperations {
    private static final SubBoardSubscriptionOperations INSTANCE = new SubBoardSubscriptionOperations();

    public interface Observer { void onSubscriptionsChanged(boolean saved); }

    /** Immutable account identity. Credentials stay in memory, never in results or logs. */
    public static final class Session {
        private final long epoch;
        private final boolean selected;
        private final String uid, cid;
        private Session(long epoch, boolean selected, String uid, String cid) {
            this.epoch = epoch;
            this.selected = selected;
            this.uid = uid;
            this.cid = cid;
        }
        public String resultToken() { return Long.toString(epoch); }
        @Override public String toString() { return "SubBoardSubscriptionSession(redacted)"; }
    }

    /** No bean, request, view, fragment, activity or callback in an entry. */
    private static final class Entry {
        boolean confirmed, target;
        SubBoardSubscriptionState.Change token;
        Entry(boolean confirmed) { this.confirmed = confirmed; target = confirmed; }
    }

    private static final class Key {
        final Session session;
        final int parent, type, fid, stid;
        final String tid, parentFid;
        Key(Session session, int parent, SubBoard board) {
            this.session = session;
            this.parent = parent;
            type = board.getType();
            fid = board.getFid();
            stid = board.getStid();
            tid = board.getTidStr();
            parentFid = board.getParentFidStr();
        }
        @Override public boolean equals(Object value) {
            if (!(value instanceof Key)) return false;
            Key other = (Key) value;
            return session == other.session && parent == other.parent && type == other.type
                    && fid == other.fid && stid == other.stid && Objects.equals(tid, other.tid)
                    && Objects.equals(parentFid, other.parentFid);
        }
        @Override public int hashCode() {
            return Objects.hash(System.identityHashCode(session), parent, type, fid, stid, tid, parentFid);
        }
    }

    private static final class Registration {
        final Session session;
        final int parent;
        final WeakReference<Observer> observer;
        Registration(Session session, int parent, Observer observer) {
            this.session = session;
            this.parent = parent;
            this.observer = new WeakReference<>(observer);
        }
    }

    private final Map<Key, Entry> entries = new HashMap<>();
    private final List<Registration> observers = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Session current;
    private long epoch;
    private boolean observingAccounts, indexInitialized, usersInitialized, reconciliationPosted;
    private SubBoardSubscriptionOperations() {}

    public static Session session() { return INSTANCE.captureSession(); }
    public static boolean isCurrent(Session session) {
        return session != null && INSTANCE.captureSession() == session;
    }

    private boolean sameAccount(Session session, User user, boolean selected) {
        return session != null && session.selected == selected
                && Objects.equals(session.uid, user == null ? null : user.getUserId())
                && Objects.equals(session.cid, user == null ? null : user.getCid());
    }

    private Session captureSession() {
        UserManagerImpl manager = UserManagerImpl.getInstance();
        User user = manager.getActiveUser();
        boolean selected = user != null || manager.getUserSize() > 0;
        if (current == null || current.epoch != epoch || !sameAccount(current, user, selected)) {
            if (current != null && current.epoch == epoch) retireSession();
            current = new Session(epoch, selected, user == null ? null : user.getUserId(),
                    user == null ? null : user.getCid());
        }
        if (!observingAccounts) {
            observingAccounts = true;
            UserManager.INSTANCE.getActiveIndexLiveData().observeForever(index -> {
                if (!indexInitialized) { indexInitialized = true; return; }
                // setActiveIndex emits BEFORE activeUser assignment: fence immediately, including
                // A -> B -> A within one main-loop turn, not just the eventual account snapshot.
                retireSession();
                reconcileAfterAssignment();
            });
            UserManager.INSTANCE.getUserListLiveData().observeForever(users -> {
                if (!usersInitialized) { usersInitialized = true; return; }
                int index = UserManager.INSTANCE.getActiveIndex();
                User selectedUser = users != null && index >= 0 && index < users.size() ? users.get(index) : null;
                if (!sameAccount(current, selectedUser, selectedUser != null || (users != null && !users.isEmpty())))
                    retireSession();
                reconcileAfterAssignment();
            });
        }
        return current;
    }

    private void retireSession() {
        epoch++;
        // Retire masks/confirmed overlays. Actual requests finish once, but old callbacks cannot
        // publish under a new epoch, even if that epoch has the same UID/CID again.
        entries.clear();
    }

    private void reconcileAfterAssignment() {
        if (reconciliationPosted) return;
        reconciliationPosted = true;
        main.post(() -> {
            reconciliationPosted = false;
            captureSession();
            // Single posted convergence after the setter, not timer polling or network retry.
            for (Registration registration : new ArrayList<>(observers)) {
                Observer observer = registration.observer.get();
                if (observer != null) observer.onSubscriptionsChanged(false);
            }
            observers.removeIf(registration -> registration.observer.get() == null || registration.session != current);
        });
    }

    public static void observe(Session session, int parent, Observer observer) {
        unobserve(observer);
        INSTANCE.observers.add(new Registration(session, parent, observer));
    }
    public static void unobserve(Observer observer) {
        INSTANCE.observers.removeIf(registration -> registration.observer.get() == null || registration.observer.get() == observer);
    }
    private void changed(Key key, boolean saved) {
        for (Registration registration : new ArrayList<>(observers)) {
            Observer observer = registration.observer.get();
            if (observer != null && registration.session == key.session && registration.parent == key.parent)
                observer.onSubscriptionsChanged(saved);
        }
        observers.removeIf(registration -> registration.observer.get() == null);
    }

    static SubBoardSubscriptionState.Change begin(Session session, int parent, SubBoard board) {
        if (!isCurrent(session)) return null;
        Key key = new Key(session, parent, board);
        Entry entry = INSTANCE.entries.get(key);
        if (entry != null && entry.token != null) return null;
        if (entry == null) {
            entry = new Entry(board.isChecked());
            INSTANCE.entries.put(key, entry);
        }
        board.setChecked(entry.confirmed);
        SubBoardSubscriptionState.Change change = new SubBoardSubscriptionState.Change(entry.confirmed);
        entry.target = change.isTargetChecked();
        entry.token = change;
        return change;
    }
    static boolean pending(Session session, int parent, SubBoard board) {
        Entry entry = INSTANCE.entries.get(new Key(session, parent, board));
        return entry != null && entry.token != null;
    }
    static boolean hasPending(Session session, int parent) {
        if (!isCurrent(session)) return false;
        for (Map.Entry<Key, Entry> item : INSTANCE.entries.entrySet())
            if (item.getKey().session == session && item.getKey().parent == parent && item.getValue().token != null) return true;
        return false;
    }
    static boolean checked(Session session, int parent, SubBoard board) {
        if (!isCurrent(session)) return board.isChecked();
        Entry entry = INSTANCE.entries.get(new Key(session, parent, board));
        if (entry == null) return board.isChecked();
        board.setChecked(entry.confirmed);
        return entry.token == null ? entry.confirmed : entry.target;
    }
    public static void projectConfirmed(Session session, int parent, List<SubBoard> boards) {
        if (boards == null || !isCurrent(session)) return;
        for (SubBoard board : boards) {
            if (board == null) continue;
            Entry entry = INSTANCE.entries.get(new Key(session, parent, board));
            if (entry != null) board.setChecked(entry.confirmed);
        }
    }

    /** Navigation may project targets in fresh real Parcelables; RESULT_OK only gets confirmed. */
    public static ArrayList<SubBoard> snapshot(Session session, int parent, List<SubBoard> boards, boolean targets) {
        if (boards == null || !isCurrent(session)) return null;
        ArrayList<SubBoard> copies = new ArrayList<>(boards.size());
        for (SubBoard board : boards) {
            if (board == null) { copies.add(null); continue; }
            Parcel parcel = Parcel.obtain();
            try {
                board.writeToParcel(parcel, 0);
                parcel.setDataPosition(0);
                SubBoard copy = SubBoard.CREATOR.createFromParcel(parcel);
                Entry entry = INSTANCE.entries.get(new Key(session, parent, board));
                if (entry != null) copy.setChecked(targets && entry.token != null ? entry.target : entry.confirmed);
                copies.add(copy);
            } finally { parcel.recycle(); }
        }
        return copies;
    }
    static OnHttpCallBack<String> callback(Session session, int parent, SubBoard board, SubBoardSubscriptionState.Change change) {
        final Key key = new Key(session, parent, board);
        // Static factory: only stable key/token are captured, never the screen or a row view.
        return new OnHttpCallBack<String>() {
            @Override public void onError(String text) { INSTANCE.finish(key, change, false, text); }
            @Override public void onSuccess(String ignored) { INSTANCE.finish(key, change, true, null); }
        };
    }
    static boolean complete(Session session, int parent, SubBoard board, SubBoardSubscriptionState.Change change, boolean success) {
        return INSTANCE.finish(new Key(session, parent, board), change, success, null);
    }
    private boolean finish(Key key, SubBoardSubscriptionState.Change change, boolean success, String error) {
        Entry entry = entries.get(key);
        if (change == null || entry == null || entry.token != change || !isCurrent(key.session)) return false;
        if (success) entry.confirmed = entry.target;
        entry.target = entry.confirmed;
        entry.token = null;
        changed(key, success);
        if (!success && error != null && isCurrent(key.session)) ToastUtils.info(error);
        // Success and rollback overlays both survive until epoch retirement. A navigation parcel
        // may already contain the pending target when failure arrives before the child attaches.
        // Do not clean up after observer dispatch: reentrant saves may have confirmed a new value.
        // setData has no query-start token, so a matching read cannot prove older parcels drained.
        return true;
    }
}
