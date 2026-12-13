package sp.phone.task;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;

import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel;
import gov.anzong.androidnga.core.board.data.BoardEntity;
import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import sp.phone.http.OnSimpleHttpCallBack;

import sp.phone.util.StringUtils;

/**
 * Created by Justwen on 2018/10/12.
 */
public class SearchBoardTask {


    public enum Status { FOUND, EMPTY, FAILURE }

    public static final class Result {
        public final Status status;
        public final BoardEntity board;

        private Result(Status status, BoardEntity board) {
            this.status = status;
            this.board = board;
        }
    }

    public static Disposable executeSearch(String boardName, OnSimpleHttpCallBack<Result> callback) {
        return Observable.defer(() -> RetrofitHelper.getInstance().getService()
                        .get("http://bbs.nga.cn/forum.php?&__output=8&key=" + StringUtils.encodeUrl(boardName, "gbk")))
                .firstOrError()
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .map(SearchBoardTask::resolveBoard)
                .onErrorReturnItem(new Result(Status.FAILURE, null))
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(callback::onResult);
    }

    private static Result resolveBoard(String payload) {
        SearchResult decoded = decodeBoard(payload);
        if (decoded == null) return new Result(Status.EMPTY, null);
        BoardEntity board = ForumBoardViewModel.INSTANCE.findBoard(decoded.fid, 0);
        if (board == null) {
            if (decoded.title == null || decoded.title.trim().isEmpty()) {
                throw new IllegalArgumentException("Missing board title");
            }
            board = new BoardEntity();
            board.setFid(decoded.fid);
            board.setName(decoded.title);
        }
        return new Result(Status.FOUND, board);
    }

    // Only an explicit empty collection is a successful search with no matches.
    static SearchResult decodeBoard(String payload) {
        JSONObject root = JSON.parseObject(payload);
        if (root == null || root.get("error") != null) throw new IllegalArgumentException("Search failed");
        Object data = root.get("data");
        Object first;
        if (data instanceof JSONObject rows) {
            if (rows.isEmpty()) return null;
            first = rows.get("0");
        } else if (data instanceof JSONArray rows) {
            if (rows.isEmpty()) return null;
            first = rows.get(0);
        } else {
            throw new IllegalArgumentException("Missing board search data");
        }
        if (!(first instanceof JSONObject row)) throw new IllegalArgumentException("Invalid board result");
        int fid = Integer.parseInt(row.getString("fid"));
        if (fid == 0) throw new IllegalArgumentException("Missing board id");
        return new SearchResult(fid, row.getString("name"));
    }

    static final class SearchResult {
        final int fid;
        final String title;
        private SearchResult(int fid, String title) { this.fid = fid; this.title = title; }
    }
}
