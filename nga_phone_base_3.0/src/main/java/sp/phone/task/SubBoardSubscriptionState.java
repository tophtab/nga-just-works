package sp.phone.task;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import gov.anzong.androidnga.http.OnHttpCallBack;
import sp.phone.mvp.model.entity.SubBoard;

/** Row projection. Attached screens delegate stable-key ownership to the operation registry. */
public final class SubBoardSubscriptionState {
    // Keep the no-arg local API for isolated row owners/tests, not fragment lifetime ownership.
    private final Map<SubBoard, Change> mPending = new IdentityHashMap<>();
    private SubBoardSubscriptionOperations.Session mSession;
    private int mParentFid;

    public void attach(int parentFid, SubBoardSubscriptionOperations.Session session, List<SubBoard> boards) {
        mPending.clear();
        mParentFid = parentFid;
        mSession = session;
        project(boards);
    }
    public boolean isCurrent() { return mSession == null || SubBoardSubscriptionOperations.isCurrent(mSession); }
    public void project(List<SubBoard> boards) {
        if (mSession != null) SubBoardSubscriptionOperations.projectConfirmed(mSession, mParentFid, boards);
    }
    public boolean hasPending() {
        return mSession == null ? !mPending.isEmpty() : SubBoardSubscriptionOperations.hasPending(mSession, mParentFid);
    }
    /** Rejects a second write for the same stable row, even across fresh Parcelables. */
    public Change begin(SubBoard board) {
        if (mSession != null) return SubBoardSubscriptionOperations.begin(mSession, mParentFid, board);
        if (isPending(board)) return null;
        Change change = new Change(board.isChecked());
        mPending.put(board, change);
        return change;
    }
    public boolean isPending(SubBoard board) {
        return mSession == null ? mPending.containsKey(board)
                : !isCurrent() || SubBoardSubscriptionOperations.pending(mSession, mParentFid, board);
    }
    public boolean checkedFor(SubBoard board) {
        if (mSession != null) return SubBoardSubscriptionOperations.checked(mSession, mParentFid, board);
        Change change = mPending.get(board);
        return change == null ? board.isChecked() : change.isTargetChecked();
    }
    public OnHttpCallBack<String> callbackFor(SubBoard board, Change change) {
        if (mSession == null) throw new IllegalStateException("Screen must attach its account session before saving");
        return SubBoardSubscriptionOperations.callback(mSession, mParentFid, board, change);
    }
    /** Compatibility for local owners; actual network callbacks use the UI-free static factory. */
    public boolean complete(SubBoard board, Change change, boolean success) {
        if (mSession != null) return SubBoardSubscriptionOperations.complete(mSession, mParentFid, board, change, success);
        if (change == null || mPending.get(board) != change) return false;
        mPending.remove(board);
        board.setChecked(success ? change.mTargetChecked : change.mOriginalChecked);
        return true;
    }
    /** Explicit local reset, never cancels/removes a registry operation. */
    public void clear() { mPending.clear(); }
    public static final class Change {
        private final boolean mOriginalChecked, mTargetChecked;
        Change(boolean originalChecked) {
            mOriginalChecked = originalChecked;
            mTargetChecked = !originalChecked;
        }
        public boolean isTargetChecked() { return mTargetChecked; }
    }
}
