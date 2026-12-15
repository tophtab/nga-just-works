package sp.phone.profile;

import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.Observer;

import com.justwent.androidnga.bu.UserManager;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import gov.anzong.androidnga.Utils;
import gov.anzong.androidnga.base.util.ContextUtils;
import sp.phone.http.bean.ProfileData;
import sp.phone.common.User;
import sp.phone.util.StringUtils;

/**
 * App-only login-generation adapter for ProfileActivity's cache. It observes account mutations even
 * between Activities, but never owns an Activity, stores profile data on disk, or logs credentials.
 * Account notifications precede UserManager's global cookie update, so requests wait for settlement.
 */
public final class ProfileDataCacheAccounts {
    private static ProfileDataCacheAccounts instance;

    private final ProfileDataCache cache = ProfileDataCache.getInstance();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<WeakReference<Runnable>> listeners = new ArrayList<>();
    private final Observer<Integer> indexObserver = ignored -> accountSignal(true);
    private final Observer<List<User>> usersObserver = ignored -> accountSignal(false);
    private final Runnable settle = this::settleAccount;
    private Snapshot snapshot;
    private Map<String, String> heldSnapshot = new HashMap<>();
    private boolean initializing = true;
    private boolean pending;

    public static ProfileDataCacheAccounts getInstance() {
        if (instance == null) instance = new ProfileDataCacheAccounts();
        return instance;
    }

    private ProfileDataCacheAccounts() {
        snapshot = readSnapshot(true);
        syncHeldAccounts();
        cache.onAccountChanged(snapshot.origin, snapshot.uid, snapshot.cid);
        UserManager.INSTANCE.getActiveIndexLiveData().observeForever(indexObserver);
        UserManager.INSTANCE.getUserListLiveData().observeForever(usersObserver);
        initializing = false;
    }

    public void addListener(Runnable listener) {
        if (listener != null) listeners.add(new WeakReference<>(listener));
    }

    public void removeListener(Runnable listener) {
        listeners.removeIf(reference -> reference.get() == null || reference.get() == listener);
    }

    /** Recheck credentials, selection and origin before a cache hit, request or callback delivery. */
    public boolean isReady() {
        if (pending) return false;
        boolean heldChanged = syncHeldAccounts();
        Snapshot current = readSnapshot(true);
        if (!snapshot.sameSession(current)) {
            cache.invalidate(cache.getLogin());
            accountSignal(true); // Even an unnotified global-cookie contradiction retires this login.
            return false;
        }
        if (heldChanged) notifyListeners();
        return snapshot.coherent;
    }

    public User getCurrentUser() {
        return isReady() ? snapshot.user : null;
    }

    public boolean isSelfTarget(String query) {
        User current = getCurrentUser();
        return current != null && isTarget(query, current);
    }

    /** Route owned targets through the cache host, including non-selected held accounts. */
    public boolean isSelfTargetForRouting(String query) {
        return getOwnedUid(query) != null;
    }

    public String getOwnedUid(String query) {
        List<User> users = UserManager.INSTANCE.getUserListLiveData().getValue();
        if (users == null) return null;
        for (User user : users) {
            if (user != null && ProfileDataCache.validUid(user.getUserId()) && validSession(user.getCid())
                    && isTarget(query, user)) return user.getUserId();
        }
        return null;
    }

    public User getHeldUser(String uid) {
        List<User> users = UserManager.INSTANCE.getUserListLiveData().getValue();
        if (users == null || uid == null) return null;
        for (User user : users) if (user != null && uid.equals(user.getUserId()) && validSession(user.getCid())) return user;
        return null;
    }

    public String getOwnedIdentity(String uid) {
        List<User> users = UserManager.INSTANCE.getUserListLiveData().getValue();
        String origin = ProfileDataCache.normalizeOrigin(Utils.getNGAHost());
        if (users == null || origin == null) return null;
        for (User user : users) {
            if (user != null && uid != null && uid.equals(user.getUserId()) && validSession(user.getCid()))
                return ProfileCacheStore.identityKey(origin, uid, user.getCid());
        }
        return null;
    }

    public void restorePersistent(String uid, String identity, Consumer<ProfileData> callback) {
        cache.restorePersistent(uid, identity, data -> main.post(() -> {
            if (callback != null) callback.accept(data);
        }));
    }

