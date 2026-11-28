package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Exercises the actual production drawer; no Compose UI test dependency or NGA requests. */
@RunWith(AndroidJUnit4::class)
class HomeDrawerLayoutInstrumentedTest {
    @Test
    fun actualLayoutReservesSidebarAndRetainsContentAcrossModesAndRtl() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            val width = mutableStateOf(800f)
            val drawerWidth = mutableStateOf(300f)
            val direction = mutableStateOf(LayoutDirection.Ltr)
            var contentBounds = Rect.Zero
            var sheetBounds = Rect.Zero
            var contentIdentity: Any? = null
            var initialContentIdentity: Any? = null
            var persistent = false
            var drawerState: HomeDrawerState? = null
            var scope: CoroutineScope? = null
            val measured = AtomicReference(CountDownLatch(2))
            var density = 1f
            scenario.onActivity { activity ->
                assumeTrue(gov.anzong.androidnga.ui.TabletSplit.isTabletDevice(activity))
                density = activity.resources.displayMetrics.density
                val view = ComposeView(activity).apply {
                    setContent {
                        scope = androidx.compose.runtime.rememberCoroutineScope()
                        CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                            // The ComposeView root has the window's exact minimum constraints;
                            // use a loose child to exercise real pane widths inside that window.
                            Box(Modifier.fillMaxSize()) {
                                Box(Modifier.width(width.value.dp).height(480.dp)) {
                                    HomeNavigationDrawer(
                                        drawerWidth = drawerWidth.value.dp,
                                        gestureState = remember { HomeDrawerGestureState() },
                                        drawerContent = { _, _ ->
                                            Box(Modifier.fillMaxSize().onGloballyPositioned {
                                                sheetBounds = it.boundsInRoot()
                                                measured.get().countDown()
                                            })
                                        },
                                    ) { state, isPersistent ->
                                        drawerState = state
                                        persistent = isPersistent
                                        contentIdentity = remember { Any() }
                                        Box(Modifier.fillMaxSize().onGloballyPositioned {
                                            contentBounds = it.boundsInRoot()
                                            measured.get().countDown()
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue("Initial production drawer layout did not complete", measured.get().await(10, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            fun awaitMeasuredMode(targetWidth: Float, targetPersistent: Boolean, targetSheet: Float) {
                val ready = CountDownLatch(1)
                val deadline = android.os.SystemClock.uptimeMillis() + 5_000
                scenario.onActivity { activity ->
                    activity.window.decorView.postOnAnimation(object : Runnable {
                        override fun run() {
                            val expectedWidth = (targetWidth - if (targetPersistent) targetSheet else 0f) * density
                            if (persistent == targetPersistent && kotlin.math.abs(contentBounds.width - expectedWidth) < 1f) {
                                ready.countDown()
                            } else if (android.os.SystemClock.uptimeMillis() < deadline) {
                                activity.window.decorView.postOnAnimation(this)
                            }
                        }
                    })
                }
                assertTrue("The next Compose frame did not reach width=$targetWidth persistent=$targetPersistent", ready.await(6, TimeUnit.SECONDS))
            }
            initialContentIdentity = contentIdentity
            assertTrue(persistent)
            assertEquals(300f * density, contentBounds.left - sheetBounds.left, 1f)
            assertEquals(sheetBounds.right, contentBounds.left, 1f)
            assertEquals(500f * density, contentBounds.width, 1f)

            data class Case(val width: Float, val sheet: Float, val rtl: Boolean, val persistent: Boolean)
            for (case in listOf(
                Case(640f, 300f, false, false),
                Case(660f, 300f, false, true),
                Case(659f, 300f, false, false),
                Case(640f, 280f, false, true),
                Case(639f, 280f, false, false),
                Case(800f, 300f, true, true),
                Case(600f, 300f, true, false),
                Case(800f, 300f, false, true),
            )) {
                measured.set(CountDownLatch(2))
                scenario.onActivity {
                    width.value = case.width
                    drawerWidth.value = case.sheet
                    direction.value = if (case.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                }
                assertTrue("Layout did not complete for $case", measured.get().await(10, TimeUnit.SECONDS))
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                awaitMeasuredMode(case.width, case.persistent, case.sheet)
                assertEquals(case.toString(), case.persistent, persistent)
                assertSame("Changing drawer mode must not replace home content", initialContentIdentity, contentIdentity)
                if (case.persistent) {
                    assertEquals((case.width - case.sheet) * density, contentBounds.width, 1f)
                    assertEquals(case.sheet * density, sheetBounds.width, 1f)
                    if (case.rtl) assertEquals(contentBounds.right, sheetBounds.left, 1f)
                    else assertEquals(sheetBounds.right, contentBounds.left, 1f)
                } else {
                    assertEquals(case.width * density, contentBounds.width, 1f)
                    assertEquals(HomeDrawerValue.Closed, drawerState!!.settledValue)
                    assertFalse(drawerState!!.isVisible)
                    assertFalse("A closed overlay must be outside the content in $case", sheetBounds.overlaps(contentBounds))
                }
            }

            // A previously opened overlay must not return after a persistent-layout visit.
            fun changeWidth(value: Float) {
                measured.set(CountDownLatch(2))
                scenario.onActivity { width.value = value }
                assertTrue(measured.get().await(10, TimeUnit.SECONDS))
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                awaitMeasuredMode(value, value >= 660f, 300f)
                val report = android.os.Bundle()
                report.putString("stream", "\nDRAWER_MODE width=$value persistent=$persistent state=${System.identityHashCode(drawerState)} settled=${drawerState?.settledValue}\n")
                InstrumentationRegistry.getInstrumentation().sendStatus(0, report)
                assertEquals("Requested pane width must select its real mode", value >= 660f, persistent)
            }
            changeWidth(600f)
            val oldOverlay = drawerState!!
            val opened = CountDownLatch(1)
            scenario.onActivity {
                scope!!.launch {
                    oldOverlay.resetTo(HomeDrawerValue.Open)
                    opened.countDown()
                }
            }
            assertTrue(opened.await(10, TimeUnit.SECONDS))
            assertTrue(oldOverlay.isVisible)
            changeWidth(800f)
            changeWidth(600f)
            assertNotSame(oldOverlay, drawerState)
            assertEquals(HomeDrawerValue.Closed, drawerState!!.settledValue)
            assertFalse(drawerState!!.isVisible)
            assertSame(initialContentIdentity, contentIdentity)
        }
    }
}
