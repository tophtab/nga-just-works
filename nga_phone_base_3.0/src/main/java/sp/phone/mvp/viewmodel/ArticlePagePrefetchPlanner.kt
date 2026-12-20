package sp.phone.mvp.viewmodel

/**
 * Plans the next topic pages that may be loaded before the reader opens them.
 */
object ArticlePagePrefetchPlanner {

    private const val PREFETCH_DISTANCE = 2

    fun plan(currentPage: Int, totalPages: Int): List<Int> {
        if (currentPage < 1 || totalPages < 1 || currentPage >= totalPages) return emptyList()
        return (1..PREFETCH_DISTANCE).mapNotNull { offset ->
            (currentPage.toLong() + offset).takeIf { it < totalPages }?.toInt()
        }
    }
}
