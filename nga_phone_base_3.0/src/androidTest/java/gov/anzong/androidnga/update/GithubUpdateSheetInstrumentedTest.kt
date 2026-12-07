package gov.anzong.androidnga.update

import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.ImageViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.shape.MaterialShapeDrawable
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
            // Exercise the real currently rendered Activity theme, before AND after recreation.
            // This is not a simulated brown/green/black or day/night execution matrix.
            val value = TypedValue()
            assertTrue(activity.theme.resolveAttribute(androidx.appcompat.R.attr.colorAccent, value, true))
            val accent = if (value.resourceId != 0) ContextCompat.getColor(activity, value.resourceId) else value.data
            val text = ContextCompat.getColor(activity, R.color.text_color)
            val title = root.findViewById<TextView>(R.id.updater_title)
            val notes = root.findViewById<TextView>(R.id.updater_notes)
            val update = root.findViewById<MaterialButton>(R.id.updater_update)
            val cancel = root.findViewById<MaterialButton>(R.id.updater_cancel)
            assertEquals(text, title.currentTextColor)
            assertEquals(text, notes.currentTextColor)
            assertEquals(ContextCompat.getColor(activity, R.color.github_updater_summary), root.findViewById<TextView>(R.id.updater_date).currentTextColor)
            assertEquals(accent, root.findViewById<TextView>(R.id.updater_version).currentTextColor)
            assertEquals(accent, notes.linkTextColors.defaultColor)
            assertEquals(accent, cancel.currentTextColor)
            assertEquals(accent, requireNotNull(update.backgroundTintList).getColorForState(update.drawableState, 0))
            assertTrue("Primary label must remain readable on the actual host accent", ColorUtils.calculateContrast(update.currentTextColor, accent) >= 4.5)
            assertTrue(update.currentTextColor == Color.WHITE || update.currentTextColor == Color.BLACK)
            val overflow = root.findViewById<ImageButton>(R.id.updater_more)
            assertTrue("Tint support must not rely on a host AppCompat inflater", overflow is androidx.appcompat.widget.AppCompatImageButton)
            assertEquals(text, ImageViewCompat.getImageTintList(overflow)?.defaultColor)
            assertEquals(Gravity.START or Gravity.CENTER_VERTICAL, title.gravity)
            assertEquals(title, (title.parent as ViewGroup).getChildAt(0))
            val density = root.resources.displayMetrics.density
            assertEquals(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 20f, root.resources.displayMetrics), title.textSize, 0.5f)
            assertEquals(4 * density, update.cornerRadius.toFloat(), 0.5f)
            assertEquals(4 * density, cancel.cornerRadius.toFloat(), 0.5f)
            val surface = requireNotNull(fragment.dialog).window!!.decorView.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            assertTrue("Material must still own its actual shaped surface", surface.background is MaterialShapeDrawable)
            val material = surface.background as MaterialShapeDrawable
            assertEquals(ContextCompat.getColor(activity, R.color.background_color), requireNotNull(material.fillColor).defaultColor)
            val bounds = RectF(0f, 0f, surface.width.toFloat(), surface.height.toFloat())
            assertEquals(16 * density, material.shapeAppearanceModel.topLeftCornerSize.getCornerSize(bounds), 0.5f)
            assertEquals(16 * density, material.shapeAppearanceModel.topRightCornerSize.getCornerSize(bounds), 0.5f)
        }
    }
}
