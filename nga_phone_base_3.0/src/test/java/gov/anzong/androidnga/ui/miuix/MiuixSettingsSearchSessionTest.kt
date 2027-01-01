package gov.anzong.androidnga.ui.miuix

import android.Manifest
import android.app.Application
import android.content.res.Configuration
import androidx.lifecycle.Lifecycle
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.base.util.PermissionUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.searchSettingsCategories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.SettingsFragment
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w360dp-h800dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class MiuixSettingsSearchSessionTest : AiSettingsWindow() {
    private fun withSearch(check: MiuixComposeTestWindow.(SettingsFragment) -> Unit) {
        val fragment = SettingsFragment()
        withSettings(fragment = fragment) { check(fragment) }
    }

    private fun MiuixComposeTestWindow.query(text: String) {
        replace(text)
        drawFrames(8)
    }

    @Test fun typingReusesSearchChoicesOnlyUntilTheSearchIsCleared() = withSearch { fragment ->
        fun choices(text: String): List<String> {
            query(text)
            val result = fragment.currentSections().flatMap { it.items }
            val expected = searchSettingsCategories(fragment.currentCategories(), text).flatMap { it.items }
            assertEquals(expected.map { Triple(it.key, it.title, it.summary) }, result.map { Triple(it.key, it.title, it.summary) })
            return (result.single { it.key == PreferenceKey.KEY_IMAGE_DOMAIN } as SettingsItem.Choice).entries
        }
        val initial = choices("图")
        assertSame(initial, choices("图片"))
        assertSame(initial, choices(" 图床 "))
        query("")
        assertNotSame(initial, choices("图床"))
    }

    @Test fun searchUpdatesDependentSwitchesAndRejectsObsoleteActions() = withSearch { fragment ->
        val enabled = PreferenceKey.ENABLE_NOTIFIACTION
        val sound = PreferenceKey.NOTIFIACTION_SOUND
        val prefs = PreferenceUtils.getDefaultPreferences()
        val saved = prefs.all
        fun row(key: String) = fragment.currentSections().flatMap { it.items }.single { it.key == key } as SettingsItem.Switch
        try {
            prefs.edit().putBoolean(enabled, true).putBoolean(sound, false).apply()
            query("通知")
            val oldSound = row(sound)
            assertTrue(oldSound.enabled)
            PreferenceUtils.putData(enabled, false)
            drawFrames(8)
            assertFalse(row(sound).enabled)
            oldSound.onCheckedChange(true)
            assertFalse(prefs.getBoolean(sound, false))
            row(enabled).onCheckedChange(true)
            drawFrames(8)
            assertTrue(row(sound).enabled)
            val current = row(sound)
            query("")
            current.onCheckedChange(true)
            assertFalse(prefs.getBoolean(sound, false))
        } finally {
            prefs.edit().apply {
                for (key in listOf(enabled, sound)) if (key in saved) putBoolean(key, saved[key] as Boolean) else remove(key)
            }.commit()
        }
    }

    @Test fun returningToSearchOnlyAcceptsActionsFromTheResumedPage() = withSearch { fragment ->
        val host = fragment.requireActivity()
        query("源代码")
        fun about() = fragment.currentSections().flatMap { it.items }
            .single { it.key == PreferenceKey.KEY_ABOUT } as SettingsItem.Action
        fun moveTo(state: Lifecycle.State) {
            host.supportFragmentManager.beginTransaction().setMaxLifecycle(fragment, state).commitNow()
            drawFrames(8)
        }
        val beforePause = about()
        moveTo(Lifecycle.State.STARTED)
        val paused = about()
        moveTo(Lifecycle.State.RESUMED)
        beforePause.onClick()
        paused.onClick()
        assertEquals(null, fragment.activeCategoryId())
        about().onClick()
        assertEquals(SettingsFragment.CATEGORY_ABOUT, fragment.activeCategoryId())
    }

    @Test fun changingNotificationPermissionInvalidatesAnActiveSearch() = withSearch { fragment ->
        val host = fragment.requireActivity()
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val app = shadowOf(host.application)
        fun setPermission(granted: Boolean) {
            if (granted) app.grantPermissions(permission) else app.denyPermissions(permission)
        }
        val granted = PermissionUtils.hasPermission(host, permission)
        query("通知")
        fun sound() = fragment.currentSections().flatMap { it.items }
            .single { it.key == PreferenceKey.NOTIFIACTION_SOUND } as SettingsItem.Switch
        val original = sound().onCheckedChange
        assertSame(original, sound().onCheckedChange)
        try {
            setPermission(!granted)
            assertEquals(!granted, PermissionUtils.hasPermission(host, permission))
            assertNotSame(original, sound().onCheckedChange)
        } finally {
            setPermission(granted)
        }
    }

    @Suppress("DEPRECATION")
    @Test fun darkModeResultFollowsTheCurrentAppearanceAndLocale() = withSearch { fragment ->
        val theme = ThemeManager.getInstance()
        val miuix = theme.isMiuixStyle
        val resources = fragment.resources
        val config = Configuration(resources.configuration)
        query("夜间")
        fun dark() = fragment.currentSections().flatMap { it.items }
            .single { it.key == PreferenceKey.KEY_DARK_MODE_OPTION } as SettingsItem.Choice
        try {
            assertEquals("深色模式", dark().title)
            ReflectionHelpers.setField(theme, "mMiuixStyle", !miuix)
            assertEquals(!miuix, dark().inlineDarkMode != null)
            resources.updateConfiguration(Configuration(config).apply { setLocale(Locale.US) }, resources.displayMetrics)
            assertEquals("Dark mode", dark().title)
            assertEquals("Follow system", dark().entries.first())
        } finally {
            resources.updateConfiguration(config, resources.displayMetrics)
            ReflectionHelpers.setField(theme, "mMiuixStyle", miuix)
        }
    }

    @Test fun signedOutAccountCannotUseThePreviousSearchAction() = withSearch { fragment ->
        UserManager.addUserAndSelect("701", "fixture-session", "楼友")
        try {
            query("源代码")
            val old = fragment.currentSections().single().items.single() as SettingsItem.Action
            UserManager.clearUsersInMemory() // A version change without a preference write.
            old.onClick()
            assertEquals(null, fragment.activeCategoryId())
            (fragment.currentSections().single().items.single() as SettingsItem.Action).onClick()
            assertEquals(SettingsFragment.CATEGORY_ABOUT, fragment.activeCategoryId())
        } finally {
            UserManager.clearUsersInMemory()
        }
    }

    @Test fun activeSearchTracksChangesToTheFullDynamicModelSummary() = withSearch { fragment ->
        query("AI")
        val model = "demo-" + "test".repeat(16) + "model-family-v2" + "xyz".repeat(24)
        ReflectionHelpers.setField(fragment, "cachedAiModel", model)
        query("model-family-v2")
        val ai = fragment.currentSections().single().items.single()
        assertEquals(SettingsFragment.AI_SETTINGS_KEY, ai.key)
        assertEquals(aiSettingsPreview(model), ai.summary)
        ReflectionHelpers.setField(fragment, "cachedAiModel", null)
        query("model-family")
        assertTrue(fragment.currentSections().isEmpty())
    }
}
