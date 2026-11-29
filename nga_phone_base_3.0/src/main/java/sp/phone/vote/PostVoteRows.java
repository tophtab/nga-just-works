package sp.phone.vote;

import java.util.ArrayList;
import java.util.List;

import sp.phone.http.bean.ThreadRowInfo;
import sp.phone.mvp.model.thread.ArticleRowPresentation;

/** The one shared classic/Miuix model seam. A read/rebind changes choice, never server totals. */
public final class PostVoteRows {
    private PostVoteRows() {}

    public static PostVoteRepository.Key key(String owner, ThreadRowInfo row) {
        if (row == null || !ArticleRowPresentation.isPost(row)) return null;
        return PostVoteRepository.Key.create(owner, row.getTid(), row.getPid(),
                ArticleRowPresentation.hasFloor(row), row.getLou());
    }

    public static List<ThreadRowInfo> merge(PostVoteRepository repository, String owner, List<ThreadRowInfo> rows) {
        List<ThreadRowInfo> changed = new ArrayList<>();
        if (rows == null) return changed;
        for (ThreadRowInfo row : rows) {
            if (row == null) continue;
            int choice = repository.choice(key(owner, row));
            if (row.getVoteState() != choice) {
                row.setVoteState(choice);
                changed.add(row);
            }
        }
        return changed;
    }

    public static void optimistic(ThreadRowInfo row, PostVoteRepository.Request request) {
        if (row != null && request != null) row.setVoteState(request.optimisticChoice);
    }

    /** Only the request's original, still-bound row may receive its once-only result. */
    public static void apply(ThreadRowInfo row, PostVoteRepository.Result result) {
        if (row == null || result == null) return;
        row.setVoteState(result.choice);
        if (result.success) row.setScore(row.getScore() + result.scoreDelta);
    }
}
