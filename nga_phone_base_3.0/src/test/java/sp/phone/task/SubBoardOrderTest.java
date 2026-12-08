package sp.phone.task;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import sp.phone.mvp.model.entity.SubBoard;

/** Pure order contract; does not stand in for native touch or subscription integration tests. */
public class SubBoardOrderTest {
    private static SubBoard board(int type, int fid, int stid, String tid, String parent, boolean checked) {
        SubBoard board = new SubBoard();
        board.setType(type);
        board.setFid(fid);
        board.setStid(stid);
        board.setTidStr(tid);
        board.setParentFidStr(parent);
        board.setChecked(checked);
        board.setName("row-" + fid);
        return board;
    }
    private static SubBoard row(int fid) { return board(1, fid, 0, null, "7", true); }
    private static List<SubBoard> rows(SubBoard... boards) { return new ArrayList<>(Arrays.asList(boards)); }
    private static SubBoardOrderStore.Scope scope(String uid, int fid, int stid) {
        return new SubBoardOrderStore.Scope(uid, fid, stid);
    }
    private static final class Memory implements SubBoardOrderStore.Persistence {
        final Map<String, List<String>> values = new HashMap<>();
        int writes;
        @Override public List<String> read(String key) { return values.get(key); }
        @Override public void write(String key, List<String> order) {
            writes++;
            values.put(key, new ArrayList<>(order));
        }
    }
    private static final class Account implements SubBoardOrderStore.SessionGuard {
        String uid = "11", token = "epoch-1";
        @Override public boolean matches(String expectedUid, String expectedToken) {
            return uid.equals(expectedUid) && token.equals(expectedToken);
        }
    }

    @Test public void keysUseEverySubscriptionIdentityFieldAndKeepNullEmptyDistinct() {
        SubBoard base = board(1, 10, 20, "tid:12", "p:7", true);
        String key = SubBoardOrderResolver.key(base);
        assertNotEquals(key, SubBoardOrderResolver.key(board(2, 10, 20, "tid:12", "p:7", true)));
        assertNotEquals(key, SubBoardOrderResolver.key(board(1, 11, 20, "tid:12", "p:7", true)));
        assertNotEquals(key, SubBoardOrderResolver.key(board(1, 10, 21, "tid:12", "p:7", true)));
        assertNotEquals(key, SubBoardOrderResolver.key(board(1, 10, 20, "tid:13", "p:7", true)));
        assertNotEquals(key, SubBoardOrderResolver.key(board(1, 10, 20, "tid:12", "p:8", true)));
        assertNotEquals(SubBoardOrderResolver.key(board(1, 10, 20, null, "7", true)),
                SubBoardOrderResolver.key(board(1, 10, 20, "", "7", true)));
        assertNotEquals(SubBoardOrderResolver.key(board(1, 10, 20, "a:b", "c", true)),
                SubBoardOrderResolver.key(board(1, 10, 20, "a", "b:c", true)));
        base.setChecked(false);
        base.setName("updated metadata");
        base.setDescription("not an identity");
        assertEquals(key, SubBoardOrderResolver.key(base));
    }

    @Test public void projectionUsesFreshBeansIgnoresStaleDuplicatesAndAppendsNewRows() {
        SubBoard a = row(1), b = row(2), freshA = row(1), added = row(3), duplicate = row(1);
        freshA.setName("fresh metadata");
        freshA.setChecked(false);
        List<SubBoard> current = rows(freshA, null, b, duplicate, added);
        List<String> saved = Arrays.asList(SubBoardOrderResolver.key(b), "removed", null,
                SubBoardOrderResolver.key(b), SubBoardOrderResolver.key(a));
        List<SubBoard> result = SubBoardOrderResolver.project(current, saved);
        assertEquals(3, result.size());
        assertSame(b, result.get(0));
        assertSame(freshA, result.get(1));
        assertSame(added, result.get(2));
        assertFalse(freshA.isChecked());
        assertTrue(b.isChecked());
        assertEquals(5, current.size());
        assertSame(freshA, current.get(0));
        assertEquals("fresh metadata", result.get(1).getName());
    }

