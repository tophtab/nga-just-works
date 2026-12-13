package sp.phone.task;
import java.util.*;
import io.reactivex.disposables.Disposable;
import io.reactivex.disposables.Disposables;
import gov.anzong.androidnga.core.board.data.BoardEntity;
import sp.phone.http.OnSimpleHttpCallBack;

// Deliberately delivers late receipts even after disposal to test the VM fence.
public final class SearchBoardTask {
    public enum Status { FOUND, EMPTY, FAILURE }
    public static final class Result {
        public final Status status;
        public final BoardEntity board;
        public Result(Status status, BoardEntity board) { this.status = status; this.board = board; }
    }
    public static final class Pending {
        public final String query;
        public final Disposable disposable = Disposables.empty();
        private final OnSimpleHttpCallBack<Result> callback;
        Pending(String query, OnSimpleHttpCallBack<Result> callback) {
            this.query = query; this.callback = callback;
        }
        public void deliver(Status status, int fid) {
            BoardEntity board = null;
            if (status == Status.FOUND) { board = new BoardEntity(); board.setFid(fid); board.setName("Synthetic board"); }
            callback.onResult(new Result(status, board));
        }
    }
    public static final List<Pending> requests = new ArrayList<>();
    public static Disposable executeSearch(String query, OnSimpleHttpCallBack<Result> callback) {
        Pending pending = new Pending(query, callback);
        requests.add(pending);
        return pending.disposable;
    }
}
