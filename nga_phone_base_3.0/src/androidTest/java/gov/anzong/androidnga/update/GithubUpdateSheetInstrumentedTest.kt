package gov.anzong.androidnga.update

import android.graphics.Rect
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import gov.anzong.androidnga.R
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Actual Material/Fragment inflation and restoration; requires an authorized device.
 * A local release fixture is rendered. No GitHub request, skip preference or external action is executed. */
@RunWith(AndroidJUnit4::class)
class GithubUpdateSheetInstrumentedTest {
    @get:Rule val classicAppearance = GithubUpdateAppearanceFixture(miuix = false)

    @Test fun releaseSheetInflatesAndRestoresWithFixedReachableActions() {
        val payload = """{
            "tag_name":"release-fixture-6.3.8", "draft":false, "prerelease":false,
            "html_url":"https://github.com/tophtab/nga-just-works/releases/tag/release-fixture-6.3.8",
            "published_at":"2026-11-29T14:55:24Z",
            "body":"Instrumented local release fixture.\n${(1..80).joinToString("\\n") { "* Release note $it" }}",
            "assets":[{"name":"NGA-Just-Works-6.3.8.apk","state":"uploaded",
            "browser_download_url":"https://github.com/tophtab/nga-just-works/releases/download/release-fixture-6.3.8/NGA-Just-Works-6.3.8.apk"}]
        }"""
        val release = requireNotNull(GithubReleaseParser.parse(payload))
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                GithubUpdateSheetFragment.newInstance(release).showNow(activity.supportFragmentManager, GithubUpdateSheetFragment.TAG)
            }
            verify(scenario)
            scenario.recreate()
            verify(scenario)
            scenario.onActivity { activity ->
                val sheet = activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG) as GithubUpdateSheetFragment
                sheet.requireView().findViewById<Button>(R.id.updater_cancel).performClick()
                activity.supportFragmentManager.executePendingTransactions()
                assertNull(activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG))
            }
        }
    }

    private fun verify(scenario: ActivityScenario<ReaderFixtureActivity>) {
        val deadline = android.os.SystemClock.uptimeMillis() + 5_000
        var sized = false
        do {
            scenario.onActivity { activity ->
                val sheet = activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG) as? GithubUpdateSheetFragment
                sized = (sheet?.view?.findViewById<Button>(R.id.updater_cancel)?.height ?: 0) > 0
            }
            if (!sized) android.os.SystemClock.sleep(50)
        } while (!sized && android.os.SystemClock.uptimeMillis() < deadline)
        assertTrue("The sheet must complete real window layout", sized)
        scenario.onActivity { activity ->
            val fragment = activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG) as GithubUpdateSheetFragment
            assertTrue(requireNotNull(fragment.dialog).isShowing)
            val root = fragment.requireView()
            assertEquals(root.context.getString(R.string.github_updater_title, "6.3.8"), root.findViewById<TextView>(R.id.updater_title).text.toString())
            assertTrue(root.findViewById<TextView>(R.id.updater_notes).text.toString().contains("Release note 80"))
            for (id in listOf(R.id.updater_cancel, R.id.updater_update, R.id.updater_more)) {
                val button = root.findViewById<android.view.View>(id)
                val actual = Rect()
                assertTrue("Action $id remains globally visible: $actual", button.getGlobalVisibleRect(actual))
                assertTrue("Action $id must be enabled and clickable", button.isEnabled && button.isClickable)
                assertTrue("Action $id has a full 48dp touch height: $actual", actual.height() >= 48 * root.resources.displayMetrics.density - 1)
            }
            assertNotNull(root.findViewById<ImageButton>(R.id.updater_more).contentDescription)
        }
    }
}
