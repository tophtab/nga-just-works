package sp.phone.profile;

import android.os.SystemClock;

import java.io.File;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import sp.phone.http.bean.AdminForumsData;
import sp.phone.http.bean.ProfileData;
import sp.phone.http.bean.ReputationData;

/** Shared owned-account summaries. Session tickets are process-local; disk keys are stable. */
public final class ProfileDataCache {
    /** Kept for source compatibility; owned profiles now expire only on explicit invalidation. */
    public static final long DEFAULT_TTL_MILLIS = 5L * 60L * 1000L;
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "own-profile-cache");
        thread.setDaemon(true);
        return thread;
    });
    private static final ProfileDataCache INSTANCE = new ProfileDataCache(SystemClock::elapsedRealtime, DEFAULT_TTL_MILLIS);
    private final String processInstanceId = UUID.randomUUID().toString();
    private final Map<String, ProfileData> entries = new HashMap<>();
    private final Map<String, String> held = new ConcurrentHashMap<>();
    private final Map<String, Long> revisions = new ConcurrentHashMap<>();
    private final Map<String, Long> writeVersions = new ConcurrentHashMap<>();
    private final Map<String, Long> successes = new HashMap<>();
    private final List<Runnable> invalidationListeners = new ArrayList<>();
    private long sequence;
    // Process-local and monotonic even across a cache clear. Zero means no cached document.
    private long entrySequence;
    private long loginGeneration;
    private long freshnessGeneration;
    private volatile long membershipGeneration;
    private long memoryEpoch = ProfileCacheStore.captureEpoch();
    private Login login;
    private ProfileCacheStore store;

    public static ProfileDataCache getInstance() { return INSTANCE; }

    public ProfileDataCache(LongSupplier clock, long ttlMillis) {
        if (clock == null || ttlMillis <= 0L) throw new IllegalArgumentException("clock and positive ttl required");
        ProfileCacheStore.registerMemoryClearer(this::clearMemory);
    }

    /** Legacy pure-cache callers; production always supplies the held account's actual identity. */
    public synchronized Login onAccountChanged(String origin, String uid) {
        return onAccountChanged(origin, uid, validUid(uid) ? "legacy-own-profile" : null);
    }

    public synchronized Login onAccountChanged(String origin, String uid, String credential) {
        String normalized = normalizeOrigin(origin);
        String identity = ProfileCacheStore.identityKey(normalized, uid, credential);
        loginGeneration++;
        freshnessGeneration++;
        login = identity == null ? null : new Login(loginGeneration, uid, identity);
        if (identity != null && store == null) {
            String previous = held.put(uid, identity);
            if (previous != null && !previous.equals(identity)) entries.remove(previous);
        }
        if (identity == null && store == null) {
            entries.clear();
            held.clear();
            membershipGeneration++;
        }
        return login;
    }

    /** Retire callbacks immediately during cookie settlement, without treating a switch as logout. */
    public synchronized void suspendSelection() {
        loginGeneration++;
        freshnessGeneration++;
        login = null;
    }

    /** Main-thread account snapshots; filesystem work is always queued to the dedicated worker. */
    public synchronized void syncHeldAccounts(File cacheDir, Map<String, String> identities) {
        if (cacheDir != null && store == null) store = new ProfileCacheStore(cacheDir);
        Map<String, String> next = identities == null ? new HashMap<>() : new HashMap<>(identities);
        if (held.equals(next)) return;
        final HashSet<String> removed = new HashSet<>(held.values());
        removed.removeAll(next.values());
        held.clear();
        held.putAll(next);
        entries.keySet().retainAll(new HashSet<>(next.values()));
        for (String identity : removed) nextRevision(identity);
        final long membership = ++membershipGeneration;
        final long epoch = ProfileCacheStore.captureEpoch();
        final ProfileCacheStore diskStore = store;
        final HashSet<String> retained = new HashSet<>(next.values());
        if (diskStore != null) DISK.execute(() -> {
            for (String identity : removed) diskStore.delete(identity, epoch);
            if (membership != membershipGeneration || epoch != ProfileCacheStore.captureEpoch()) return;
            diskStore.retainIdentities(retained, epoch);
        });
    }

    public synchronized Login getLogin() { return login; }
    public synchronized long generation() { return loginGeneration; }
    /** Never a persistent cache key: only editor-result restoration uses this process marker. */
    public String getProcessInstanceId() { return processInstanceId; }
    public synchronized boolean isSameLoginGeneration(long expected) { return login != null && loginGeneration == expected; }

    public static boolean isSelfTarget(String query, String activeUid, String encodedUsername) {
        if (!validUid(activeUid) || query == null || query.isEmpty()) return false;
        if (query.startsWith("uid=")) return query.substring(4).equals(activeUid);
        return query.startsWith("username=") && encodedUsername != null && !encodedUsername.isEmpty()
                && query.substring(9).equals(encodedUsername);
    }

    public synchronized Request beginRequest(String query, boolean selfTarget) {
        return new Request(this, ++sequence, freshnessGeneration, loginGeneration, selfTarget ? login : null,
                query, ProfileCacheStore.captureEpoch(), selfTarget && login != null ? login.uid : null,
                selfTarget && login != null ? login.identity : null,
                selfTarget && login != null ? revision(login.identity) : 0L);
    }

    public synchronized Request beginOwnedRequest(String query, String uid, String identity) {
        if (!validUid(uid) || identity == null || !Objects.equals(held.get(uid), identity)) return beginRequest(query, false);
        return new Request(this, ++sequence, freshnessGeneration, loginGeneration, null, query,
                ProfileCacheStore.captureEpoch(), uid, identity, revision(identity));
    }

    public synchronized boolean isCurrent(Request request) {
        return request != null && request.owner == this && !request.retired
                && request.loginGeneration == loginGeneration && request.epoch == ProfileCacheStore.captureEpoch()
                && (request.login == null || login == request.login && request.freshness == freshnessGeneration)
                && (request.targetUid == null || request.revision == revision(request.identity)
                && Objects.equals(held.get(request.targetUid), request.identity));
    }

    public synchronized boolean accepts(Request request, String responseUid) {
        if (!isCurrent(request) || !validResponseUid(responseUid) || request.query == null || request.query.isEmpty()) return false;
        if (request.query.startsWith("uid=") && !request.query.substring(4).equals(responseUid)) return false;
        return request.targetUid == null || request.targetUid.equals(responseUid);
    }

    public synchronized boolean put(Request request, ProfileData data) {
        if (data == null || !accepts(request, data.getUid()) || request.targetUid == null
                || request.id < successes.getOrDefault(request.identity, 0L)) return false;
        ProfileCacheStore.ProfileSummary summary = ProfileCacheStore.ProfileSummary.fromProfileData(data, request.identity);
        if (summary == null) return false;
        successes.put(request.identity, request.id);
        memoryEpoch = request.epoch;
        final String key = request.identity;
        entries.put(key, summary.toProfileData());
        final long writeVersion = ++entrySequence;
        writeVersions.put(key, writeVersion);
        final long revision = revision(key);
        final long epoch = request.epoch;
        final ProfileCacheStore diskStore = store;
        if (diskStore != null) DISK.execute(() -> diskStore.saveIfEpoch(summary, epoch,
                () -> revision == revision(key) && writeVersion == writeVersions.getOrDefault(key, 0L)
                        && Objects.equals(held.get(summary.uid), key)));
        return true;
    }

    public synchronized ProfileData get(Login owner, String targetUid) {
        return owner == null || login != owner || !owner.uid.equals(targetUid) ? null : getOwned(targetUid, owner.identity);
    }

    /** Allows an existing view to reuse an unchanged rendering without sharing a mutable DTO. */
    public synchronized long ownedVersion(String uid, String identity) {
        if (memoryEpoch != ProfileCacheStore.captureEpoch() || !validUid(uid) || identity == null
                || !identity.equals(held.get(uid)) || !entries.containsKey(identity)) return 0L;
        return writeVersions.getOrDefault(identity, 0L);
    }

    /** Held non-selected accounts can read only their own sanitized summary, never the viewer's. */
    public synchronized ProfileData getOwned(String uid, String identity) {
        if (memoryEpoch != ProfileCacheStore.captureEpoch()) {
            entries.clear();
            memoryEpoch = ProfileCacheStore.captureEpoch();
        }
        if (!validUid(uid) || identity == null || !Objects.equals(held.get(uid), identity)) return null;
        return copy(entries.get(identity));
    }

    /** Callback is delivered on the worker; callers marshal it to their lifecycle owner. */
    public void restorePersistent(String uid, String identity, Consumer<ProfileData> callback) {
        final ProfileCacheStore diskStore;
        final long generation;
        final long revision;
        final long epoch = ProfileCacheStore.captureEpoch();
        synchronized (this) {
            diskStore = store;
            generation = loginGeneration;
            revision = revision(identity);
        }
        DISK.execute(() -> {
            ProfileCacheStore.ProfileSummary summary = diskStore == null ? null : diskStore.load(uid, identity);
            ProfileData result = null;
            synchronized (ProfileDataCache.this) {
                if (generation == loginGeneration && revision == revision(identity)
                        && epoch == ProfileCacheStore.captureEpoch() && Objects.equals(held.get(uid), identity)) {
                    result = entries.get(identity);
                    if (result == null && summary != null) {
                        result = summary.toProfileData();
                        entries.put(identity, result);
                        writeVersions.put(identity, ++entrySequence);
                    }
                    result = copy(result);
                }
            }
            if (callback != null) callback.accept(result);
        });
    }

    public synchronized void invalidate(Login owner) {
        if (owner == null || login != owner) return;
        invalidateOwned(owner.uid, owner.identity);
        freshnessGeneration++;
    }

    public synchronized void invalidateOwned(String uid, String identity) {
        if (identity == null || !Objects.equals(held.get(uid), identity)) return;
        entries.remove(identity);
        final long revision = nextRevision(identity);
        final long epoch = ProfileCacheStore.captureEpoch();
        final ProfileCacheStore diskStore = store;
        if (diskStore != null) DISK.execute(() -> {
            if (revision != revision(identity)) return;
            diskStore.delete(identity, epoch);
        });
        for (Runnable listener : new ArrayList<>(invalidationListeners)) listener.run();
    }

    public synchronized void addInvalidationListener(Runnable listener) {
        if (listener != null && !invalidationListeners.contains(listener)) invalidationListeners.add(listener);
    }

    private synchronized void clearMemory() {
        memoryEpoch = ProfileCacheStore.captureEpoch();
        entries.clear();
        revisions.clear();
        writeVersions.clear();
        successes.clear();
        freshnessGeneration++;
        membershipGeneration++;
        for (Runnable listener : new ArrayList<>(invalidationListeners)) listener.run();
    }

    private long revision(String key) { return key == null ? 0L : revisions.getOrDefault(key, 0L); }
    private long nextRevision(String key) { long value = revision(key) + 1L; revisions.put(key, value); return value; }
    public synchronized void retire(Request request) { if (request != null && request.owner == this) request.retired = true; }
    /** Offline tests can drain actual disk work; this method must not be called by UI code. */
    public static void awaitDiskIdle() throws Exception { DISK.submit(() -> {}).get(); }

    public static boolean validUid(String uid) {
        if (uid == null || uid.isEmpty() || uid.length() > 10 || uid.charAt(0) == '0') return false;
        for (int i = 0; i < uid.length(); i++) if (uid.charAt(i) < '0' || uid.charAt(i) > '9') return false;
        try { return Integer.parseInt(uid) > 0; } catch (NumberFormatException ignored) { return false; }
    }

    private static boolean validResponseUid(String uid) {
        if (validUid(uid)) return true;
        if (uid == null || uid.length() < 2 || uid.charAt(0) != '-') return false;
        String absolute = uid.substring(1);
        if (absolute.length() > 10 || absolute.charAt(0) == '0') return false;
        for (int i = 0; i < absolute.length(); i++) if (absolute.charAt(i) < '0' || absolute.charAt(i) > '9') return false;
        try { return Integer.parseInt(uid) < 0; } catch (NumberFormatException ignored) { return false; }
    }

    public static String normalizeOrigin(String input) {
        if (input == null || input.length() > 2048) return null;
        try {
            URI uri = new URI(input);
            String scheme = uri.getScheme(), host = uri.getHost();
            if (scheme == null || host == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || uri.getRawPath() != null && !uri.getRawPath().isEmpty()
                    && !"/".equals(uri.getRawPath())) return null;
            scheme = scheme.toLowerCase(java.util.Locale.ROOT);
            host = host.toLowerCase(java.util.Locale.ROOT);
            if (!("http".equals(scheme) || "https".equals(scheme))) return null;
            if (!(host.equals("bbs.nga.cn") || host.equals("bbs.ngacn.cc") || host.equals("nga.178.com")
                    || host.equals("nga.donews.com") || host.equals("ngabbs.com"))) return null;
            return scheme + "://" + host + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
        } catch (URISyntaxException ignored) { return null; }
    }

    public static ProfileData copy(ProfileData source) {
        if (source == null) return null;
        ProfileData result = new ProfileData();
        result.setUid(source.getUid()); result.setUserName(source.getUserName()); result.setAvatarUrl(source.getAvatarUrl());
        result.setEmailAddress(source.getEmailAddress()); result.setPhoneNumber(source.getPhoneNumber());
        result.setMemberGroup(source.getMemberGroup()); result.setPostCount(source.getPostCount());
        result.setRegisterDate(source.getRegisterDate()); result.setMoney(source.getMoney()); result.setFrame(source.getFrame());
        result.setSign(source.getSign()); result.setMuted(source.isMuted()); result.setMutedTime(source.getMutedTime());
        result.setNuked(source.isNuked()); result.ipLoc = source.ipLoc;
        List<AdminForumsData> admins = source.getAdminForums();
        if (admins != null) {
            List<AdminForumsData> values = new ArrayList<>(admins.size());
            for (AdminForumsData item : admins) if (item != null) values.add(new AdminForumsData(item.getFid(), item.getForumName()));
            result.setAdminForums(values);
        }
        List<ReputationData> reputations = source.getReputationEntryList();
        if (reputations != null) {
            List<ReputationData> values = new ArrayList<>(reputations.size());
            for (ReputationData item : reputations) if (item != null) values.add(new ReputationData(item.getName(), item.getData()));
            result.setReputationEntryList(values);
        }
        return result;
    }

    public static final class Login {
        private final long generation;
        private final String uid;
        private final String identity;
        private Login(long generation, String uid, String identity) { this.generation = generation; this.uid = uid; this.identity = identity; }
        public String getUid() { return uid; }
        public String getIdentity() { return identity; }
        public long getGeneration() { return generation; }
        @Override public String toString() { return "ProfileDataCache.Login(redacted)"; }
    }

    public static final class Request {
        private final ProfileDataCache owner;
        private final long id, freshness, loginGeneration, epoch;
        private final Login login;
        private final String query, targetUid, identity;
        private final long revision;
        private boolean retired;
        private Request(ProfileDataCache owner, long id, long freshness, long generation, Login login, String query, long epoch,
                        String targetUid, String identity, long revision) {
            this.owner = owner; this.id = id; this.freshness = freshness; this.loginGeneration = generation;
            this.login = login; this.query = query; this.epoch = epoch;
            this.targetUid = targetUid; this.identity = identity; this.revision = revision;
        }
        public Login getLogin() { return login; }
        public String getTargetUid() { return targetUid; }
        public String getIdentity() { return identity; }
        public boolean isSelfRequest() { return targetUid != null; }
        @Override public String toString() { return "ProfileDataCache.Request(redacted)"; }
    }
}