    @Test public void missingOrEmptyOrderKeepsServerOrderWithoutWritingOrMutatingInput() {
        SubBoard a = row(1), b = row(2);
        List<SubBoard> current = Collections.unmodifiableList(rows(a, b));
        List<SubBoard> absent = SubBoardOrderResolver.project(current, null);
        List<SubBoard> empty = SubBoardOrderResolver.project(current, Collections.emptyList());
        assertEquals(2, absent.size());
        assertEquals(2, empty.size());
        assertSame(a, absent.get(0)); assertSame(b, absent.get(1));
        assertSame(a, empty.get(0)); assertSame(b, empty.get(1));
        assertTrue(SubBoardOrderResolver.project(null, Arrays.asList("missing")).isEmpty());
    }

    @Test public void moveIsRemoveInsertSupportsMultiRowReverseAndRejectsBounds() {
        SubBoard a = row(1), b = row(2), c = row(3), d = row(4);
        b.setDescription("multiple\nlines\nof metadata");
        List<SubBoard> projection = rows(a, b, c, d);
        assertTrue(SubBoardOrderResolver.move(projection, 0, 3));
        assertSame(a, projection.get(3));
        assertSame(b, projection.get(0));
        assertSame(c, projection.get(1));
        assertSame(d, projection.get(2));
        assertTrue(SubBoardOrderResolver.move(projection, 3, 0));
        assertSame(a, projection.get(0));
        assertFalse(SubBoardOrderResolver.move(projection, 0, 0));
        assertFalse(SubBoardOrderResolver.move(projection, -1, 0));
        assertFalse(SubBoardOrderResolver.move(projection, 0, 4));
        assertTrue(a.isChecked());
        assertTrue(b.isChecked());
    }

    @Test public void roundTripRestoresSameUidParentOnlyWithNewMetadataAndNoCredentialStorage() {
        Memory memory = new Memory(); Account account = new Account();
        SubBoardOrderStore store = new SubBoardOrderStore(memory, account);
        SubBoardOrderStore.Scope root = scope("11", 7, 0);
        SubBoard a = row(1), b = row(2), added = row(3);
        assertTrue(store.save(root, "epoch-1", root, rows(b, a)));
        assertEquals(1, memory.writes);
        SubBoard freshA = row(1), freshB = row(2);
        freshB.setChecked(false);
        List<SubBoard> result = new SubBoardOrderStore(memory, account).project(root, rows(freshA, freshB, added));
        assertSame(freshB, result.get(0));
        assertSame(freshA, result.get(1));
        assertSame(added, result.get(2));
        assertFalse(freshB.isChecked());
        assertSame(freshA, store.project(scope("12", 7, 0), rows(freshA, freshB)).get(0));
        assertSame(freshA, store.project(scope("11", 8, 0), rows(freshA, freshB)).get(0));
        assertSame(freshA, store.project(scope("11", 7, 3), rows(freshA, freshB)).get(0));
        assertEquals(1, memory.values.size());
        assertEquals(SubBoardOrderResolver.keys(rows(b, a)), memory.values.values().iterator().next());
    }

    @Test public void staleAccountEpochAndChangedParentNeverWrite() {
        Memory memory = new Memory(); Account account = new Account();
        SubBoardOrderStore store = new SubBoardOrderStore(memory, account);
        SubBoardOrderStore.Scope root = scope("11", 7, 0);
        List<SubBoard> order = rows(row(2), row(1));
        assertFalse(store.save(root, null, root, order));
        assertFalse(store.save(root, "epoch-1", scope("11", 8, 0), order));
        assertFalse(store.save(root, "epoch-1", scope("11", 7, 1), order));
        assertFalse(store.save(root, "epoch-1", scope("12", 7, 0), order));
        account.uid = "12";
        assertFalse(store.save(root, "epoch-1", root, order));
        account.uid = "11"; account.token = "epoch-2"; // A -> B -> A still rejects the old gesture.
        assertFalse(store.save(root, "epoch-1", root, order));
        assertFalse(store.save(scope("", 7, 0), "epoch-2", scope("", 7, 0), order));
        assertFalse(store.save(scope("11", 0, 0), "epoch-2", scope("11", 0, 0), order));
        assertEquals(0, memory.writes);
        assertTrue(memory.values.isEmpty());
    }

