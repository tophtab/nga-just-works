package sp.phone.profile;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicLong;

import sp.phone.http.bean.AdminForumsData;
import sp.phone.http.bean.ProfileData;
import sp.phone.http.bean.ReputationData;

/**
 * Whitelisted profile-summary files under cacheDir/own-profiles-v1. This store never serializes a
 * response, cookie, account credential, contact detail, or caller-owned mutable collection.
 */
public final class ProfileCacheStore {
    private static final int MAGIC = 0x4f505631; // OPV1
    private static final int VERSION = 1;
    private static final int MAX_FILE_BYTES = 512 * 1024;
    private static final int MAX_STRING_CHARS = 16 * 1024;
    private static final int MAX_LIST_ITEMS = 128;
    private static final Object LOCK = new Object();
    private static final AtomicLong TEMP_SEQUENCE = new AtomicLong();
    private static final CopyOnWriteArrayList<Runnable> MEMORY_CLEARERS = new CopyOnWriteArrayList<>();
    private static volatile long epoch;

    private final File cacheDir;

    public ProfileCacheStore(File cacheDir) {
        if (cacheDir == null) throw new IllegalArgumentException("cacheDir required");
        this.cacheDir = cacheDir;
    }

    private File root() throws IOException {
        File base = cacheDir.getCanonicalFile();
        File expected = new File(base, "own-profiles-v1");
        File actual = expected.getCanonicalFile();
        if (!actual.equals(expected.getAbsoluteFile())) return null; // Never follow a replaced symlink.
        if (!expected.exists() && !expected.mkdirs() && !expected.isDirectory()) return null;
        if (!expected.isDirectory() || !expected.getCanonicalFile().equals(expected.getAbsoluteFile())) return null;
        return expected;
    }

    public static long captureEpoch() { return epoch; }

    private static File targetFile(File root, String identityKey) {
        return new File(root, identityKey + ".bin");
    }

