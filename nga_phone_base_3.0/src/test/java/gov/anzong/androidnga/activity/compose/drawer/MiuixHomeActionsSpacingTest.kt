package gov.anzong.androidnga.activity.compose.drawer

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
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
    @Test fun tabletSearchAndSettingsHaveSeparateTargetsInGlassMode() {
        var searches = 0
        var settings = 0
        val actions = miuixHomeActions(false, { searches++ }, { settings++ })
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val activity = owner.get()
            val tablet = TabletSplit.isTabletDevice(activity)
            assertTrue(tablet)
            MiuixComposeTestWindow(activity).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = true) {
                        val chrome = rememberMiuixChromeSurface()
                        Scaffold(topBar = { MiuixHomeTopBar("收藏板块", chrome, tablet, emptyList(), actions) }) { _ -> }
                    }
                }
                window.drawFrames(16)
                fun action(label: String) = window.semantics().single {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true &&
                        it.config.contains(SemanticsActions.OnClick) && !it.boundsInWindow.isEmpty
                }
                val search = action("搜索用户")
                val gear = action("设置")
                val left = search.boundsInWindow
                val right = gear.boundsInWindow
                assertTrue("search=$left settings=$right gap=${right.left - left.right}", right.left - left.right >= 12f)
                assertEquals(left.center.y, right.center.y, 1f)
                assertTrue(left.top < 64f && left.width >= 44f && right.width >= 48f)
                assertTrue(requireNotNull(search.config[SemanticsActions.OnClick].action).invoke())
                assertEquals(1, searches)
                assertTrue(requireNotNull(gear.config[SemanticsActions.OnClick].action).invoke())
                assertEquals(1, settings)
                assertEquals(1, searches)
            }
        }
    }
}
