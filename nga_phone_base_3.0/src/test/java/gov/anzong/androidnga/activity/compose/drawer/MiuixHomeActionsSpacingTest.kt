package gov.anzong.androidnga.activity.compose.drawer

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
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
    @Test fun tabletSearchAndSettingsHaveSeparateTargetsInGlassMode() = verify(true, true, 12f)

    @Test
    @Config(qualifiers = "sw360dp-w360dp-h780dp-port-mdpi")
    fun phoneGlassAddsSpaceWithoutMovingThePlainButtons() {
        verify(false, true, 8f)
        verify(false, false, 0f)
    }

    private fun verify(expectTablet: Boolean, glass: Boolean, expectedGap: Float) {
        var searches = 0
        var settings = 0
        val actions = miuixHomeActions(false, { searches++ }, { settings++ })
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val activity = owner.get()
            val tablet = TabletSplit.isTabletDevice(activity)
            assertEquals(expectTablet, tablet)
            MiuixComposeTestWindow(activity).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = glass) {
                        val chrome = rememberMiuixChromeSurface()
                        Scaffold(topBar = { MiuixHomeTopBar("收藏板块", chrome, tablet, emptyList(), actions) }) { _ -> }
                    }
                }
                window.drawFrames(16)
                fun action(label: String) = window.semantics().single {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true &&
                        it.config.contains(SemanticsActions.OnClick) && !it.boundsInWindow.isEmpty
                }
                val search = action("搜索")
                val gear = action("设置")
                val left = search.boundsInWindow
                val right = gear.boundsInWindow
                assertEquals("search=$left settings=$right", expectedGap, right.left - left.right, 0.5f)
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

    @Test
    @Config(qualifiers = "sw360dp-w360dp-h780dp-port-mdpi")
    fun liquidHighlightTracksFractionalOffsetsAndReversesBeforeSelectionChanges() {
        val pager = PagerState(0) { 3 }
        val dragging = mutableStateOf(true)
        val selected = mutableStateOf("bookmark")
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        val surface = miuixHomeNavigationSurface("liquid", if (dragging.value) pager else null)
                        Scaffold(bottomBar = {
                            surface.bottomBar(selected.value, {}) { selected.value = it }
                        }) {
                            HorizontalPager(pager, Modifier.fillMaxSize().then(surface.contentModifier)) {
                                Box(Modifier.fillMaxSize())
                            }
                        }
                    }
                }
                fun centerX() = window.semantics(true).single {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "miuix_liquid_indicator"
                }.boundsInWindow.center.x
                window.drawFrames(24)
                val origin = centerX()
                val positions = listOf(60f, 60f, -60f, -60f).map { dx ->
                    pager.dispatchRawDelta(dx)
                    window.drawFrames(3)
                    centerX()
                }
                assertTrue("$positions", positions[1] > positions[0] && positions[0] > origin)
                assertEquals(positions[0], positions[2], 1f)
                assertEquals(origin, positions.last(), 1f)
                assertEquals("bookmark", selected.value)
                dragging.value = false
                window.drawFrames(4)
                selected.value = "profile"
                window.drawFrames(32)
                assertTrue(centerX() > positions[1])
            }
        }
    }
}
