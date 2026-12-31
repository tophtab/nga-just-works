package gov.anzong.androidnga.ui.welcome

import android.app.Application
import android.content.Intent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.fragment.app.FragmentActivity
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.AboutActivity
import gov.anzong.androidnga.activity.DeveloperModeActivity
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.activity.MiuixMainActivity
import gov.anzong.androidnga.activity.compose.drawer.NavigationDrawerFragment
import gov.anzong.androidnga.appearance.AppearanceExitController
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.service.ThemeManagerService
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.dialogNodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import gov.anzong.androidnga.ui.settings.DarkModeOption
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.theme.ThemeManager

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
// Launching the real drawer initializes process-wide account and theme owners.
// Use a distinct Robolectric sandbox, like the board rendering tests.
@Config(sdk = [35], application = Application::class,
    instrumentedPackages = ["gov.anzong.androidnga.ui.welcome"], qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WelcomeLaunchTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = PreferenceUtils.getDefaultPreferences()

    @Before fun prepare() {
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        ServiceRegistry.register<IThemeManagerService>(ThemeManagerService())
        AppearanceExitController.install(app)
        prefs.edit().clear()
            .putBoolean(PreferenceKey.ENABLE_NOTIFIACTION, false)
            .putBoolean(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, false).commit()
    }

    private fun launch(target: Class<out MainActivity> = MainActivity::class.java) =
        Robolectric.buildActivity(target, Intent(app, target).setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)).also {
            shadowOf(it.get()).setIsTaskRoot(true)
            it.setup()
            draw()
        }

    private lateinit var window: MiuixComposeTestWindow

    // Give each sandbox its own frame clock, including windows created by recreate().
    private fun withFrames(test: () -> Unit) {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { host ->
            MiuixComposeTestWindow(host.get()).use {
                window = it
                WindowRecomposerPolicy.withFactory({ window.recomposer }) { test() }
            }
        }
    }

    private fun draw() = window.drawFrames(18)

    private fun tags() = dialogNodes().map { it.second }
    private fun click(tag: String) {
        val node = tags().firstOrNull {
            it.config.getOrNull(SemanticsProperties.TestTag) == tag ||
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(tag) == true ||
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == tag } == true
        } ?: error("Missing control: $tag")
        val target = generateSequence(node) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
        check(target.config[SemanticsActions.OnClick].action!!.invoke())
        draw()
    }

    private fun assertAppearanceChoices(expected: String) {
        val styles = listOf("welcome_classic", "welcome_miuix", "welcome_expressive")
        val options = tags().filter { it.config.getOrNull(SemanticsProperties.TestTag) in styles }
        val selected = options.single { it.config[SemanticsProperties.Selected] }
        assertEquals("welcome_$expected", selected.config[SemanticsProperties.TestTag])
        assertEquals(styles, options.map { it.config[SemanticsProperties.TestTag] })
    }

    private fun assertHome(activity: MainActivity) {
        activity.supportFragmentManager.executePendingTransactions()
        assertFalse(activity.showingWelcome)
        assertFalse(activity.isFinishing)
        assertFalse(NgaUiStyle.appearanceExitInProgress)
        assertNotNull(activity.supportFragmentManager.findFragmentByTag(NavigationDrawerFragment::class.java.simpleName))
        assertFalse(tags().any { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("welcome_page_") == true })
    }

    @Test fun upgradeShowsWelcomeBeforeHome() = withFrames {
        prefs.edit().putInt(PreferenceKey.PREVIOUS_VERSION_CODE, 70013000)
            .putString(PreferenceKey.KEY_UI_STYLE, "expressive")
            .putInt(PreferenceKey.KEY_AVATAR_SIZE, 125)
            .putBoolean(PreferenceKey.SORT_BY_POST, true).apply()
        val initial = prefs.all.toMap()
        launch().use { owner ->
            val labels = tags().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
            assertTrue("Upgrade must show the first-launch actions", "跳过" in labels && "开始设置" in labels)
            assertTrue(prefs.getBoolean(WELCOME_SHOWN, false))
            click("welcome_primary")
            assertAppearanceChoices("expressive")
            click("welcome_classic")
            assertAppearanceChoices("classic")
            owner.get().onBackPressedDispatcher.onBackPressed()
            draw()
            click("welcome_skip")
            assertHome(owner.get())
            initial.forEach { (key, value) -> assertEquals(key, value, prefs.all[key]) }
        }
        prefs.edit().putInt(PreferenceKey.VERSION_CODE, 70014001).apply()
        launch(MiuixMainActivity::class.java).use { assertHome(it.get()) }
    }

    @Test fun freshInstallCompletesToHomeAndNeverReturnsToWizard() = withFrames {
        launch(MiuixMainActivity::class.java).use { owner ->
            click("welcome_primary")
            click("welcome_expressive")
            click("welcome_primary")
            val flow = ViewModelProvider(owner.get())[WelcomeFlow::class.java]
            assertEquals(2, flow.page)
            flow.draft.sizes[MiuixSizeOption.BODY] = 89
            owner.recreate()
            draw()
            assertEquals(2, ViewModelProvider(owner.get())[WelcomeFlow::class.java].page)
            assertEquals(4, tags().count { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("size_control_") == true })
            click("welcome_primary")
            click("welcome_ai")
            assertTrue(flow.editAi)
            flow.draft.set(WelcomeToggle.TABS, false)
            click("welcome_primary")
            assertHome(owner.get())
            assertEquals("expressive", ThemeManager.getInstance().getUiStyle())
            assertTrue(owner.get().isExpressiveStyle)
            assertEquals(89, prefs.getInt(PreferenceKey.KEY_WEBVIEW_TEXT_ZOOM, 0))
            assertFalse(prefs.getBoolean(PreferenceKey.KEY_BOARD_SUB_TABS, true))
        }
        launch().use { assertHome(it.get()) }
    }

    @Test fun welcomeDraftIsNotAppliedOnBackAndSkip() = withFrames {
        prefs.edit().putInt(PreferenceKey.PREVIOUS_VERSION_CODE, 70013000)
            .putBoolean(PreferenceKey.KEY_BOARD_SUB_TABS, false)
            .putBoolean(PreferenceKey.SHOW_POST_ATTACHMENTS, false).apply()
        launch().use { owner ->
            val flow = ViewModelProvider(owner.get())[WelcomeFlow::class.java]
            assertEquals("classic", flow.draft.style)
            assertFalse(flow.draft.checked(WelcomeToggle.TABS))
            assertFalse(flow.draft.checked(WelcomeToggle.ATTACHMENTS))
            click("welcome_primary")
            assertAppearanceChoices("classic")
            click("welcome_miuix")
            click("welcome_bar_liquid")
            click("welcome_primary")
            flow.draft.sizes[MiuixSizeOption.AVATAR] = 111
            repeat(2) { owner.get().onBackPressedDispatcher.onBackPressed(); draw() }
            assertEquals(0, flow.page)
            click("welcome_skip")
            assertHome(owner.get())
            assertFalse(prefs.contains(PreferenceKey.KEY_AVATAR_SIZE))
            assertFalse(prefs.contains(PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE))
            assertFalse(prefs.contains(PreferenceKey.KEY_UI_STYLE))
        }
    }

    @Test fun miuixWelcomeMenusUseSeparateIndicatorsAndKeepSelection() = withFrames {
        launch().use { owner ->
            val flow = ViewModelProvider(owner.get())[WelcomeFlow::class.java]
            click("welcome_primary")
            click("welcome_miuix")
            fun label(text: String) = tags().any { n ->
                n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
            }
            val current = DarkModeOption.labelFor(flow.draft.mode)
            assertTrue("Mode label should not contain an arrow glyph", label(current))
            click(current)
            val target = if (flow.draft.mode == DarkModeOption.DARK) DarkModeOption.LIGHT else DarkModeOption.DARK
            click(DarkModeOption.labelFor(target))
            assertEquals(target, flow.draft.mode)
            click("welcome_primary")
            click("welcome_primary")
            val optional = owner.get().getString(R.string.welcome_optional)
            assertTrue(label(optional))
            click("welcome_ai")
            assertTrue(flow.editAi && label(optional))
            click("welcome_ai")
            assertFalse(flow.editAi)
        }
    }

    @Test fun miuixEntryAppliesTheDraftOnce() = withFrames {
        launch().use { owner ->
            val flow = ViewModelProvider(owner.get())[WelcomeFlow::class.java]
            click("welcome_primary")
            assertAppearanceChoices("miuix")
            click("welcome_bar_os4")
            flow.draft.glass = false
            click("welcome_primary")
            click("welcome_primary")
            flow.draft.set(WelcomeToggle.ORDER, true)
            flow.draft.set(WelcomeToggle.ATTACHMENTS, false)
            flow.draft.set(WelcomeToggle.CLIPBOARD, false)
            click("welcome_primary")
            assertHome(owner.get())
            assertTrue(owner.get().isMiuixStyle)
            assertEquals("os4", prefs.getString(PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE, null))
            assertEquals("miuix", prefs.getString(PreferenceKey.KEY_MIUIX_CONTROL_STYLE, null))
            assertTrue(prefs.getBoolean(PreferenceKey.SORT_BY_POST, false))
            assertFalse(prefs.getBoolean(PreferenceKey.SHOW_POST_ATTACHMENTS, true))
            assertFalse(prefs.getBoolean(PreferenceKey.KEY_CLIPBOARD_NGA_LINK, true))
            flow.draft.set(WelcomeToggle.ORDER, false)
            flow.enter(false)
            assertTrue(prefs.getBoolean(PreferenceKey.SORT_BY_POST, false))
        }
    }

    @Test fun upgradedDynamicPaletteCanBeRestoredAfterSamplingAPreset() = withFrames {
        prefs.edit().putString(PreferenceKey.KEY_UI_STYLE, "expressive")
            .putBoolean(PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR, true).apply()
        launch().use { owner ->
            val draft = ViewModelProvider(owner.get())[WelcomeFlow::class.java].draft
            click("welcome_primary")
            assertAppearanceChoices("expressive")
            assertTrue(draft.dynamic)
            click("蔚海蓝")
            assertFalse(draft.dynamic)
            assertEquals("ocean", draft.preset)
            click("动态取色")
            assertTrue(draft.dynamic)
            repeat(3) { click("welcome_primary") }
            assertHome(owner.get())
            assertTrue(prefs.getBoolean(PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR, false))
        }
    }

    @Test fun aiFieldsProtectAndRestoreTheWindow() = withFrames {
        launch().use { owner ->
            repeat(3) { click("welcome_primary") }
            val flag = WindowManager.LayoutParams.FLAG_SECURE
            fun isProtected() = owner.get().window.attributes.flags and flag != 0
            fun decor() = owner.get().window.decorView
            val auto = decor().importantForAutofill
            val capture = decor().importantForContentCapture
            click("welcome_ai")
            assertTrue(isProtected())
            assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, decor().importantForAutofill)
            assertEquals(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS, decor().importantForContentCapture)
            click("welcome_ai")
            assertFalse(isProtected())
            assertEquals(auto, decor().importantForAutofill)
            assertEquals(capture, decor().importantForContentCapture)
            click("welcome_ai")
            owner.recreate()
            draw()
            assertTrue(isProtected())
            owner.get().onBackPressedDispatcher.onBackPressed()
            draw()
            assertFalse(isProtected())
            owner.get().window.addFlags(flag)
            click("welcome_primary")
            click("welcome_ai")
            assertTrue(isProtected())
        }
    }

    @Test fun reopeningWelcomeIsExplicitAndDoesNotResetTheFirstRunFlag() = withFrames {
        prefs.edit().putBoolean(WELCOME_SHOWN, true)
            .putInt(PreferenceKey.PREVIOUS_VERSION_CODE, 70013000)
            .putString(PreferenceKey.KEY_UI_STYLE, "miuix").apply()
        ThemeManager.getInstance().applySavedAppearance()
        Robolectric.buildActivity(AboutActivity::class.java).setup().use { about ->
            draw()
            repeat(5) { click(app.getString(R.string.start_title)) }
            val intent = requireNotNull(shadowOf(about.get()).nextStartedActivity)
            assertEquals(DeveloperModeActivity::class.java.name, intent.component?.className)
            Robolectric.buildActivity(DeveloperModeActivity::class.java, intent).setup().use { mode ->
                draw()
                assertTrue(tags().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "开发者模式" } == true })
                click("重新进入欢迎引导页")
                assertTrue(tags().any { it.config.getOrNull(SemanticsProperties.TestTag) == "welcome_page_0" })
                assertTrue(prefs.getBoolean(WELCOME_SHOWN, false))
                click("welcome_primary")
                assertAppearanceChoices("miuix")
                click("welcome_classic")
                mode.recreate()
                draw()
                assertAppearanceChoices("classic")
                mode.get().onBackPressedDispatcher.onBackPressed()
                draw()
                click("welcome_skip")
                assertEquals("miuix", prefs.getString(PreferenceKey.KEY_UI_STYLE, null))
                assertTrue(prefs.getBoolean(WELCOME_SHOWN, false))
                assertEquals(MiuixMainActivity::class.java.name, shadowOf(mode.get()).nextStartedActivity.component?.className)
            }
        }
        launch(MiuixMainActivity::class.java).use { assertHome(it.get()) }
    }

    @Test fun replayAppliesTheNewChoiceAndReturnsToTheMatchingHome() = withFrames {
        prefs.edit().putBoolean(WELCOME_SHOWN, true)
            .putString(PreferenceKey.KEY_UI_STYLE, "miuix").apply()
        ThemeManager.getInstance().applySavedAppearance()
        Robolectric.buildActivity(DeveloperModeActivity::class.java).setup().use { mode ->
            draw()
            click("重新进入欢迎引导页")
            click("welcome_primary")
            assertAppearanceChoices("miuix")
            click("welcome_classic")
            assertAppearanceChoices("classic")
            assertEquals("miuix", prefs.getString(PreferenceKey.KEY_UI_STYLE, null))
            repeat(3) { click("welcome_primary") }
            val home = requireNotNull(shadowOf(mode.get()).nextStartedActivity)
            assertEquals(MainActivity::class.java.name, home.component?.className)
            assertTrue(home.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
            assertEquals("classic", prefs.getString(PreferenceKey.KEY_UI_STYLE, null))
            assertTrue(mode.get().isFinishing)
        }
        launch().use { assertHome(it.get()) }
    }

    @Test fun interruptedFirstVisitIsNotOfferedOnNextLaunch() = withFrames {
        launch().use {
            assertTrue(it.get().showingWelcome)
            assertTrue(prefs.getBoolean(WELCOME_SHOWN, false))
        }
        launch().use { assertHome(it.get()) }
    }

    @Test fun invalidAiIsNotPersistedAndOmittingItUnblocksEntry() = withFrames {
        val flow = WelcomeFlow(app)
        flow.endpoint = "invalid endpoint"
        flow.enter(false)
        draw()
        assertTrue(flow.visible && flow.editAi && flow.error != null)
        assertFalse(prefs.contains(PreferenceKey.KEY_UI_STYLE))
        flow.omitAi()
        flow.enter(false)
        assertFalse(flow.visible)
        assertEquals("miuix", prefs.getString(PreferenceKey.KEY_UI_STYLE, null))
        assertEquals("", flow.endpoint)
    }
}