    @Test public void loadDefensivelyCopiesAndCorruptPreferencesFallBackWithoutWriting() {
        Memory memory = new Memory(); Account account = new Account();
        SubBoardOrderStore store = new SubBoardOrderStore(memory, account);
        SubBoardOrderStore.Scope root = scope("11", 7, 0);
        SubBoard a = row(1), b = row(2);
        assertTrue(store.save(root, "epoch-1", root, rows(b, a)));
        List<String> detached = store.load(root);
        detached.clear();
        assertEquals(2, store.load(root).size());
        SubBoardOrderStore broken = new SubBoardOrderStore(new SubBoardOrderStore.Persistence() {
            @Override public List<String> read(String key) { throw new IllegalArgumentException("corrupt order"); }
            @Override public void write(String key, List<String> order) { fail("read must not repair preferences"); }
        }, account);
        assertSame(a, broken.project(root, rows(a, b)).get(0));
        assertEquals(1, memory.writes);
    }

    @Test public void dragNoOpOrRoundTripIsNotChangedAndOneFinishRetiresIt() {
        SubBoard a = row(1), b = row(2), c = row(3);
        List<SubBoard> projection = rows(a, b, c);
        SubBoardOrderResolver.Drag drag = new SubBoardOrderResolver.Drag(projection);
        assertFalse(drag.changed(projection));
        assertFalse(drag.move(projection, 0, 0));
        assertTrue(drag.move(projection, 0, 2));
        assertTrue(drag.changed(projection));
        assertTrue(drag.move(projection, 2, 0));
        assertFalse(drag.changed(projection));
        drag.finish();
        assertFalse(drag.isCurrent(projection));
        assertFalse(drag.move(projection, 0, 1));
        assertFalse(drag.changed(projection));
    }

    @Test public void canceledDragRestoresOnlyItsOwnCurrentProjectionWithoutChangingChecks() {
        SubBoard a = row(1), b = row(2), c = row(3);
        a.setChecked(false);
        List<SubBoard> projection = rows(a, b, c);
        SubBoardOrderResolver.Drag drag = new SubBoardOrderResolver.Drag(projection);
        assertTrue(drag.move(projection, 0, 2));
        assertTrue(drag.cancel(projection));
        assertSame(a, projection.get(0)); assertSame(b, projection.get(1));
        assertSame(c, projection.get(2));
        assertFalse(a.isChecked());
        assertFalse(drag.cancel(projection));
        SubBoardOrderResolver.Drag replaced = new SubBoardOrderResolver.Drag(projection);
        assertTrue(replaced.move(projection, 0, 1));
        List<SubBoard> newMetadata = rows(row(1), row(2), row(3));
        assertFalse(replaced.isCurrent(newMetadata));
        assertFalse(replaced.cancel(newMetadata));
        assertEquals(1, newMetadata.get(0).getFid());
        // Even same-list metadata replacement must not resurrect the previous beans.
        SubBoardOrderResolver.Drag reused = new SubBoardOrderResolver.Drag(newMetadata);
        newMetadata.set(0, row(99));
        assertFalse(reused.isCurrent(newMetadata));
        assertFalse(reused.cancel(newMetadata));
        assertEquals(99, newMetadata.get(0).getFid());
    }

    @Test public void staleAccountCancelsDragBeforeSaveAndReturningToSameUidCannotCommitIt() {
        Memory memory = new Memory(); Account account = new Account();
        SubBoardOrderStore store = new SubBoardOrderStore(memory, account);
        SubBoardOrderStore.Scope root = scope("11", 7, 0);
        SubBoard a = row(1), b = row(2);
        List<SubBoard> projection = rows(a, b);
        SubBoardOrderResolver.Drag drag = new SubBoardOrderResolver.Drag(projection);
        assertTrue(drag.move(projection, 0, 1));
        account.uid = "12";
        assertFalse(store.save(root, "epoch-1", root, projection));
        drag.cancel(projection);
        assertSame(a, projection.get(0));
        account.uid = "11"; account.token = "epoch-2";
        assertFalse(drag.changed(projection));
        assertFalse(store.save(root, "epoch-1", root, projection));
        assertEquals(0, memory.writes);
    }

