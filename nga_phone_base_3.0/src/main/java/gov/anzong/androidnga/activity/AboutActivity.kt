package gov.anzong.androidnga.activity

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.justwen.androidnga.base.activity.ARouterConstants
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.classic.ClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.fragment.WebViewFragment
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.about.AboutActions
import gov.anzong.androidnga.ui.about.AboutScreen
import gov.anzong.androidnga.ui.about.AboutSection
import gov.anzong.androidnga.ui.about.buildAboutSections
import gov.anzong.androidnga.ui.miuix.MiuixAboutPage
import sp.phone.ui.fragment.dialog.VersionUpgradeDialogFragment
import sp.phone.util.ARouterUtils
import sp.phone.util.FunctionUtils

class AboutActivity : BaseComposeActivity() {

    private val sections: List<AboutSection> by lazy {
        buildAboutSections(
            appName = getString(R.string.start_title),
            versionName = BuildConfig.VERSION_NAME,
            actions = AboutActions(
                onShowChangelog = { VersionUpgradeDialogFragment().show(supportFragmentManager, null) },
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
        MiuixAboutPage(page = page, sections = sections)
    }
}