    private boolean syncHeldAccounts() {
        Map<String, String> identities = new HashMap<>();
        List<User> users = UserManager.INSTANCE.getUserListLiveData().getValue();
        String origin = ProfileDataCache.normalizeOrigin(Utils.getNGAHost());
        if (users != null && origin != null) {
            for (User user : users) {
                if (user != null && ProfileDataCache.validUid(user.getUserId()) && validSession(user.getCid()))
                    identities.put(user.getUserId(), ProfileCacheStore.identityKey(origin, user.getUserId(), user.getCid()));
            }
        }
        android.content.Context context = ContextUtils.getContext();
        File cacheDir = context == null ? null : context.getCacheDir();
        boolean changed = !heldSnapshot.equals(identities);
        heldSnapshot = new HashMap<>(identities);
        cache.syncHeldAccounts(cacheDir, identities);
        return changed;
    }

    private static boolean isTarget(String query, User current) {
        String name = current.getNickName();
        String encoded = name == null || name.isEmpty() ? null : StringUtils.encodeUrl(name, "gbk");
        return ProfileDataCache.isSelfTarget(query, current.getUserId(), encoded);
    }

    private void accountSignal(boolean selectionEvent) {
        if (initializing) return; // observeForever replay is not a new login.
        boolean heldChanged = syncHeldAccounts();
        Snapshot next = readSnapshot(false);
        if (!selectionEvent && snapshot.sameSession(next)) {
            if (heldChanged) notifyListeners();
            return;
        }
        if (!selectionEvent && snapshot.user != next.user && snapshot.uid != null && snapshot.uid.equals(next.uid)
                && Objects.equals(snapshot.cid, next.cid)) cache.invalidateOwned(snapshot.uid, getOwnedIdentity(snapshot.uid));
        main.removeCallbacks(settle);
        boolean alreadyPending = pending;
        pending = true;
        snapshot = next;
        if (!alreadyPending) {
            cache.suspendSelection(); // Retire old callbacks, preserve normal switch-back hits.
            notifyListeners();
        }
        main.post(settle);
    }

    private void settleAccount() {
        if (!pending) return;
        snapshot = readSnapshot(true);
        pending = false;
        syncHeldAccounts();
        cache.onAccountChanged(snapshot.origin, snapshot.uid, snapshot.cid);
        notifyListeners();
    }

    private void notifyListeners() {
        List<Runnable> current = new ArrayList<>();
        Iterator<WeakReference<Runnable>> iterator = listeners.iterator();
        while (iterator.hasNext()) {
            Runnable listener = iterator.next().get();
            if (listener == null) iterator.remove();
            else current.add(listener);
        }
        for (Runnable listener : current) listener.run();
    }

    private static Snapshot readSnapshot(boolean requireSettledCookie) {
        UserManager users = UserManager.INSTANCE;
        Integer index = users.getActiveIndexLiveData().getValue();
        List<User> list = users.getUserListLiveData().getValue();
        User selected = list != null && index != null && index >= 0 && index < list.size()
                ? list.get(index) : null;
        User active = users.getActiveUser();
        String origin = Utils.getNGAHost();
        if (selected == null) return new Snapshot(origin, null, null, null, active == null);
        String uid = selected.getUserId();
        String cid = selected.getCid();
        boolean valid = ProfileDataCache.validUid(uid) && validSession(cid);
        boolean coherent = valid && (!requireSettledCookie || active == selected);
        return new Snapshot(origin, coherent ? selected : null,
                coherent ? uid : null, coherent ? cid : null, coherent);
    }

    private static boolean validSession(String value) {
        if (value == null || value.isEmpty() || value.length() > 512) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c <= 0x20 || c >= 0x7f || c == ';' || c == ',' || c == '"' || c == '\\') return false;
        }
        return true;
    }

    /** Keep copies of login fields so in-place User mutation cannot evade the generation fence. */
    private static final class Snapshot {
        private final String origin;
        private final User user;
        private final String uid;
        private final String cid;
        private final boolean coherent;

        private Snapshot(String origin, User user, String uid, String cid, boolean coherent) {
            this.origin = origin;
            this.user = user;
            this.uid = uid;
            this.cid = cid;
            this.coherent = coherent;
        }

        private boolean sameSession(Snapshot other) {
            return other != null && user == other.user && coherent == other.coherent
                    && Objects.equals(origin, other.origin) && Objects.equals(uid, other.uid)
                    && Objects.equals(cid, other.cid);
        }
    }
}
