package gov.anzong.androidnga.activity

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixTopBarBlur
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.welcome.WelcomeFlow
import gov.anzong.androidnga.ui.welcome.WelcomeScreen
import sp.phone.theme.ThemeManager
import top.yukonga.miuix.kmp.preference.ArrowPreference

class DeveloperModeActivity : BaseActivity() {
    private val guide by viewModels<WelcomeFlow>()

    override fun onCreate(savedInstanceState: Bundle?) {
        setComposeEnabled(true)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            if (guide.replaying) {
                WelcomeScreen(guide)
                LaunchedEffect(guide.entered) {
                    if (guide.entered && !isFinishing && !isDestroyed) returnHome()
                }
            } else NgaMiuixTheme {
                MiuixPage(
                    title = stringResource(R.string.developer_mode),
                    largeTitle = false,
                    topBarBlur = MiuixTopBarBlur.Settings,
                    onNavigationClick = { onBackPressedDispatcher.onBackPressed() },
                ) { page ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().then(page.scrollModifier),
                        contentPadding = miuixListPadding(page.padding),
                    ) {
                        item {
                            MiuixGroupCard(Modifier.padding(top = 12.dp)) {
                                ArrowPreference(title = stringResource(R.string.developer_replay_welcome), onClick = guide::replay)
                            }
                        }
                    }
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
