package sp.phone.vote

import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowPresentation

/** The one shared classic/Miuix model seam. A read/rebind changes choice, never server totals. */
object PostVoteRows {
    @JvmStatic
    fun key(owner: String?, row: ThreadRowInfo?): PostVoteRepository.Key? {
        if (row == null || !ArticleRowPresentation.isPost(row)) return null
        return PostVoteRepository.Key.create(
            owner,
            row.tid,
            row.pid,
            ArticleRowPresentation.hasFloor(row),
            row.lou,
        )
    }

    @JvmStatic
    fun merge(
        repository: PostVoteRepository,
        owner: String?,
        rows: List<ThreadRowInfo?>?,
    ): List<ThreadRowInfo> {
        val changed = ArrayList<ThreadRowInfo>()
        if (rows == null) return changed
        for (row in rows) {
            if (row == null) continue
            val choice = repository.choice(key(owner, row))
            if (row.voteState != choice) {
                row.voteState = choice
                changed.add(row)
            }
        }
        return changed
    }

    @JvmStatic
    fun optimistic(row: ThreadRowInfo?, request: PostVoteRepository.Request?) {
        if (row != null && request != null) row.voteState = request.optimisticChoice
    }

    /** Only the request's original, still-bound row may receive its once-only result. */
    @JvmStatic
    fun apply(row: ThreadRowInfo?, result: PostVoteRepository.Result?) {
        if (row == null || result == null) return
        row.voteState = result.choice
        if (result.success) row.score = row.score + result.scoreDelta
    }
}
