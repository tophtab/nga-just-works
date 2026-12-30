package gov.anzong.androidnga.activity.compose.drawer

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import com.justwen.androidnga.ui.compose.miuix.toMiuixAction
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.TabletSplit
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Scaffold

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "sw800dp-w1100dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixHomeActionsSpacingTest {
    @Test fun tabletSearchAndOverflowHaveSeparateTargetsInGlassMode() {
        var searches = 0
        val actions = listOf(
            OptionMenuData("搜索", R.drawable.btn_ic_search, { searches++ }, OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW),
            OptionMenuData("设置", action = {}),
        ).map { it.toMiuixAction() }
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val activity = owner.get()
            val tablet = TabletSplit.isTabletDevice(activity)
            assertTrue(tablet)
            MiuixComposeTestWindow(activity).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = true) {
                        val chrome = rememberMiuixChromeSurface()
                        Scaffold(topBar = { MiuixHomeTopBar("NGA Just Works", chrome, tablet, emptyList(), actions) }) { _ -> }
                    }
                }
                window.drawFrames(16)
                fun action(label: String) = window.semantics().single {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true &&
                        it.config.contains(SemanticsActions.OnClick) && !it.boundsInWindow.isEmpty
                }
                val search = action("搜索")
                val more = action("更多选项")
                val left = search.boundsInWindow
                val right = more.boundsInWindow
                assertTrue("search=$left overflow=$right gap=${right.left - left.right}", right.left - left.right >= 12f)
                assertEquals(left.center.y, right.center.y, 1f)
                assertTrue(left.top < 64f && left.width >= 44f && right.width >= 48f)
                assertTrue(requireNotNull(search.config[SemanticsActions.OnClick].action).invoke())
                assertEquals(1, searches)
                assertTrue(requireNotNull(more.config[SemanticsActions.OnClick].action).invoke())
                window.drawFrames(40)
                assertTrue(window.semantics().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "设置" } == true })
                assertEquals(1, searches)
            }
        }
    }
}
