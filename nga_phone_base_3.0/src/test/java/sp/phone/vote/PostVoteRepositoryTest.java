package sp.phone.vote;

import static org.junit.Assert.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PostVoteRepositoryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private static final PostVoteRepository.Account A = account("101", "fixture-a");
    private static final PostVoteRepository.Account B = account("202", "fixture-b");
    private static final PostVoteRepository.Key ROOT = key("101", 30, 0, true, 0);

    private static PostVoteRepository.Account account(String owner, String cookie) {
        return new PostVoteRepository.Account(owner, cookie);
    }

    private static PostVoteRepository.Key key(String owner, int tid, int pid, boolean known, int floor) {
        return PostVoteRepository.Key.create(owner, tid, pid, known, floor);
    }

    private static PostVoteRepository repository(PostVoteRepository.Store store,
                                                  PostVoteRepository.Account account) {
        PostVoteRepository repository = new PostVoteRepository(store);
        repository.setAccount(account);
        return repository;
    }

    @Test public void reopenWithNewRepositoryAndNewStoreKeepsOnlyTheChoice() throws Exception {
        Path path = temporary.newFile("post-vote.properties").toPath();
        PostVoteRepository first = repository(new FileStore(path), A);
        PostVoteRepository.Result result = first.complete(first.begin(ROOT, 1), 1);
        assertTrue(result.success);
        assertEquals(1, result.choice);
        PostVoteRepository reopened = repository(new FileStore(path), A);
        assertEquals(Integer.valueOf(1), reopened.savedChoice(ROOT));
        assertEquals(1, reopened.choice(ROOT));
        Properties disk = FileStore.read(path);
        assertEquals(1, disk.size());
        assertEquals("1", disk.getProperty("101:30:0"));
        assertFalse(disk.toString().contains("fixture"));
    }

    @Test public void cancelPersistsAnExplicitZeroInsteadOfRemovingTheEntry() throws Exception {
        Path path = temporary.newFile("cancel.properties").toPath();
        PostVoteRepository repository = repository(new FileStore(path), A);
        repository.complete(repository.begin(ROOT, -1), -1);
        PostVoteRepository.Request cancel = repository.begin(ROOT, -1);
        assertEquals(0, cancel.optimisticChoice);
        assertEquals(0, repository.complete(cancel, 1).choice);
        PostVoteRepository reopened = repository(new FileStore(path), A);
        assertEquals(Integer.valueOf(0), reopened.savedChoice(ROOT));
        // The read protocol has no explicit my-vote: its default zero is not a cache write.
        assertEquals(0, reopened.choice(ROOT));
        assertEquals("0", FileStore.read(path).getProperty("101:30:0"));
    }

    @Test public void transportFailureRollsBackWithoutWriting() {
        MemoryStore store = new MemoryStore();
        PostVoteRepository repository = repository(store, A);
        PostVoteRepository.Request request = repository.begin(ROOT, 1);
        assertEquals(1, repository.choice(ROOT));
        PostVoteRepository.Result failure = repository.complete(request, null);
        assertFalse(failure.success);
        assertEquals(0, failure.choice);
        assertEquals(0, failure.scoreDelta);
        assertEquals(0, repository.choice(ROOT));
        assertEquals(0, store.writes);
        assertNull(repository.savedChoice(ROOT));
        assertNull(repository.complete(request, 1));
        assertEquals(0, store.writes);
        assertNotNull(repository.begin(ROOT, 1));
    }

    @Test public void failedPersistenceCannotCommitOptimismOrKeepTheRequestInFlight() {
        final int[] attempts = {0};
        PostVoteRepository.Store failing = new PostVoteRepository.Store() {
            @Override public Integer get(String key) { return -1; }
            @Override public void put(String key, int choice) {
                attempts[0]++;
                throw new IllegalStateException("fixture storage unavailable");
            }
        };
        PostVoteRepository repository = repository(failing, A);
        PostVoteRepository.Request request = repository.begin(ROOT, 1);
        assertEquals(1, repository.choice(ROOT));
        PostVoteRepository.Result failure = repository.complete(request, 2);
        assertFalse(failure.success);
        assertEquals(-1, failure.choice);
        assertEquals(0, failure.scoreDelta);
        assertEquals(-1, repository.choice(ROOT));
        assertEquals(1, attempts[0]);
        assertNull(repository.complete(request, 2));
        assertNotNull(repository.begin(ROOT, 1));
    }

    @Test public void failureRestoresPreviousSavedChoiceNotDefaultZero() {
        MemoryStore store = new MemoryStore();
        store.values.put(ROOT.storageKey(), -1);
        PostVoteRepository repository = repository(store, A);
        PostVoteRepository.Request request = repository.begin(ROOT, 1);
        assertEquals(1, request.optimisticChoice);
        PostVoteRepository.Result failure = repository.complete(request, null);
        assertEquals(-1, failure.choice);
        assertEquals(Integer.valueOf(-1), repository.savedChoice(ROOT));
        assertEquals(0, store.writes);
    }

    @Test public void duplicateCallbackCannotApplyDeltaOrWriteTwice() {
        MemoryStore store = new MemoryStore();
        PostVoteRepository repository = repository(store, A);
        PostVoteRepository.Request request = repository.begin(ROOT, 1);
        int score = 8;
        PostVoteRepository.Result first = repository.complete(request, 1);
        score += first.scoreDelta;
        assertNull(repository.complete(request, 1));
        assertNull(repository.complete(request, null));
        assertEquals(9, score);
        assertEquals(1, store.writes);
        PostVoteRepository.Request next = repository.begin(ROOT, -1);
        assertNull(repository.complete(request, -1));
        assertNotNull(repository.complete(next, -2));
        assertEquals(2, store.writes);
    }

    @Test public void sameAccountAndPostSingleFlightSurvivesRebindAndAccountInvalidation() {
        MemoryStore store = new MemoryStore();
        PostVoteRepository repository = repository(store, A);
        PostVoteRepository.Request first = repository.begin(ROOT, 1);
        assertNull(repository.begin(ROOT, -1));
        assertEquals(1, repository.choice(ROOT));
        repository.invalidateAccount();
        repository.setAccount(A);
        assertNull(repository.begin(ROOT, 1));
        assertNull(repository.complete(first, 1));
        assertNotNull(repository.begin(ROOT, -1));
        assertEquals(0, store.writes);
    }

    @Test public void accountSwitchIsolatesSavedStateAndRejectsLateCallback() {
        MemoryStore store = new MemoryStore();
        PostVoteRepository repository = repository(store, A);
        repository.complete(repository.begin(ROOT, 1), 1);
        PostVoteRepository.Request late = repository.begin(ROOT, -1);
        repository.setAccount(B);
        PostVoteRepository.Key bRoot = key("202", 30, 0, true, 0);
        assertEquals(0, repository.choice(ROOT));
        assertEquals(0, repository.choice(bRoot));
        assertNull(repository.begin(ROOT, -1));
        PostVoteRepository.Request bRequest = repository.begin(bRoot, -1);
        assertNull(repository.complete(late, -2));
        assertEquals(1, store.writes);
        assertNull(repository.savedChoice(bRoot));
        assertEquals(-1, repository.complete(bRequest, -1).choice);
        assertEquals(Integer.valueOf(1), repository.savedChoice(ROOT));
        assertEquals(Integer.valueOf(-1), repository.savedChoice(bRoot));
        repository.setAccount(A);
        assertEquals(1, repository.choice(ROOT));
    }

    @Test public void switchAwayAndBackOrCredentialRefreshStillRejectsOldEpoch() {
        MemoryStore store = new MemoryStore();
        PostVoteRepository repository = repository(store, A);
        PostVoteRepository.Request old = repository.begin(ROOT, 1);
        repository.setAccount(B);
        repository.setAccount(A);
        assertNull(repository.complete(old, 1));
        assertEquals(0, store.writes);
        PostVoteRepository.Request refreshed = repository.begin(ROOT, -1);
        repository.setAccount(account("101", "fixture-new-session"));
        assertNull(repository.complete(refreshed, -1));
        assertEquals(0, store.writes);
    }

    @Test public void requestFreezesOwnerCookieAndEpochWithoutExposingCredentialsInToString() {
        PostVoteRepository repository = repository(new MemoryStore(), A);
        PostVoteRepository.Request frozen = repository.begin(ROOT, 1);
        repository.setAccount(B);
        assertEquals("101", frozen.key.owner);
        assertEquals("fixture-a", frozen.cookieHeader());
        assertFalse(frozen.toString().contains("fixture"));
        assertFalse(A.toString().contains("fixture"));
    }

    @Test public void rejectsMissingIdsUnknownFloorAndUnknownRootInsteadOfInventingAKey() {
        assertNull(key("guest", 30, 0, true, 0));
        assertNull(key("0", 30, 0, true, 0));
        assertNull(key("01", 30, 0, true, 0));
        assertNull(key("101", 0, 2, true, 1));
        assertNull(key("101", 30, -1, true, 1));
        assertNull(key("101", 30, 0, false, 0));
        assertNull(key("101", 30, 0, true, 1));
        assertNull(key("101", 30, 7, false, 1));
        assertNull(key("101", 30, 7, true, -1));
        assertNotEquals(ROOT, key("101", 31, 0, true, 0));
        assertNotEquals(ROOT, key("101", 30, 7, true, 1));
        assertNull(repository(new MemoryStore(), A).begin(null, 1));
    }

    @Test public void onlyValidCommandSpecificDeltaIsAConfirmation() {
        for (int command : new int[]{1, -1}) {
            for (int delta : new int[]{0, 3, -3, command == 1 ? -2 : 2}) {
                MemoryStore store = new MemoryStore();
                PostVoteRepository repository = repository(store, A);
                PostVoteRepository.Result result = repository.complete(repository.begin(ROOT, command), delta);
                assertFalse("command=" + command + ", delta=" + delta, result.success);
                assertEquals(0, result.scoreDelta);
                assertEquals(0, store.writes);
            }
        }
        MemoryStore store = new MemoryStore();
        PostVoteRepository repository = repository(store, A);
        assertNull(repository.begin(ROOT, 0));
        assertNull(repository.begin(ROOT, 2));
        assertEquals(0, store.writes);
    }

    @Test public void corruptStoredValuesAreUnknownAndNeverBecomeAChoice() {
        MemoryStore store = new MemoryStore();
        store.values.put(ROOT.storageKey(), 27);
        PostVoteRepository repository = repository(store, A);
        assertNull(repository.savedChoice(ROOT));
        assertEquals(0, repository.choice(ROOT));
        assertEquals(0, store.writes);
    }

    static final class MemoryStore implements PostVoteRepository.Store {
        final Map<String, Integer> values = new HashMap<>();
        int writes;
        @Override public Integer get(String key) { return values.get(key); }
        @Override public void put(String key, int choice) { values.put(key, choice); writes++; }
    }

    /** Test disk boundary: new instances read the real file, not a shared in-memory map. */
    private static final class FileStore implements PostVoteRepository.Store {
        private final Path path;
        FileStore(Path path) { this.path = path; }
        static Properties read(Path path) {
            Properties properties = new Properties();
            try (InputStream input = Files.newInputStream(path)) { properties.load(input); }
            catch (IOException error) { throw new AssertionError(error); }
            return properties;
        }
        @Override public Integer get(String key) {
            String value = read(path).getProperty(key);
            return value == null ? null : Integer.valueOf(value);
        }
        @Override public void put(String key, int choice) {
            Properties properties = read(path);
            properties.setProperty(key, String.valueOf(choice));
            try (OutputStream output = Files.newOutputStream(path)) { properties.store(output, "vote choices only"); }
            catch (IOException error) { throw new AssertionError(error); }
        }
    }
}
