package sp.phone.task;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import sp.phone.common.UserManagerImpl;
import sp.phone.mvp.model.entity.SubBoard;

/** UID + parent identity order preferences, independent of subscription confirmation/network writes.
 * Call the shared instance on the UI thread, like the existing subscription registry.
 */
public final class SubBoardOrderStore {
    public interface Persistence {
        List<String> read(String scopeKey);
        void write(String scopeKey, List<String> order);
    }
    public interface SessionGuard {
        boolean matches(String expectedUid, String expectedSessionToken);
    }
    public interface Observer { void onOrderChanged(); }

    public static final class Scope {
        public final String uid;
        public final int parentFid, parentStid;

        public Scope(String uid, int parentFid, int parentStid) {
            this.uid = uid;
            this.parentFid = parentFid;
            this.parentStid = parentStid;
        }
        public boolean isValid() {
            return uid != null && !uid.isEmpty() && (parentFid != 0 || parentStid != 0);
        }
        private String preferenceKey() {
            return "sub_board_order_v1:" + uid.length() + ":" + uid + ":" + parentFid + ":" + parentStid;
        }
        @Override public boolean equals(Object value) {
            if (!(value instanceof Scope)) return false;
            Scope other = (Scope) value;
            return Objects.equals(uid, other.uid) && parentFid == other.parentFid && parentStid == other.parentStid;
        }
        @Override public int hashCode() { return Objects.hash(uid, parentFid, parentStid); }
    }

    private static final class Registration {
        final Scope scope;
        final String sessionToken;
        final WeakReference<Observer> observer;
        Registration(Scope scope, String sessionToken, Observer observer) {
            this.scope = scope;
            this.sessionToken = sessionToken;
            this.observer = new WeakReference<>(observer);
        }
    }
    private static final class Holder {
        static final SubBoardOrderStore INSTANCE = new SubBoardOrderStore(new Persistence() {
            @Override public List<String> read(String key) { return PreferenceUtils.getData(key, String.class); }
            @Override public void write(String key, List<String> order) { PreferenceUtils.putData(key, order); }
        }, (uid, expectedToken) -> {
            SubBoardSubscriptionOperations.Session current = SubBoardSubscriptionOperations.session();
            return Objects.equals(uid, UserManagerImpl.getInstance().getUserId())
                    && Objects.equals(expectedToken, current.resultToken())
                    && SubBoardSubscriptionOperations.isCurrent(current);
        });
    }
    public static SubBoardOrderStore getInstance() { return Holder.INSTANCE; }

    private final Persistence persistence;
    private final SessionGuard currentUser;
    private final List<Registration> observers = new ArrayList<>();

    /** Pure test seam. Production callers share getInstance(), including its live menu observers. */
    public SubBoardOrderStore(Persistence persistence, SessionGuard currentUser) {
        this.persistence = Objects.requireNonNull(persistence);
        this.currentUser = Objects.requireNonNull(currentUser);
    }

    public List<String> load(Scope scope) {
        if (scope == null || !scope.isValid()) return new ArrayList<>();
        try {
            List<String> order = persistence.read(scope.preferenceKey());
            return order == null ? new ArrayList<>() : new ArrayList<>(order);
        } catch (RuntimeException corruptPreferences) {
            // A corrupt local order never removes rows or repairs/writes subscription data.
            return new ArrayList<>();
        }
    }
    public List<String> load(String uid, int parentFid, int parentStid) {
        return load(new Scope(uid, parentFid, parentStid));
    }
    public List<SubBoard> project(Scope scope, List<SubBoard> currentMetadata) {
        return SubBoardOrderResolver.project(currentMetadata, load(scope));
    }
    public List<SubBoard> project(String uid, int parentFid, int parentStid, List<SubBoard> currentMetadata) {
        return project(new Scope(uid, parentFid, parentStid), currentMetadata);
    }

    /** Both the captured gesture scope and the CURRENT screen scope are required. */
    public boolean matches(Scope expectedScope, String expectedSessionToken, Scope currentScope) {
        return expectedScope != null && expectedScope.isValid() && expectedScope.equals(currentScope)
                && expectedSessionToken != null && !expectedSessionToken.isEmpty()
                && currentUser.matches(expectedScope.uid, expectedSessionToken);
    }

    /** Invalid accounts/epochs/parents return false without writing. Only stable key strings persist. */
    public boolean save(Scope expectedScope, String expectedSessionToken, Scope currentScope, List<SubBoard> order) {
        if (!matches(expectedScope, expectedSessionToken, currentScope) || order == null) return false;
        List<String> stableKeys = SubBoardOrderResolver.keys(order);
        if (!matches(expectedScope, expectedSessionToken, currentScope)) return false;
        try {
            persistence.write(expectedScope.preferenceKey(), stableKeys);
        } catch (RuntimeException writeFailure) {
            return false;
        }
        for (Registration registration : new ArrayList<>(observers)) {
            Observer observer = registration.observer.get();
            if (observer != null && expectedScope.equals(registration.scope)
                    && matches(registration.scope, registration.sessionToken, currentScope)) {
                try {
                    observer.onOrderChanged();
                } catch (RuntimeException retiredUi) {
                    // The order is already persisted. Retire only the failing UI observer;
                    // notification cannot roll back the save or suppress other live screens.
                    observers.remove(registration);
                }
            }
        }
        observers.removeIf(registration -> registration.observer.get() == null);
        return true;
    }

    /** Callback has no bean snapshot: consumers re-project their own current metadata and checked state. */
    public void observe(Scope scope, String expectedSessionToken, Observer observer) {
        unobserve(observer);
        if (observer != null && matches(scope, expectedSessionToken, scope))
            observers.add(new Registration(scope, expectedSessionToken, observer));
    }
    public void unobserve(Observer observer) {
        observers.removeIf(registration -> registration.observer.get() == null || registration.observer.get() == observer);
    }
}