    @Test public void aChangedDropWritesOnceAndRepeatedClearCannotWriteAgain() {
        Memory memory = new Memory(); Account account = new Account();
        SubBoardOrderStore store = new SubBoardOrderStore(memory, account);
        SubBoardOrderStore.Scope root = scope("11", 7, 0);
        List<SubBoard> projection = rows(row(1), row(2), row(3));
        SubBoardOrderResolver.Drag drag = new SubBoardOrderResolver.Drag(projection);
        assertTrue(drag.move(projection, 0, 1));
        assertTrue(drag.move(projection, 1, 2));
        assertEquals(0, memory.writes);
        if (drag.changed(projection)) {
            assertTrue(store.save(root, "epoch-1", root, projection));
            drag.finish();
        }
        if (drag.changed(projection)) store.save(root, "epoch-1", root, projection);
        assertEquals(1, memory.writes);
        assertEquals(SubBoardOrderResolver.keys(projection), store.load(root));
    }

    @Test public void failedUiObserverCannotTurnPersistedOrderIntoAFailedSave() {
        Memory memory = new Memory(); Account account = new Account();
        SubBoardOrderStore store = new SubBoardOrderStore(memory, account);
        SubBoardOrderStore.Scope root = scope("11", 7, 0);
        int[] calls = {0, 0};
        SubBoardOrderStore.Observer failed = () -> { calls[0]++; throw new IllegalStateException("retired view"); };
        SubBoardOrderStore.Observer healthy = () -> calls[1]++;
        store.observe(root, "epoch-1", failed);
        store.observe(root, "epoch-1", healthy);
        List<SubBoard> order = rows(row(2), row(1));
        assertTrue(store.save(root, "epoch-1", root, order));
        assertEquals(SubBoardOrderResolver.keys(order), store.load(root));
        assertEquals(1, memory.writes);
        assertEquals(1, calls[0]); assertEquals(1, calls[1]);
        assertTrue(store.save(root, "epoch-1", root, order));
        assertEquals(1, calls[0]); assertEquals(2, calls[1]);
    }

    @Test public void failedPersistenceDoesNotNotifyUiOrClaimSuccessfulOrder() {
        Account account = new Account();
        SubBoardOrderStore store = new SubBoardOrderStore(new SubBoardOrderStore.Persistence() {
            @Override public List<String> read(String key) { return Collections.emptyList(); }
            @Override public void write(String key, List<String> order) { throw new IllegalStateException("write rejected"); }
        }, account);
        SubBoardOrderStore.Scope root = scope("11", 7, 0);
        int[] calls = {0};
        SubBoardOrderStore.Observer observer = () -> calls[0]++;
        store.observe(root, "epoch-1", observer);
        assertFalse(store.save(root, "epoch-1", root, rows(row(2), row(1))));
        assertEquals(0, calls[0]);
        assertTrue(store.load(root).isEmpty());
    }

    @Test public void observerOnlySeesSuccessfulSameScopeSavesAndCanUnsubscribe() {
        Memory memory = new Memory(); Account account = new Account();
        SubBoardOrderStore store = new SubBoardOrderStore(memory, account);
        SubBoardOrderStore.Scope root = scope("11", 7, 0);
        int[] calls = {0, 0};
        SubBoardOrderStore.Observer same = () -> calls[0]++;
        SubBoardOrderStore.Observer other = () -> calls[1]++;
        store.observe(root, "epoch-1", same);
        store.observe(scope("11", 8, 0), "epoch-1", other);
        assertFalse(store.save(root, "stale", root, rows(row(1))));
        assertEquals(0, calls[0]);
        assertTrue(store.save(root, "epoch-1", root, rows(row(1))));
        assertEquals(1, calls[0]); assertEquals(0, calls[1]);
        store.unobserve(same);
        assertTrue(store.save(root, "epoch-1", root, rows(row(1))));
        assertEquals(1, calls[0]);
    }
}
