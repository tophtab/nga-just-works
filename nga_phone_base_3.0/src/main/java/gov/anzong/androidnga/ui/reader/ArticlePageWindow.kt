package gov.anzong.androidnga.ui.reader

import sp.phone.mvp.model.thread.ArticleRowPresentation

private const val MAX_PAGES = 12
private const val MAX_QUOTE_PAGE_HINTS = 128

/** Reserve space before launching a request. Prefetch jobs don't have a Loading entry. */
internal fun ArticleReaderUiState.evictionCandidate(
    incoming: Int,
    inFlight: Set<Int>,
    previousPage: Int?,
    quoteOrigin: Int?,
    requested: Int,
): Int? {
    if (pages.size + inFlight.size < MAX_PAGES || incoming in pages || incoming in inFlight) return null
    // Retire obsolete requests before readable pages, oldest first within each group.
    val occupied = inFlight + pages.keys
    if (occupied.size < MAX_PAGES) return null
    val keep = mutableSetOf(currentPage, previousPage, requested, pendingAnchor?.page, quoteOrigin)
    quoteReturnAnchors.takeLast(2).forEach { keep += it.page }
    // Offline pages need not be consecutive; neighbours are pager slots, not page numbers.
    val index = if (pageNumbers.isEmpty()) currentPage - 1 else pageNumbers.indexOf(currentPage)
    if (index >= 0) {
        keep += resolvedPageNumbers.getOrNull(index - 1)
        keep += resolvedPageNumbers.getOrNull(index + 1)
        keep += resolvedPageNumbers.getOrNull(index + 2)
    }
    // The chrome capture guard checks all loaded pages. Eviction alone must never re-enable it.
    keep += pages.entries.firstOrNull { (it.value as? ArticlePageState.Content)?.hasNativeVideo == true }?.key
    return occupied.firstOrNull { it !in keep }
}

/** Hints only: the reloaded page still has to contain the exact target before recording a return. */
internal class EvictedQuotePages {
    private data class Entry(val tid: Int, val pids: IntArray)
    private val pages = linkedMapOf<Int, Entry>()

    fun remember(content: ArticlePageState.Content, tid: Int) {
        val pids = buildList {
            for (floor in content.floors) {
                if (floor.tid != tid) continue
                if (floor.pid > 0) add(floor.pid)
                if (floor.lou == 0 && ArticleRowPresentation.hasFloor(floor.row)) add(0)
            }
        }
        if (pids.isEmpty()) return
        pages[content.page] = Entry(tid, pids.toIntArray())
        if (pages.size > MAX_QUOTE_PAGE_HINTS) pages.remove(pages.keys.first())
    }

    fun pageFor(tid: Int, pid: Int): Int? = pages.entries.firstOrNull { (_, entry) ->
        entry.tid == tid && pid in entry.pids
    }?.key

    fun forget(page: Int) { pages.remove(page) }
    fun clear() = pages.clear()
}