package gov.anzong.androidnga.ui.miuix

import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixBottomDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.DeveloperModeActivity
import gov.anzong.androidnga.activity.appAboutSections
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.about.AboutAppIcon
import gov.anzong.androidnga.ui.about.AboutItem
import gov.anzong.androidnga.ui.about.aboutItemInteraction
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.update.MiuixReleaseNotes
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback

private const val LOGO_TAPS = 5
private const val LOGO_TAP_INTERVAL_MS = 600L

/** One destination for the Settings category and the old direct About link. */
@Composable
internal fun MiuixAboutPage(page: MiuixPageContent, activity: FragmentActivity, updates: List<SettingsItem>) {
    val info = remember(activity) { activity.appAboutSections().flatMap { it.items }.associateBy { it.id } }
    val app = info.getValue("app_name")
    val version = info.getValue("version")
    val automatic = updates.first { it.key == PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES } as SettingsItem.Switch
    val check = updates.first { it.key == PreferenceKey.KEY_GITHUB_CHECK_UPDATES } as SettingsItem.Action
    var showChangelog by rememberSaveable { mutableStateOf(false) }
    val openChangelog = { showChangelog = true }
    val onLogoTap: () -> Unit = remember(activity) {
        var lastTap = 0L
        var taps = 0
        {
            val now = SystemClock.uptimeMillis()
            taps = if (now - lastTap <= LOGO_TAP_INTERVAL_MS) taps + 1 else 1
            lastTap = now
            if (taps == LOGO_TAPS) {
                taps = 0
                activity.startActivity(Intent(activity, DeveloperModeActivity::class.java))
            }
        }
    }
    InstalledChangelog(showChangelog) { showChangelog = false }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        AboutFluidBackground(Modifier.matchParentSize())
        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize().then(page.scrollModifier),
            contentPadding = miuixListPadding(page.padding, extraBottom = 28.dp),
        ) {
            item("identity") { AboutIdentity(app, version, onLogoTap) }
            item("updates") {
                MiuixGroupCard {
                    SwitchPreference(
                        title = automatic.title, summary = automatic.summary, checked = automatic.checked,
                        enabled = automatic.enabled, onCheckedChange = automatic.onCheckedChange,
                    )
                    ArrowPreference(
                        title = check.title, enabled = check.enabled, onClick = check.onClick,
                    )
                    ArrowPreference(title = stringResource(R.string.about_changelog), onClick = openChangelog)
                }
            }
            item("project") {
                SmallTitle(text = "项目与反馈")
                MiuixGroupCard {
                    for (id in listOf("source", "issues", "license")) {
                        val item = info.getValue(id)
                        ArrowPreference(title = if (id == "license") "开源许可" else item.title,
                            summary = item.subtitle, onClick = item.onClick)
                    }
                }
            }
            item("credits") {
                SmallTitle(text = "开发与致谢")
                MiuixGroupCard {
                    for (id in listOf("original_authors", "original_art", "disclaimer")) {
                        val item = info.getValue(id)
                        BasicComponent(title = item.title, summary = item.subtitle,
                            modifier = Modifier.miuixRowClip().aboutItemInteraction(item))
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledChangelog(show: Boolean, onDismiss: () -> Unit) {
    MiuixBottomDialog(
        show = show,
        title = stringResource(R.string.about_changelog_version, BuildConfig.VERSION_NAME),
        enableNestedScroll = false,
        onDismissRequest = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MiuixReleaseNotes(BuildConfig.INSTALLED_RELEASE_NOTES, Modifier.weight(1f, fill = false))
            MiuixControlTextButton(
                text = stringResource(android.R.string.ok), onClick = onDismiss, enabled = show,
                modifier = Modifier.fillMaxWidth(), minHeight = 48.dp,
            )
        }
    }
}

@Composable
private fun AboutIdentity(app: AboutItem, version: AboutItem, onLogoTap: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AboutAppIcon(
                iconRes = R.mipmap.ic_miuix_launcher,
                size = 88.dp,
                modifier = Modifier
                    .clickable(
                        interactionSource = null,
                        indication = remember { SinkFeedback() },
                        role = Role.Button,
                        onClick = onLogoTap,
                    )
                    .semantics { contentDescription = app.title }
                    .squircleSurface(colorResource(R.color.ic_miuix_launcher_background), cornerRadius = 24.dp),
            )
            Text(app.title, style = MiuixTheme.textStyles.title2, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
        }
        Text(
            "${version.title} ${version.subtitle}", style = MiuixTheme.textStyles.body2,
            modifier = Modifier.clip(CircleShape).background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = .66f))
                .clickable(onClickLabel = "查看发布版本", onClick = requireNotNull(version.onClick))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}
