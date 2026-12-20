package sp.phone.mvp.model.entity

class TopicListInfo {

    var name: String? = null

    val subBoardList: ArrayList<SubBoard> = ArrayList()

    private val mThreadPageList: MutableList<ThreadPageInfo> = ArrayList()

    var threadPageList: MutableList<ThreadPageInfo>
        get() = mThreadPageList
        set(value) {
            mThreadPageList.clear()
            mThreadPageList.addAll(value)
        }

    fun addThreadPage(threadPage: ThreadPageInfo) {
        mThreadPageList.add(threadPage)
    }

    fun addSubBoard(subBoard: SubBoard) {
        subBoardList.add(subBoard)
    }

    private var moreHotTopics: Boolean = true

    fun hasMoreHotTopics(): Boolean = moreHotTopics

    fun setMoreHotTopics(more: Boolean) {
        moreHotTopics = more
    }

    private var hasNextPage: Boolean = true

    fun hasNextPage(): Boolean = hasNextPage

    fun setHasNextPage(hasNext: Boolean) {
        hasNextPage = hasNext
    }

    @JvmField
    var curTime: Int = 0
}
