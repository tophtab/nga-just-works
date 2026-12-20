package sp.phone.mvp.viewmodel

import java.util.Collections

/**
 * Plans the next topic pages that may be loaded before the reader opens them.
 */
object ArticlePagePrefetchPlanner {

    private const val PREFETCH_DISTANCE = 2

    @JvmStatic
    fun plan(currentPage: Int, totalPages: Int): List<Int> {
        if (currentPage < 1 || totalPages < 1 || currentPage >= totalPages) {
            return Collections.emptyList()
        }

        val pages = ArrayList<Int>(PREFETCH_DISTANCE)
        for (offset in 1..PREFETCH_DISTANCE) {
            val candidatePage = currentPage.toLong() + offset
            if (candidatePage < totalPages) {
                pages.add(candidatePage.toInt())
            }
        }
        return Collections.unmodifiableList(pages)
    }
}
