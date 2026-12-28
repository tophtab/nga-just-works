package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import com.justwen.androidnga.ui.compose.miuix.MiuixAddButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlFab
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixListCardItem
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.glassControlsEnabled
import gov.anzong.androidnga.activity.compose.MiuixSearchPage
import gov.anzong.androidnga.activity.compose.SearchModel
import gov.anzong.androidnga.activity.compose.SearchViewModel
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.reader.MiuixReaderReplyFab
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixButtonSurfaceTest {
    @Test fun greySearchActionsFollowTheSwitchWithoutMovingHistoryTargets() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        // Match rememberMiuixPreference's current application, not a previously cached test context.
        @Suppress("DEPRECATION")
        val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(app)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val saved = prefs.getString(key, null)
        val history = SearchModel()
        val mode = SearchViewModel.SEARCH_MODE_TOPIC
        val previous = history.getSearchHistory(mode).toList()
        try {
            history.putHistory(mode, "glass-sample")
            val vm = SearchViewModel(SavedStateHandle())
            MiuixControls.setGlassEnabled(false, prefs)
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { activity ->
                MiuixComposeTestWindow(activity.get()).use { window ->
                    window.setContent { MiuixSearchPage(vm, {}, {}) }
                    fun sample(glass: Boolean) = run {
                        MiuixControls.setGlassEnabled(glass, prefs)
                        window.drawFrames(25)
                        val frame = window.capture()
                        listOf("search-history-clear-visual", "search-history-chip-visual").map { tag ->
                            val b = window.semantics(unmerged = true).first {
                                it.config.getOrNull(SemanticsProperties.TestTag) == tag && it.boundsInWindow.width > 0
                            }.boundsInWindow
                            if (tag == "search-history-clear-visual") {
                                val left = b.left.toInt()
                                val top = b.top.toInt()
                                val backdrop = frame.getPixel(left - 3, top + 2)
                                val surface = frame.getPixel(left + 5, b.center.y.toInt())
                                assertNotEquals("The clear pill must be visible", backdrop, surface)
                                assertNotEquals("Clear must have a semicircular end, glass=$glass", surface,
                                    frame.getPixel(left + 4, top + 2))
                                // Glass casts a shadow beyond the visual pill, but does not fill the hit box.
                                val outside = frame.getPixel(b.center.x.toInt(), top - 4)
                                if (glass) assertNotEquals("The glass fill ends at the pill", surface, outside)
                                else assertEquals(backdrop, outside)
                            }
                            b to frame.getPixel(b.left.toInt() + 5, b.center.y.toInt())
                        }.also { frame.recycle() }
                    }
                    val normal = sample(false)
                    val glass = sample(true)
                    assertEquals(normal.map { it.first }, glass.map { it.first })
                    normal.indices.forEach { assertNotEquals("Grey search action $it must follow glass", normal[it].second, glass[it].second) }
                    assertEquals(normal, sample(false))
                }
            }
        } finally {
            prefs.edit().putString(key, saved).commit()
            val cleanup = SearchViewModel(SavedStateHandle())
            cleanup.clearHistory(mode)
            previous.asReversed().forEach { history.putHistory(mode, it) }
        }
    }

    @Test fun postAndReplyUseDistinctSurfacesAndOneGestureOwnerInBothStyles() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { activity ->
            MiuixComposeTestWindow(activity.get()).use { window ->
                val floating = mutableStateOf(false)
                val calls = mutableListOf<String>()
                window.setContent {
                    NgaMiuixTheme(glassControls = floating.value) {
                        Row(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                            MiuixAddButton({ calls += "post" }, "发帖")
                            MiuixReaderReplyFab({ calls += "reply" }, { calls += "refresh" })
                        }
                    }
                }
                val fills = mutableListOf<Int>()
                for (glass in listOf(false, true)) {
                    floating.value = glass
                    window.drawFrames(20)
                    val bitmap = window.capture()
                    fun action(label: String, hold: Boolean = false) {
                        val button = window.semantics().single {
                            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
                        }
                        val center = button.boundsInWindow.center
                        if (!hold) fills += bitmap.getPixel(center.x.toInt(), center.y.toInt() - 20)
                        val down = SystemClock.uptimeMillis()
                        fun send(action: Int) {
                            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, center.x, center.y, 0)
                            try { window.decor.dispatchTouchEvent(event) } finally { event.recycle() }
                            window.drawFrames(3)
                        }
                        send(MotionEvent.ACTION_DOWN)
                        if (hold) window.drawFrames(ViewConfiguration.getLongPressTimeout() / 16 + 4)
                        send(MotionEvent.ACTION_UP)
                    }
                    action("发帖")
                    action("回复")
                    action("回复", hold = true)
                    assertEquals(listOf("post", "reply", "refresh"), calls)
                    calls.clear()
                }
                assertNotEquals(fills[0], fills[2])
                assertNotEquals(fills[1], fills[3])
            }
        }
    }

    @Test fun liveStyleSwitchChangesPageButtonsButNotWhiteCardsOrTheirMenuPreference() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { activity ->
            MiuixComposeTestWindow(activity.get()).use { window ->
                val floating = mutableStateOf(false)
                val clicks = mutableListOf<String>()
                @Composable fun Buttons(host: String) {
                    val menus = glassControlsEnabled
                    val click = { clicks.add("$host:$menus"); Unit }
                    Row {
                        MiuixControlButton(onClick = click, modifier = Modifier.testTag(host),
                            colors = ButtonDefaults.buttonColors(color = Color.Magenta)) { Text("操作") }
                        MiuixControlTextButton("确认", click, Modifier.testTag("$host-text"))
                        MiuixControlIconButton(click, Modifier.testTag("$host-icon")) { Text("+") }
                        MiuixControlFab(click, Modifier.testTag("$host-fab")) { Text("发帖") }
                    }
                }
                window.setContent {
                    NgaMiuixTheme(glassControls = floating.value) {
                        Column(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                            Buttons("page")
                            MiuixGroupCard { Buttons("group") }
                            MiuixListCardItem(0, 1) { Buttons("item") }
                        }
                    }
                }
                fun node(tag: String) = window.semantics(unmerged = true).single {
                    it.config.getOrNull(SemanticsProperties.TestTag) == tag
                }
                fun crop(bitmap: Bitmap, tag: String): Bitmap {
                    val b = node(tag).boundsInWindow
                    assertTrue("$tag rendered", b.width > 0 && b.height > 0)
                    return Bitmap.createBitmap(bitmap, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt())
                }
                window.drawFrames(16)
                val before = window.capture()
                floating.value = true
                window.drawFrames(16)
                val after = window.capture()
                assertFalse("The grey page must switch to glass", crop(before, "page").sameAs(crop(after, "page")))
                // The stock and Glass FAB defaults both have a solid primary fallback. On
                // unrecorded surfaces, check the actual fill rather than shadows or hit bounds.
                val solidFab = crop(before, "page-fab")
                val glassFab = crop(after, "page-fab")
                assertNotEquals("Posting needs a distinct glass surface even without a recording",
                    solidFab.getPixel(30, 10), glassFab.getPixel(30, 10))
                for (host in listOf("group", "item")) {
                    for (suffix in listOf("", "-text", "-icon", "-fab")) {
                        val tag = host + suffix
                        assertTrue("$tag must remain stock", crop(before, tag).sameAs(crop(after, tag)))
                    }
                    assertTrue(node(host).config[SemanticsActions.OnClick].action!!.invoke())
                }
                assertEquals(listOf("group:true", "item:true"), clicks)
            }
        }
    }
}
