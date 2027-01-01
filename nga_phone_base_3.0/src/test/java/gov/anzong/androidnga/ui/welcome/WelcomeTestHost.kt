package gov.anzong.androidnga.ui.welcome

import android.content.Intent
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.activity.compose.drawer.NavigationDrawerFragment
import gov.anzong.androidnga.appearance.AppearanceExitController
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.service.ThemeManagerService
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
abstract class WelcomeTestHost {
    protected val app get() = RuntimeEnvironment.getApplication()
    protected val prefs get() = PreferenceUtils.getDefaultPreferences()

    @Before fun prepare() {
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        ServiceRegistry.register<IThemeManagerService>(ThemeManagerService())
        AppearanceExitController.install(app)
        prefs.edit().clear()
            .putBoolean(PreferenceKey.ENABLE_NOTIFIACTION, false)
            .putBoolean(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, false).commit()
    }

    protected fun launch(target: Class<out MainActivity> = MainActivity::class.java) =
        Robolectric.buildActivity(target, Intent(app, target).setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)).also {
            shadowOf(it.get()).setIsTaskRoot(true)
            it.setup()
            draw()
        }

    internal lateinit var window: MiuixComposeTestWindow

    // Give each sandbox its own frame clock, including windows created by recreate().
    protected fun withFrames(motionScale: Float = 1f, test: () -> Unit) {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { host ->
            var clockMs = 0L
            MiuixComposeTestWindow(host.get(), { clockMs += 16L; clockMs }, motionScale).use {
                window = it
                WindowRecomposerPolicy.withFactory({ window.recomposer }) { test() }
            }
        }
    }

    protected fun draw() {
        window.drawFrames(18)
        // Keep rapid-tap flows fast. Only a live page change needs extra settling frames.
        repeat(32) {
            val labels = tags().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
            if (labels.none { it.startsWith("welcome_page_") } || "welcome_primary" in labels) return
            window.drawFrames(1)
        }
    }

    protected fun tags() = dialogNodes().map { it.second }
    protected fun tap(tag: String) {
        val node = tags().firstOrNull {
            it.config.getOrNull(SemanticsProperties.TestTag) == tag ||
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(tag) == true ||
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == tag } == true
        } ?: error("Missing control: $tag")
        val target = generateSequence(node) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
        check(target.config[SemanticsActions.OnClick].action!!.invoke())
    }

    protected fun click(tag: String) {
        tap(tag)
        draw()
    }

    protected fun assertHome(activity: MainActivity) {
        activity.supportFragmentManager.executePendingTransactions()
        assertFalse(activity.showingWelcome)
        assertFalse(activity.isFinishing)
        assertFalse(NgaUiStyle.appearanceExitInProgress)
        assertNotNull(activity.supportFragmentManager.findFragmentByTag(NavigationDrawerFragment::class.java.simpleName))
        assertFalse(tags().any { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("welcome_page_") == true })
    }
}
