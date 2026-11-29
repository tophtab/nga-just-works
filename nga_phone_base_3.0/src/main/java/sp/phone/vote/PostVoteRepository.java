package sp.phone.vote;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Account-scoped, choice-only vote state. No Android, list positions or credentials in storage keys. */
public final class PostVoteRepository {
    public interface Store {
        Integer get(String key);
        void put(String key, int choice);
    }

    public static final class Account {
        public final String owner;
        private final String cookie;
        public Account(String owner, String cookie) {
            this.owner = owner;
            this.cookie = cookie;
        }
        private boolean same(Account other) {
            return other != null && owner.equals(other.owner) && cookie.equals(other.cookie);
        }
        @Override public String toString() { return "VoteAccount(redacted)"; }
    }

    public static final class Key {
        public final String owner;
        public final int tid;
        public final int pid;
        private Key(String owner, int tid, int pid) { this.owner = owner; this.tid = tid; this.pid = pid; }
        public static Key create(String owner, int tid, int pid, boolean floorKnown, int floor) {
            if (owner == null || !owner.matches("[1-9][0-9]{0,9}") || Long.parseLong(owner) > Integer.MAX_VALUE
                    || tid <= 0 || pid < 0 || !floorKnown || floor < 0 || (pid == 0 && floor != 0)) return null;
            return new Key(owner, tid, pid);
        }
        public String storageKey() { return owner + ":" + tid + ":" + pid; }
        @Override public boolean equals(Object value) {
            if (!(value instanceof Key)) return false;
            Key other = (Key) value;
            return tid == other.tid && pid == other.pid && owner.equals(other.owner);
        }
        @Override public int hashCode() { return Objects.hash(owner, tid, pid); }
    }

    public static final class Request {
        public final Key key;
        public final int command;
        public final int beforeChoice;
        public final int optimisticChoice;
        private final Account account;
        private final long epoch;
        private Request(Key key, int command, int before, Account account, long epoch) {
            this.key = key;
            this.command = command;
            this.beforeChoice = before;
            this.optimisticChoice = before == command ? 0 : command;
            this.account = account;
            this.epoch = epoch;
        }
        public String cookieHeader() { return account.cookie; }
        @Override public String toString() { return "VoteRequest(redacted)"; }
    }

    public static final class Result {
        public final boolean success;
        public final int choice;
        public final int scoreDelta;
        private Result(boolean success, int choice, int scoreDelta) {
            this.success = success;
            this.choice = choice;
            this.scoreDelta = scoreDelta;
        }
    }

    private final Store store;
    private final Map<Key, Request> pending = new HashMap<>();
    private Account account;
    private long epoch;

    public PostVoteRepository(Store store) { this.store = store; }

    public synchronized void setAccount(Account next) {
        if (account == null ? next == null : account.same(next)) return;
        epoch++;
        account = next;
    }

    public synchronized void invalidateAccount() { epoch++; account = null; }

    public synchronized Integer savedChoice(Key key) {
        Integer value = key == null ? null : store.get(key.storageKey());
        return value != null && value >= -1 && value <= 1 ? value : null;
    }

    public synchronized int choice(Key key) {
        if (!owns(key)) return 0;
        Request request = pending.get(key);
        if (request != null && current(request)) return request.optimisticChoice;
        Integer saved = savedChoice(key);
        return saved == null ? 0 : saved;
    }

    public synchronized Request begin(Key key, int command) {
        if (!owns(key) || (command != 1 && command != -1) || pending.containsKey(key)) return null;
        Request request = new Request(key, command, choice(key), account, epoch);
        pending.put(key, request);
        return request;
    }

    /** A null result means stale/duplicate: no cache, score, toast or UI side effect is authorized. */
    public synchronized Result complete(Request request, Integer delta) {
        if (request == null || pending.get(request.key) != request) return null;
        pending.remove(request.key);
        if (!current(request)) return null;
        if (!validDelta(request.command, delta)) return new Result(false, request.beforeChoice, 0);
        int choice = delta * request.command > 0 ? request.command : 0;
        // Persist explicit NONE as well: a confirmed cancellation is not an unknown choice.
        try {
            store.put(request.key.storageKey(), choice);
        } catch (RuntimeException failure) {
            // A synchronous persistence failure must still finish/roll back the local transaction.
            return new Result(false, request.beforeChoice, 0);
        }
        return new Result(true, choice, delta);
    }

    public static boolean validDelta(int command, Integer delta) {
        return delta != null && (command == 1 || command == -1)
                && (delta == command || delta == 2 * command || delta == -command);
    }

    private boolean owns(Key key) { return account != null && key != null && account.owner.equals(key.owner); }
    private boolean current(Request request) { return epoch == request.epoch && account != null && account.same(request.account); }
}
