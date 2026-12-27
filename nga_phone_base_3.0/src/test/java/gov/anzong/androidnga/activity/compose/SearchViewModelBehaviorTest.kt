package gov.anzong.androidnga.activity.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchViewModelBehaviorTest {
    @Test
    fun clearHistoryRequestDoesNothingUntilConfirmedAndTargetsItsMode() {
        val request = SearchHistoryClearState()
        var clearedMode: Int? = null

        request.request(SearchViewModel.SEARCH_MODE_BOARD)
        assertEquals(SearchViewModel.SEARCH_MODE_BOARD, request.pendingMode)
        assertNull(clearedMode)

        request.dismiss()
        assertNull(request.pendingMode)
        assertNull(clearedMode)

        request.request(SearchViewModel.SEARCH_MODE_USER)
        request.confirm { clearedMode = it }
        request.confirm { error("Duplicate confirmation") }
        assertEquals(SearchViewModel.SEARCH_MODE_USER, clearedMode)
        assertNull(request.pendingMode)
    }
}
