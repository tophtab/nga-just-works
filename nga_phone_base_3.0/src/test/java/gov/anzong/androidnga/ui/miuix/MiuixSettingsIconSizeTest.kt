package gov.anzong.androidnga.ui.miuix

import android.app.Application
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixSettingsIconSizeTest {
    @Test fun settingsRowsUseMiuixRecommendedIconSizeAcrossRowTypes() {
        val icons = listOf(
            SettingsItem.Action("action", "外观与显示", icon = NgaMiuixIcons.Appearance, onClick = {}),
            SettingsItem.Switch("switch", "剪贴板链接", checked = false, icon = NgaMiuixIcons.Appearance, onCheckedChange = {}),
            SettingsItem.Choice("choice", "底栏样式", entries = listOf("样式"), values = listOf("one"),
                selectedValue = "one", icon = NgaMiuixIcons.Appearance),
            SettingsItem.TextInput("input", "USER AGENT", currentValue = "", icon = NgaMiuixIcons.Appearance),
        )
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        MiuixPage("设置", largeTitle = false, captureContentForBlur = false) { page ->
                            MiuixPreferenceScreen(
                                listOf(SettingsSection(null, icons)),
                                page,
                                onEditText = {},
                            )
                        }
                    }
                }
                window.drawFrames(24)
                val expected = 24f * controller.get().resources.displayMetrics.density
                icons.forEach { item ->
                    val icon = window.semantics(unmerged = true).single {
                        it.config.getOrNull(SemanticsProperties.TestTag) == "miuix-setting-icon-${item.key}"
                    }
                    assertEquals("${item.key} icon width", expected, icon.boundsInWindow.width, 1f)
                    assertEquals("${item.key} icon height", expected, icon.boundsInWindow.height, 1f)
                }
            }
        }
    }
}
