package gov.anzong.androidnga.activity

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import com.justwen.androidnga.ui.compose.classic.ClassicScaffold
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixTopBarBlur
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixPreferenceScreen
import gov.anzong.androidnga.ui.settings.ClassicPreferenceScreen
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import gov.anzong.androidnga.ui.welcome.WelcomeFlow
import gov.anzong.androidnga.ui.welcome.WelcomeScreen
import sp.phone.theme.ThemeManager

class DeveloperModeActivity : BaseActivity() {
    private val guide by viewModels<WelcomeFlow>()

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            if (guide.replaying) {
                WelcomeScreen(guide)
                LaunchedEffect(guide.entered) {
                    if (guide.entered && !isFinishing && !isDestroyed) returnHome()
                }
            } else {
                DeveloperPage()
            }
        }
    }

    @Composable
    private fun DeveloperPage() {
        val title = stringResource(R.string.developer_mode)
        val back = { onBackPressedDispatcher.onBackPressed() }
        val replay = SettingsItem.Action(
            key = "replay_welcome",
            title = stringResource(R.string.developer_replay_welcome),
            showChevron = true,
            onClick = guide::replay,
        )
        val sections = listOf(SettingsSection(title = null, items = listOf(replay)))
        if (isMiuixStyle) {
            NgaMiuixTheme {
                MiuixPage(
                    title = title,
                    largeTitle = false,
                    topBarBlur = MiuixTopBarBlur.Settings,
                    onNavigationClick = back,
                ) { page ->
                    MiuixPreferenceScreen(sections, page, onEditText = {})
                }
            }
        } else {
            ClassicTheme {
                ClassicScaffold(TopAppBarData(title).apply { navigationIconAction = back }) {
                    ClassicPreferenceScreen(sections)
                }
            }
        }
    }

    private fun returnHome() {
        // Use a real launcher target, not an alias which may still refer to the previous style.
        val home = if (ThemeManager.getInstance().isMiuixStyle()) MiuixMainActivity::class.java else MainActivity::class.java
        startActivity(Intent.makeRestartActivityTask(ComponentName(this, home)))
        finish()
    }
}
