package sp.phone.task

import sp.phone.mvp.model.entity.SubBoard
import java.util.IdentityHashMap

/** Row projection. Attached screens delegate stable-key ownership to the operation registry. */
class SubBoardSubscriptionState {
    // Keep the no-arg local API for isolated row owners/tests, not fragment lifetime ownership.
    private val mPending = IdentityHashMap<SubBoard, Change>()
    private var mSession: SubBoardSubscriptionOperations.Session? = null
    private var mParentFid = 0

    fun attach(
        parentFid: Int,
        session: SubBoardSubscriptionOperations.Session?,
        boards: List<SubBoard?>?,
    ) {
        mPending.clear()
        mParentFid = parentFid
        mSession = session
        project(boards)
    }

    fun isCurrent(): Boolean = mSession == null || SubBoardSubscriptionOperations.isCurrent(mSession)

    fun project(boards: List<SubBoard?>?) {
        val session = mSession
        if (session != null) {
            SubBoardSubscriptionOperations.projectConfirmed(session, mParentFid, boards)
        }
    }

    fun hasPending(): Boolean {
        val session = mSession
        return if (session == null) {
            mPending.isNotEmpty()
        } else {
            SubBoardSubscriptionOperations.hasPending(session, mParentFid)
        }
    }

    /** Rejects a second write for the same stable row, even across fresh Parcelables. */
    fun begin(board: SubBoard): Change? {
        val session = mSession
        if (session != null) return SubBoardSubscriptionOperations.begin(session, mParentFid, board)
        if (isPending(board)) return null
        val change = Change(board.isChecked)
        mPending[board] = change
        return change
    }

    fun isPending(board: SubBoard): Boolean {
        val session = mSession
        return if (session == null) {
            mPending.containsKey(board)
        } else {
            !isCurrent() || SubBoardSubscriptionOperations.pending(session, mParentFid, board)
        }
    }

    fun checkedFor(board: SubBoard): Boolean {
        val session = mSession
        if (session != null) return SubBoardSubscriptionOperations.checked(session, mParentFid, board)
        val change = mPending[board]
        return change?.isTargetChecked() ?: board.isChecked
    }

    fun submit(
        board: SubBoard,
        change: Change?,
        task: SubscribeSubBoardTask,
        subscribed: Boolean,
    ) {
        val session = mSession
            ?: throw IllegalStateException("Screen must attach its account session before saving")
        SubBoardSubscriptionOperations.submit(session, mParentFid, board, change, task, subscribed)
    }

    /** Compatibility for local owners; actual network callbacks use the UI-free static factory. */
    fun complete(board: SubBoard, change: Change?, success: Boolean): Boolean {
        val session = mSession
        if (session != null) {
            return SubBoardSubscriptionOperations.complete(session, mParentFid, board, change, success)
        }
        if (change == null || mPending[board] !== change) return false
        mPending.remove(board)
        board.isChecked = if (success) change.mTargetChecked else change.mOriginalChecked
        return true
    }

    /** Explicit local reset, never cancels/removes a registry operation. */
    fun clear() {
        mPending.clear()
    }

    class Change(originalChecked: Boolean) {
        internal val mOriginalChecked: Boolean = originalChecked
        internal val mTargetChecked: Boolean = !originalChecked

        fun isTargetChecked(): Boolean = mTargetChecked
    }
}
