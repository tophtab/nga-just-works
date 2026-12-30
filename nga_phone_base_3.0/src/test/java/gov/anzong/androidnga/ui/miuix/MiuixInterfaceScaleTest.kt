package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.preference.PreferenceManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.ui.settings.SettingsSection
import gov.anzong.androidnga.ui.settings.searchSettingsCategories
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.SettingsFragment

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixInterfaceScaleTest {
    private val key = PreferenceKey.KEY_MIUIX_UI_SCALE

    @Test fun liveDensityAppliesOnceAcrossNestedThemesAndPreservesSystemFontScale() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val prefs = PreferenceManager.getDefaultSharedPreferences(owner.get())
            val original = prefs.all[key] as? Int
            try {
                prefs.edit().remove(key).commit()
                MiuixComposeTestWindow(owner.get()).use { window ->
                    var fontScale = 0f
                    window.setContent {
                        CompositionLocalProvider(LocalDensity provides Density(1f, 1.4f)) {
                            Box {
                                Box(Modifier.testTag("outside").size(100.dp))
                                NgaMiuixTheme {
                                    Box(Modifier.testTag("outer").size(100.dp))
                                    NgaMiuixTheme {
                                        val scale = LocalDensity.current.fontScale
                                        SideEffect { fontScale = scale }
                                        Box(Modifier.testTag("inner").size(100.dp))
                                    }
                                }
                            }
                        }
                    }
                    fun checkWidth(expected: Int) {
                        window.drawFrames(8)
                        fun width(tag: String) = window.semantics().single {
                            it.config.getOrNull(SemanticsProperties.TestTag) == tag
                        }.size.width
                        assertEquals(100, width("outside"))
                        assertEquals(expected, width("outer"))
                        assertEquals(expected, width("inner"))
                        assertEquals(1.4f, fontScale, 0f)
                    }
                    checkWidth(100)
                    for ((stored, expected) in listOf(80 to 80, 107 to 107, 270 to 110, -1 to 80)) {
                        prefs.edit().putInt(key, stored).commit()
                        checkWidth(expected)
                    }
                    prefs.edit().putString(key, "bad").commit()
                    checkWidth(100)
                    prefs.edit().remove(key).commit()
                    checkWidth(100)
                }
            } finally {
                prefs.edit().apply { if (original == null) remove(key) else putInt(key, original) }.commit()
            }
        }
    }

    @Test fun appearanceSliderAndResetPersistAndTheSettingIsMiuixOnly() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val original = prefs.all[key] as? Int
        val manager = ThemeManager.getInstance()
        val style = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
        val previousStyle = style.getBoolean(manager)
        try {
            prefs.edit().remove(key).commit()
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
                val fragment = SettingsFragment()
                owner.get().supportFragmentManager.beginTransaction().add(fragment, "settings").commitNow()
                fun items() = fragment.findCategorySections(SettingsFragment.CATEGORY_APPEARANCE)
                    .flatMap { it.items }.filter { it.key == key }
                style.setBoolean(manager, false)
                assertTrue(items().isEmpty())
                style.setBoolean(manager, true)
                assertEquals("界面缩放", items().single().title)
                assertTrue(searchSettingsCategories(fragment.currentCategories(), "界面缩放")
                    .flatMap { it.items }.any { it.key == key })
                for (reset in listOf(false, true)) {
                    MiuixComposeTestWindow(owner.get()).use { window ->
                        window.setContent {
                            NgaMiuixTheme {
                                MiuixPage("设置", largeTitle = false) { page ->
                                    MiuixPreferenceScreen(listOf(SettingsSection(null, items())), page, onEditText = {})
                                }
                            }
                        }
                        window.drawFrames(18)
                        fun slider() = window.semantics(true).single { it.config.contains(SemanticsActions.SetProgress) }
                        val info = slider().config[SemanticsProperties.ProgressBarRangeInfo]
                        assertEquals(80f..110f, info.range)
                        assertEquals(if (reset) 96f else 100f, info.current, .1f)
                        val before = slider().size.height
                        fun textCenter(text: String) = window.semantics(true).single { node ->
                            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
                        }.boundsInWindow.center.y
                        assertEquals("percentage aligns with title", textCenter("界面缩放"),
                            textCenter(if (reset) "96%" else "100%"), 2f)
                        val resetButton = window.semantics().single { node ->
                            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { "界面缩放" in it } == true
                        }
                        val bounds = resetButton.boundsInWindow
                        val track = slider().boundsInWindow
                        val scale = bounds.width / 48f
                        assertEquals("keep the reset touch area inside the card edge", 12f,
                            (bounds.right - track.right) / scale, 2f)
                        val percent = window.semantics(true).single { node ->
                            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.endsWith("%") } == true
                        }.boundsInWindow
                        assertEquals("value sits beside reset", bounds.left, percent.right, 2f)
                        if (!reset) {
                            assertTrue(slider().config[SemanticsActions.SetProgress].action!!.invoke(96f))
                        } else {
                            assertTrue(resetButton.config[SemanticsActions.OnClick].action!!.invoke())
                        }
                        window.drawFrames(12)
                        assertEquals(if (reset) 100 else 96, prefs.getInt(key, 0))
                        assertTrue("slider itself should resize without reopening",
                            if (reset) slider().size.height > before else slider().size.height < before)
                    }
                }
            }
        } finally {
            style.setBoolean(manager, previousStyle)
            prefs.edit().apply { if (original == null) remove(key) else putInt(key, original) }.commit()
        }
    }
}
