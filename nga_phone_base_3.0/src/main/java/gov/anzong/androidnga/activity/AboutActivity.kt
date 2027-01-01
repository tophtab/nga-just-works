package gov.anzong.androidnga.activity

import android.content.Intent
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.justwen.androidnga.base.activity.ARouterConstants
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.classic.ClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.fragment.WebViewFragment
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.about.AboutActions
import gov.anzong.androidnga.ui.about.AboutScreen
import gov.anzong.androidnga.ui.about.AboutSection
import gov.anzong.androidnga.ui.about.LOGO_TAP_INTERVAL_MS
import gov.anzong.androidnga.ui.about.aboutLogoTapHandler
import gov.anzong.androidnga.ui.about.buildAboutSections
import gov.anzong.androidnga.ui.miuix.MiuixAboutPage
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.update.GithubUpdateDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sp.phone.ui.fragment.dialog.VersionUpgradeDialogFragment
import sp.phone.util.ARouterUtils
import sp.phone.util.FunctionUtils

internal fun FragmentActivity.appAboutSections(): List<AboutSection> {
    val registerTap = aboutLogoTapHandler(SystemClock::uptimeMillis) {
        startActivity(Intent(this, DeveloperModeActivity::class.java))
    }
    var pendingNotes: Job? = null
    fun appTap(fromIcon: Boolean) {
        pendingNotes?.cancel()
        val count = registerTap()
        // Only an isolated tap outside the logo opens notes; a dialog would intercept the next tap.
        if (fromIcon || count != 1) return
        pendingNotes = lifecycleScope.launch {
            delay(LOGO_TAP_INTERVAL_MS + 1)
            if (lifecycle.currentState == Lifecycle.State.RESUMED && !isFinishing && !supportFragmentManager.isStateSaved) {
                VersionUpgradeDialogFragment().show(supportFragmentManager, null)
            }
        }
    }
    return buildAboutSections(
        appName = getString(R.string.start_title),
        versionName = BuildConfig.VERSION_NAME,
        actions = AboutActions(
            onLogoTap = { appTap(fromIcon = true) },
            onAppRowTap = { appTap(fromIcon = false) },
            onOpenUrl = { url -> FunctionUtils.openUrlByDefaultBrowser(this, url) },
            onOpenLicense = { assetUrl ->
                ARouterUtils.build(ARouterConstants.ACTIVITY_FRAGMENT_TEMPLATE)
                    .withString("url", assetUrl)
                    .withString("fragment", WebViewFragment::class.java.name)
                    .navigation(this)
            },
            onOpenDebug = { ARouterUtils.navigation(ARouterConstants.ACTIVITY_DEBUG) },
        ),
    )
}

internal fun FragmentActivity.updatePreferences(onChange: () -> Unit): List<SettingsItem> {
    val auto = PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES
    return listOf(
        SettingsItem.Switch(
            key = auto,
            title = getString(R.string.github_updater_auto_check),
            summary = getString(R.string.github_updater_auto_check_summary),
            checked = PreferenceUtils.getData(auto, true),
            keywords = listOf("版本", "升级", "GitHub", "自动"),
        ) {
            PreferenceUtils.putData(auto, it)
            onChange()
        },
        SettingsItem.Action(
            PreferenceKey.KEY_GITHUB_CHECK_UPDATES, getString(R.string.github_updater_check),
            keywords = listOf("版本", "升级", "GitHub", "最新版"),
        ) { GithubUpdateDialog.checkManually(this) },
    )
}

class AboutActivity : BaseComposeActivity() {
    private val sections by lazy { appAboutSections() }

    override fun classicContainerColor(colors: ClassicColors): Color = colors.aboutWindowBackground

    override fun getTopAppBarData(): TopAppBarData =
        TopAppBarData(title = getString(R.string.title_about)).apply {
            navigationIconAction = { onBackPressedDispatcher.onBackPressed() }
        }

    @Composable
    override fun ContentView() {
        AboutScreen(sections = sections)
    }

    @Composable
    override fun MiuixContentView(page: MiuixPageContent) {
        // Legacy /activity/about links use the same combined page as Settings.
        var revision by remember { mutableIntStateOf(0) }
        val updates = remember(revision) { updatePreferences { revision++ } }
        MiuixAboutPage(page, this, updates)
    }
}
