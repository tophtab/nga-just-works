package gov.anzong.androidnga.activity.compose.board

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source-contract regression: preserves the real Activity for pre-launch embedding.
 * This cannot prove rendered cold-start tablet frames. */
class BoardNavigationSourceContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val view = root.resolve("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt").readText()
    private val model = root.resolve("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/board/ForumBoardViewModel.kt").readText()

    @Test fun boardClickUsesTheCompositionActivityNotApplicationContext() {
        val tile = view.substring(view.indexOf("private fun ForumBoardGridItemView("), view.indexOf("private fun ForumBoardGridItemView(") + 2000)
        assertTrue("Resolve the actual host from Compose", tile.contains("val sourceActivity = LocalActivity.current"))
        assertTrue("No host must not fall back to Application navigation", tile.contains("clickEnabled && sourceActivity != null"))
        assertTrue("Pass the host into the board click", tile.contains("forumBoardViewModel.showTopicList(child, sourceActivity)"))
    }

    @Test fun routeRequiresATransientActivityAndPassesItToARouter() {
        assertTrue(model.contains("fun showTopicList(board: BoardEntity, sourceActivity: Activity)"))
        val route = model.substring(model.indexOf("fun showTopicList("), model.indexOf("private fun requestRemoteBoardList("))
        assertTrue("Activity must reach ARouter so it can prepare the target TaskFragment", route.contains(".navigation(sourceActivity)"))
        assertFalse("No application-context fallback", route.contains(".navigation()"))
        assertFalse("Do not retain an Activity in the shared ViewModel", Regex("(?:val|var)\\s+sourceActivity\\s*:").containsMatchIn(model))
    }
}
