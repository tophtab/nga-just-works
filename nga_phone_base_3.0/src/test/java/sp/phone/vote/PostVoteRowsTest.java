package sp.phone.vote;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

import sp.phone.http.bean.ThreadRowInfo;
import sp.phone.mvp.model.thread.ArticleRowKind;
import sp.phone.mvp.model.thread.ArticleRowPresentation;

public class PostVoteRowsTest {
    private static final PostVoteRepository.Account A = new PostVoteRepository.Account("101", "fixture-a");

    private ThreadRowInfo row(int tid, int pid, int floor, int score) {
        ThreadRowInfo row = new ThreadRowInfo();
        row.setTid(tid);
        row.setPid(pid);
        row.setLou(floor);
        row.setScore(score);
        return row;
    }

    @Test public void reopenAndRepeatedMergeOnlyRestoreChoiceNeverReplayScoreDelta() {
        PostVoteRepositoryTest.MemoryStore disk = new PostVoteRepositoryTest.MemoryStore();
        PostVoteRepository first = new PostVoteRepository(disk);
        first.setAccount(A);
        ThreadRowInfo clicked = row(30, 0, 0, 7);
        PostVoteRepository.Request request = first.begin(PostVoteRows.key("101", clicked), 1);
        PostVoteRows.optimistic(clicked, request);
        assertEquals(1, clicked.getVoteState());
        PostVoteRows.apply(clicked, first.complete(request, 1));
        assertEquals(8, clicked.getScore());
        PostVoteRows.apply(clicked, first.complete(request, 1));
        assertEquals(8, clicked.getScore());

        PostVoteRepository reopened = new PostVoteRepository(disk);
        reopened.setAccount(A);
        ThreadRowInfo loaded = row(30, 0, 0, 92);
        assertEquals(1, PostVoteRows.merge(reopened, "101", Collections.singletonList(loaded)).size());
        for (int i = 0; i < 5; i++) {
            assertTrue(PostVoteRows.merge(reopened, "101", Collections.singletonList(loaded)).isEmpty());
            assertEquals(1, loaded.getVoteState());
            assertEquals(92, loaded.getScore());
        }
        assertEquals(1, disk.writes);
    }

    @Test public void accountRebindClearsForeignChoiceWithoutChangingAnyServerScore() {
        PostVoteRepository repository = new PostVoteRepository(new PostVoteRepositoryTest.MemoryStore());
        repository.setAccount(A);
        ThreadRowInfo root = row(30, 0, 0, 19);
        ThreadRowInfo reply = row(30, 41, 1, -3);
        repository.complete(repository.begin(PostVoteRows.key("101", root), 1), 1);
        repository.complete(repository.begin(PostVoteRows.key("101", reply), -1), -1);
        PostVoteRows.merge(repository, "101", Arrays.asList(root, reply));
        assertEquals(1, root.getVoteState());
        assertEquals(-1, reply.getVoteState());
        repository.setAccount(new PostVoteRepository.Account("202", "fixture-b"));
        PostVoteRows.merge(repository, "202", Arrays.asList(root, reply));
        assertEquals(0, root.getVoteState());
        assertEquals(0, reply.getVoteState());
        assertEquals(19, root.getScore());
        assertEquals(-3, reply.getScore());
        repository.setAccount(A);
        PostVoteRows.merge(repository, "101", Arrays.asList(reply, root));
        assertEquals(1, root.getVoteState());
        assertEquals(-1, reply.getVoteState());
    }

    @Test public void missingProtocolChoiceDoesNotEraseConfirmedCancelOrVote() {
        PostVoteRepositoryTest.MemoryStore disk = new PostVoteRepositoryTest.MemoryStore();
        disk.values.put("101:30:0", 0);
        disk.values.put("101:30:41", -1);
        PostVoteRepository repository = new PostVoteRepository(disk);
        repository.setAccount(A);
        ThreadRowInfo root = row(30, 0, 0, 22);
        root.setVoteState(1); // A stale reused model is not a server my-vote observation.
        ThreadRowInfo reply = row(30, 41, 1, 4);
        PostVoteRows.merge(repository, "101", Arrays.asList(root, reply));
        assertEquals(0, root.getVoteState());
        assertEquals(-1, reply.getVoteState());
        assertEquals(Integer.valueOf(0), repository.savedChoice(PostVoteRows.key("101", root)));
        assertEquals(0, disk.writes);
    }

    @Test public void rootIdentityRequiresAnExplicitlyKnownZeroFloorAndValidIds() {
        ThreadRowInfo unknown = row(30, 0, 0, 0);
        unknown.setPresentation(new ArticleRowPresentation(ArticleRowKind.POST, false, true, true, true, null));
        assertNull(PostVoteRows.key("101", unknown));
        ThreadRowInfo comment = row(30, 41, 1, 0);
        comment.setPresentation(new ArticleRowPresentation(ArticleRowKind.COMMENT, true, true, true, true, null));
        assertNull(PostVoteRows.key("101", comment));
        assertNull(PostVoteRows.key("101", row(30, 0, 2, 0)));
        assertNull(PostVoteRows.key("101", row(0, 0, 0, 0)));
        assertNull(PostVoteRows.key("101", null));
        assertNotEquals(PostVoteRows.key("101", row(30, 0, 0, 0)),
                PostVoteRows.key("101", row(31, 0, 0, 0)));
    }

    @Test public void failedVoteRevertsOptimisticChoiceWithoutTouchingTheScore() {
        PostVoteRepositoryTest.MemoryStore disk = new PostVoteRepositoryTest.MemoryStore();
        disk.values.put("101:30:0", -1);
        PostVoteRepository repository = new PostVoteRepository(disk);
        repository.setAccount(A);
        ThreadRowInfo row = row(30, 0, 0, 23);
        PostVoteRepository.Request request = repository.begin(PostVoteRows.key("101", row), 1);
        PostVoteRows.optimistic(row, request);
        assertEquals(1, row.getVoteState());
        PostVoteRows.apply(row, repository.complete(request, null));
        assertEquals(-1, row.getVoteState());
        assertEquals(23, row.getScore());
        assertEquals(0, disk.writes);
    }
}
