package gov.anzong.androidnga.ui.miuix

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.notification.MiuixRecentNotificationScreen
import gov.anzong.androidnga.ui.notification.NotificationUiState
import gov.anzong.androidnga.ui.notification.NotificationViewModel
import gov.anzong.androidnga.ui.settings.SettingsSearchBarState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixInlineControlsTest {
    @Test fun searchUsesCutoutClearButtonAndKeepsFieldAfterClearing() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                val query = mutableStateOf("板块")
                window.setContent {
                    NgaMiuixTheme {
                        MiuixSettingsSearchBar(SettingsSearchBarState(query.value) { query.value = it })
                    }
                }
                window.drawFrames(20)
                fun clear() = window.semantics().filter {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("清除") == true
                }
                val button = clear().single()
                val center = button.boundsInWindow.center
                val shot = window.capture()
                try {
                    val x = center.x.toInt()
                    val y = center.y.toInt()
                    val background = shot.getPixel(x - 14, y)
                    assertEquals("The cross is cut out of the circle", background, shot.getPixel(x, y))
                    assertTrue("The clear button must draw a circle", background != shot.getPixel(x + 7, y))
                } finally { shot.recycle() }
                assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(20)
                assertEquals("", query.value)
                assertTrue(clear().isEmpty())
                assertTrue(window.semantics().any { it.config.contains(SemanticsActions.SetText) })
            }
        }
    }

    @Test fun emptyNotificationsUseSecondaryTextAndFailuresStillOfferRetry() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                val state = mutableStateOf(NotificationUiState(isInitialLoading = false))
                var retries = 0
                var hintStyle = TextStyle.Default
                window.setContent {
                    NgaMiuixTheme {
                        hintStyle = MiuixTheme.textStyles.body2
                        MiuixPage("最近被喷", largeTitle = false) { page ->
                            MiuixRecentNotificationScreen(page, state.value, { retries++ }, {}, {}, {})
                        }
                    }
                }
                window.drawFrames(20)
                fun labels(value: String) = window.semantics().filter { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
                }
                val hint = labels(NotificationViewModel.EMPTY_MESSAGE).single()
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(hint.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                assertEquals(hintStyle.fontSize, layouts.single().layoutInput.style.fontSize)
                state.value = state.value.copy(errorMessage = "网络连接失败")
                window.drawFrames(12)
                assertTrue(labels(NotificationViewModel.EMPTY_MESSAGE).isEmpty())
                val retry = labels(owner.get().getString(R.string.btn_reload)).single()
                assertTrue(retry.config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals(1, retries)
            }
        }
    }
}
