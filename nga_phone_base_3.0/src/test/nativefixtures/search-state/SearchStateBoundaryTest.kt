import androidx.lifecycle.SavedStateHandle
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.activity.compose.SearchViewModel
import gov.anzong.androidnga.base.util.PreferenceUtils
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import sp.phone.task.SearchBoardTask

/** Real VM/history methods; Android/lifecycle/router/HTTP are controlled boundaries. */
class SearchStateBoundaryTest {
    private fun create(fid: Int = 0) = SearchViewModel(SavedStateHandle(mapOf("fid" to fid)))

    @Before fun reset() {
        PreferenceUtils.data.clear()
        AppRouter.navigations.clear()
        SearchBoardTask.requests.clear()
    }

    @Test fun homeOnlyOffersWholeSiteAndSendsNoBoardId() {
        val vm = create()
        assertEquals("Homepage selection must match its unscoped request", "all", vm.state.value!!.topicMode)
        assertEquals(listOf("全站" to "all"), vm.searchTopicData)
        vm.query("synthetic topic")
        assertFalse(AppRouter.navigations.single().args.containsKey("fid"))
    }

    @Test fun replacedBoardRequestNeverNavigates() {
        val vm = create()
        vm.selectMode(SearchViewModel.SEARCH_MODE_BOARD)
        vm.query("first")
        vm.query("later")
        assertTrue(SearchBoardTask.requests.first().job.isCancelled)
        SearchBoardTask.requests[1].deliver(SearchBoardTask.Status.FOUND, 42)
        SearchBoardTask.requests[0].deliver(SearchBoardTask.Status.FOUND, 41)
        assertEquals(listOf(42), AppRouter.navigations.map { it.args["fid"] })
    }

    @Test fun restoredBoardScopeAndUserSearchMatchTheSelectedOptions() {
        val handle = SavedStateHandle(mapOf("fid" to -17))
        val vm = SearchViewModel(handle)
        vm.query("topic")
        assertEquals(-17, AppRouter.navigations.single().args["fid"])
        vm.selectTopicMode("all")
        vm.includeContent(true)
        vm.selectMode(SearchViewModel.SEARCH_MODE_USER)
        vm.selectUserMode("uid")
        vm.edit("123")
        val next = SearchViewModel(SavedStateHandle(handle.snapshot()))
        assertEquals(vm.state.value, next.state.value)
        next.query(next.state.value!!.text)
        assertEquals("123", AppRouter.navigations.last().args["uid"])
        assertEquals(listOf("123"), next.keyList.value)
        next.selectMode(SearchViewModel.SEARCH_MODE_TOPIC)
        assertEquals(listOf("topic"), next.keyList.value)
        next.query("other")
        assertFalse(AppRouter.navigations.last().args.containsKey("fid"))
        assertEquals(1, AppRouter.navigations.last().args["content"])
    }

    @Test fun onlyFailureRetriesAndDuplicateReceiptsCannotOpenAnotherBoard() {
        val vm = create()
        vm.selectMode(SearchViewModel.SEARCH_MODE_BOARD)
        vm.query("x")
        vm.query("x")
        SearchBoardTask.requests.single().deliver(SearchBoardTask.Status.EMPTY, 0)
        assertEquals("EMPTY", vm.boardStatus.value!!.name)
        vm.retryBoard()
        assertEquals(1, SearchBoardTask.requests.size)
        vm.query("y")
        SearchBoardTask.requests.last().deliver(SearchBoardTask.Status.FAILURE, 0)
        assertEquals("FAILURE", vm.boardStatus.value!!.name)
        vm.retryBoard()
        vm.retryBoard()
        assertEquals(listOf("x", "y", "y"), SearchBoardTask.requests.map { it.query })
        assertEquals(listOf("y", "x"), vm.keyList.value)
        SearchBoardTask.requests.last().deliver(SearchBoardTask.Status.FOUND, 7)
        SearchBoardTask.requests.last().deliver(SearchBoardTask.Status.FOUND, 8)
        assertEquals(7, AppRouter.navigations.single().args["fid"])
    }

    @Test fun leavingEditingOrChangingTabInvalidatesLateCallbacks() {
        val vm = create()
        for (action in 0..2) {
            vm.selectMode(SearchViewModel.SEARCH_MODE_BOARD)
            vm.query("board $action")
            when (action) {
                0 -> vm.cancelBoardSearch()
                1 -> vm.edit("other")
                2 -> vm.selectMode(SearchViewModel.SEARCH_MODE_USER)
            }
            assertTrue(SearchBoardTask.requests.last().job.isCancelled)
            SearchBoardTask.requests.last().deliver(SearchBoardTask.Status.FOUND, 5)
            assertEquals("IDLE", vm.boardStatus.value!!.name)
        }
        assertTrue(AppRouter.navigations.isEmpty())
    }
}
