package sp.phone.task

import gov.anzong.androidnga.core.board.data.BoardEntity
import kotlinx.coroutines.Job
import sp.phone.http.OnSimpleHttpCallBack

// Deliberately delivers late receipts even after cancellation to test the VM fence.
object SearchBoardTask {
    enum class Status { FOUND, EMPTY, FAILURE }

    class Result(
        @JvmField val status: Status,
        @JvmField val board: BoardEntity?,
    )

    class Pending(
        val query: String,
        private val callback: OnSimpleHttpCallBack<Result>,
    ) {
        val job: Job = Job()

        fun deliver(status: Status, fid: Int) {
            val board = if (status == Status.FOUND) {
                BoardEntity().apply {
                    this.fid = fid
                    this.name = "Synthetic board"
                }
            } else {
                null
            }
            callback.onResult(Result(status, board))
        }
    }

    @JvmField
    val requests: MutableList<Pending> = mutableListOf()

    @JvmStatic
    fun executeSearch(query: String, callback: OnSimpleHttpCallBack<Result>): Job {
        val pending = Pending(query, callback)
        requests.add(pending)
        return pending.job
    }
}