    public static String identityKey(String origin, String uid, String credential) {
        if (!ProfileDataCache.validUid(uid) || origin == null || origin.isEmpty() || origin.length() > 2048
                || credential == null || credential.isEmpty() || credential.length() > 512) return null;
        byte[] input = (origin + '\u0000' + uid + '\u0000' + credential).getBytes(StandardCharsets.UTF_8);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input);
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                int item = value & 0xff;
                result.append("0123456789abcdef".charAt(item >>> 4));
                result.append("0123456789abcdef".charAt(item & 0x0f));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        } finally {
            java.util.Arrays.fill(input, (byte) 0);
        }
    }

    public static void registerMemoryClearer(Runnable clearer) {
        if (clearer != null) MEMORY_CLEARERS.addIfAbsent(clearer);
    }

    public static void unregisterMemoryClearer(Runnable clearer) {
        if (clearer != null) MEMORY_CLEARERS.remove(clearer);
    }

    /** Synchronous API for the manual/automatic clear coordinator; only the reserved child is deleted. */
    public static void clearAll(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        clearAllFiles((app == null ? context : app).getCacheDir());
    }

    static void clearAllFiles(File cacheDir) {
        if (cacheDir == null) return;
        File root;
        try {
            File base = cacheDir.getCanonicalFile();
            root = new File(base, "own-profiles-v1");
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Cannot resolve own profile cache", error);
        }
        boolean deleted;
        synchronized (LOCK) {
            epoch++;
            deleted = deleteTreeWithoutFollowingLinks(root, root.getParentFile());
        }
        for (Runnable clearer : MEMORY_CLEARERS) {
            try { clearer.run(); } catch (RuntimeException ignored) { /* Continue invalidating peers. */ }
        }
        if (!deleted) throw new IllegalStateException("Cannot clear own profile cache");
    }

    public boolean save(ProfileSummary summary) {
        return saveIfEpoch(summary, captureEpoch());
    }

    public boolean saveIfEpoch(ProfileSummary summary, long expectedEpoch) {
        return saveIfEpoch(summary, expectedEpoch, () -> true);
    }

    boolean saveIfEpoch(ProfileSummary summary, long expectedEpoch, BooleanSupplier stillCurrent) {
        if (summary == null || !ProfileDataCache.validUid(summary.uid)
                || !validIdentityKey(summary.identityKey) || !bounded(summary)) return false;
        synchronized (LOCK) {
            if (expectedEpoch != epoch || !stillCurrent.getAsBoolean()) return false;
            File root;
            try { root = root(); }
            catch (IOException | RuntimeException ignored) { return false; }
            if (root == null) return false;
            File target = targetFile(root, summary.identityKey);
            File temp = new File(root, summary.identityKey + ".tmp-" + TEMP_SEQUENCE.incrementAndGet());
            try {
                if (!isDirectChild(root, temp) || !isDirectChild(root, target) || !temp.createNewFile()) return false;
                write(temp, summary);
                if (expectedEpoch != epoch || !stillCurrent.getAsBoolean() || !isDirectChild(root, temp) || !isDirectChild(root, target)) {
                    temp.delete();
                    return false;
                }
                if (!temp.renameTo(target)) {
                    temp.delete();
                    return false;
                }
                return true;
            } catch (IOException | RuntimeException ignored) {
                temp.delete();
                return false;
            }
        }
    }

    /** Origin/UID digest is mandatory: a bare UID lookup can cross a forum/account boundary. */
    public ProfileSummary load(String uid, String identityKey) {
        if (!ProfileDataCache.validUid(uid) || !validIdentityKey(identityKey)) return null;
        synchronized (LOCK) {
            File root;
            try { root = root(); }
            catch (IOException | RuntimeException ignored) { return null; }
            if (root == null) return null;
            File file = targetFile(root, identityKey);
            if (!isDirectChild(root, file) || !file.isFile()) return null;
            try {
                if (file.length() <= 0L || file.length() > MAX_FILE_BYTES) throw new IOException("size");
                ProfileSummary summary = read(file);
                if (!uid.equals(summary.uid) || !identityKey.equals(summary.identityKey)) return null;
                return summary;
            } catch (IOException | RuntimeException ignored) {
                deleteTreeWithoutFollowingLinks(file, root);
                return null;
            }
        }
    }

    public boolean delete(String identityKey, long expectedEpoch) {
        if (!validIdentityKey(identityKey)) return false;
        synchronized (LOCK) {
            if (expectedEpoch != epoch) return false;
            File root;
            try { root = root(); }
            catch (IOException | RuntimeException ignored) { return false; }
            if (root == null) return true;
            File file = targetFile(root, identityKey);
            return !file.exists() || isDirectChild(root, file) && deleteTreeWithoutFollowingLinks(file, root);
        }
    }

    public void retainIdentities(Set<String> retainedIdentities, long expectedEpoch) {
        Set<String> retained = retainedIdentities == null ? Collections.emptySet() : new HashSet<>(retainedIdentities);
        synchronized (LOCK) {
            if (expectedEpoch != epoch) return;
            File root;
            try { root = root(); }
            catch (IOException | RuntimeException ignored) { return; }
            if (root == null) return;
            File[] children = root.listFiles();
            if (children == null) return;
            for (File child : children) {
                String name = child.getName();
                String key = name.endsWith(".bin") ? name.substring(0, name.length() - 4) : null;
                if (key == null || !retained.contains(key)) deleteTreeWithoutFollowingLinks(child, root);
            }
        }
    }

    private static void write(File file, ProfileSummary value) throws IOException {
        try (FileOutputStream raw = new FileOutputStream(file);
             DataOutputStream output = new DataOutputStream(new BufferedOutputStream(raw))) {
            output.writeInt(MAGIC);
            output.writeInt(VERSION);
            output.writeUTF(value.uid);
            output.writeUTF(value.identityKey);
            output.writeUTF(value.name);
            writeNullable(output, value.avatarUrl);
            output.writeUTF(value.memberGroup);
            output.writeUTF(value.postCount);
            output.writeUTF(value.registeredAt);
            output.writeUTF(value.money);
            output.writeUTF(value.frame);
            output.writeUTF(value.signature);
            output.writeBoolean(value.muted);
            writeNullable(output, value.mutedTime);
            output.writeBoolean(value.nuked);
            output.writeInt(value.adminForums.size());
            for (AdminForum item : value.adminForums) {
                output.writeUTF(item.fid);
                output.writeUTF(item.name);
            }
            output.writeInt(value.reputations.size());
            for (Reputation item : value.reputations) {
                output.writeUTF(item.name);
                output.writeUTF(item.value);
            }
            output.flush();
            raw.getFD().sync();
        }
        if (file.length() <= 0L || file.length() > MAX_FILE_BYTES) throw new IOException("size");
    }

    private static ProfileSummary read(File file) throws IOException {
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (input.readInt() != MAGIC || input.readInt() != VERSION) throw new IOException("version");
            String uid = input.readUTF();
            String identity = input.readUTF();
            String name = input.readUTF();
            String avatar = readNullable(input);
            String group = input.readUTF();
            String posts = input.readUTF();
            String registered = input.readUTF();
            String money = input.readUTF();
            String frame = input.readUTF();
            String signature = input.readUTF();
            boolean muted = input.readBoolean();
            String mutedTime = readNullable(input);
            boolean nuked = input.readBoolean();
            int adminCount = input.readInt();
            if (adminCount < 0 || adminCount > MAX_LIST_ITEMS) throw new IOException("admin count");
            List<AdminForum> forums = new ArrayList<>(adminCount);
            for (int i = 0; i < adminCount; i++) forums.add(new AdminForum(input.readUTF(), input.readUTF()));
            int reputationCount = input.readInt();
            if (reputationCount < 0 || reputationCount > MAX_LIST_ITEMS) throw new IOException("reputation count");
            List<Reputation> reputations = new ArrayList<>(reputationCount);
            for (int i = 0; i < reputationCount; i++) reputations.add(new Reputation(input.readUTF(), input.readUTF()));
            if (input.read() != -1) throw new IOException("trailing bytes");
            ProfileSummary result = new ProfileSummary(uid, identity, name, avatar, group, posts, registered,
                    money, frame, signature, muted, mutedTime, nuked, forums, reputations);
            if (!ProfileDataCache.validUid(uid) || !validIdentityKey(identity) || !bounded(result)) throw new IOException("invalid record");
            return result;
        }
    }

    private static boolean bounded(ProfileSummary value) {
        if (value.uid == null || value.identityKey == null || value.name == null || value.name.trim().isEmpty() || value.memberGroup == null
                || value.postCount == null || value.registeredAt == null || value.money == null
                || value.frame == null || value.signature == null || value.adminForums == null
                || value.reputations == null || value.adminForums.size() > MAX_LIST_ITEMS
                || value.reputations.size() > MAX_LIST_ITEMS) return false;
        for (String field : new String[]{value.uid, value.identityKey, value.name, value.avatarUrl,
                value.memberGroup, value.postCount, value.registeredAt, value.money, value.frame,
                value.signature, value.mutedTime}) {
            if (field != null && field.length() > MAX_STRING_CHARS) return false;
        }
        for (AdminForum item : value.adminForums) {
            if (item == null || !bounded(item.fid) || !bounded(item.name)) return false;
        }
        for (Reputation item : value.reputations) {
            if (item == null || !bounded(item.name) || !bounded(item.value)) return false;
        }
        return true;
    }

    private static boolean bounded(String value) { return value != null && value.length() <= MAX_STRING_CHARS; }
    private static boolean validIdentityKey(String key) {
        if (key == null || key.isEmpty()) return false;
        if (key.length() != 64) return false;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!(c >= '0' && c <= '9' || c >= 'a' && c <= 'f')) return false;
        }
        return true;
    }

    private static boolean isDirectChild(File root, File child) {
        try {
            return root.getCanonicalFile().equals(child.getCanonicalFile().getParentFile())
                    && child.getCanonicalFile().equals(child.getAbsoluteFile());
        } catch (IOException ignored) { return false; }
    }

    /** Deletes a file/tree without following a link whose canonical target escapes the parent. */
    private static boolean deleteTreeWithoutFollowingLinks(File target, File allowedParent) {
        if (target == null || allowedParent == null) return false;
        try {
            if (java.nio.file.Files.isSymbolicLink(target.toPath())) return target.delete();
            File canonicalParent = allowedParent.getCanonicalFile();
            File canonicalTarget = target.getCanonicalFile();
            File absoluteTarget = target.getAbsoluteFile();
            if (!canonicalTarget.equals(absoluteTarget)) {
                return !target.exists() || target.delete(); // A symlink itself, never its target.
            }
            String prefix = canonicalParent.getPath() + File.separator;
            if (!canonicalTarget.getPath().startsWith(prefix)) return false;
            if (target.isDirectory()) {
                File[] children = target.listFiles();
                if (children != null) {
                    for (File child : children) deleteTreeWithoutFollowingLinks(child, target);
                }
            }
            return !target.exists() || target.delete();
        } catch (IOException | SecurityException ignored) {
            return false;
        }
    }

    private static void writeNullable(DataOutputStream output, String value) throws IOException {
        output.writeBoolean(value != null);
        if (value != null) output.writeUTF(value);
    }

    private static String readNullable(DataInputStream input) throws IOException {
        return input.readBoolean() ? input.readUTF() : null;
    }

    public static final class ProfileSummary {
        public final String uid;
        public final String identityKey;
        public final String name;
        public final String avatarUrl;
        public final String memberGroup;
        public final String postCount;
        public final String registeredAt;
        public final String money;
        public final String frame;
        public final String signature;
        public final boolean muted;
        public final String mutedTime;
        public final boolean nuked;
        public final List<AdminForum> adminForums;
        public final List<Reputation> reputations;

        public ProfileSummary(String uid, String identityKey, String name, String avatarUrl, String memberGroup,
                              String postCount, String registeredAt, String money, String frame, String signature,
                              boolean muted, String mutedTime, boolean nuked, List<AdminForum> adminForums,
                              List<Reputation> reputations) {
            this.uid = uid;
            this.identityKey = identityKey;
            this.name = name;
            this.avatarUrl = avatarUrl;
            this.memberGroup = memberGroup;
            this.postCount = postCount;
            this.registeredAt = registeredAt;
            this.money = money;
            this.frame = frame;
            this.signature = signature;
            this.muted = muted;
            this.mutedTime = mutedTime;
            this.nuked = nuked;
            this.adminForums = adminForums == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(adminForums));
            this.reputations = reputations == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(reputations));
        }

        public static ProfileSummary fromProfileData(ProfileData data, String identityKey) {
            if (data == null || !ProfileDataCache.validUid(data.getUid()) || !validIdentityKey(identityKey)
                    || data.getUserName() == null || data.getUserName().trim().isEmpty()) return null;
            List<AdminForum> forums = new ArrayList<>();
            if (data.getAdminForums() != null) {
                for (AdminForumsData item : data.getAdminForums()) {
                    if (item != null && forums.size() < MAX_LIST_ITEMS) forums.add(new AdminForum(nullToEmpty(item.getFid()), nullToEmpty(item.getForumName())));
                }
            }
            List<Reputation> reputations = new ArrayList<>();
            if (data.getReputationEntryList() != null) {
                for (ReputationData item : data.getReputationEntryList()) {
                    if (item != null && reputations.size() < MAX_LIST_ITEMS) reputations.add(new Reputation(nullToEmpty(item.getName()), nullToEmpty(item.getData())));
                }
            }
            ProfileSummary summary = new ProfileSummary(data.getUid(), identityKey, nullToEmpty(data.getUserName()),
                    data.getAvatarUrl(), nullToEmpty(data.getMemberGroup()), nullToEmpty(data.getPostCount()),
                    nullToEmpty(data.getRegisterDate()), nullToEmpty(data.getMoney()), nullToEmpty(data.getFrame()),
                    nullToEmpty(data.getSign()), data.isMuted(), safeMutedTime(data.getMutedTime()), data.isNuked(), forums, reputations);
            return bounded(summary) ? summary : null;
        }

        public ProfileData toProfileData() {
            ProfileData data = new ProfileData();
            data.setUid(uid);
            data.setUserName(name);
            data.setAvatarUrl(avatarUrl);
            data.setMemberGroup(memberGroup);
            data.setPostCount(postCount);
            data.setRegisterDate(registeredAt);
            data.setMoney(money);
            data.setFrame(frame);
            data.setSign(signature);
            data.setMuted(muted);
            data.setMutedTime(mutedTime);
            data.setNuked(nuked);
            List<AdminForumsData> forums = new ArrayList<>(adminForums.size());
            for (AdminForum item : adminForums) forums.add(new AdminForumsData(item.fid, item.name));
            data.setAdminForums(forums);
            List<ReputationData> values = new ArrayList<>(reputations.size());
            for (Reputation item : reputations) values.add(new ReputationData(item.name, item.value));
            data.setReputationEntryList(values);
            // Email, phone, IP location and any unrecognized response fields are intentionally absent.
            return data;
        }
    }

    public static final class AdminForum {
        public final String fid;
        public final String name;
        public AdminForum(String fid, String name) { this.fid = fid; this.name = name; }
    }

    public static final class Reputation {
        public final String name;
        public final String value;
        public Reputation(String name, String value) { this.name = name; this.value = value; }
    }

    private static String safeMutedTime(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.startsWith("{") || trimmed.startsWith("[") ? "[账号标记]" : value;
    }

    private static String nullToEmpty(String value) { return value == null ? "" : value; }
}
