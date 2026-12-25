package gov.anzong.androidnga.update

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixProgress
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val InstallUi.confirmLabel get() = when (phase) {
    InstallPhase.NOTES -> R.string.github_updater_update
    InstallPhase.DOWNLOADING -> R.string.github_updater_downloading
    InstallPhase.CHECKING, InstallPhase.READY -> R.string.github_updater_checking
    InstallPhase.DENIED, InstallPhase.SETTINGS -> R.string.github_updater_grant
    InstallPhase.HANDED_OFF -> R.string.github_updater_install
    else -> R.string.github_updater_retry
}

internal val InstallUi.dismissLabel get() = when (phase) {
    InstallPhase.DOWNLOADING -> R.string.github_updater_cancel_download
    InstallPhase.NOTES -> R.string.github_updater_cancel
    else -> R.string.github_updater_close
}

@Composable
internal fun GithubDownloadContent(state: InstallUi, miuix: Boolean, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val sample = state.progress
        if (sample == null) {
            val message = when (state.phase) {
                InstallPhase.DOWNLOADING -> R.string.github_updater_downloading
                InstallPhase.BROWSER_READY -> R.string.github_updater_browser_download
                InstallPhase.NETWORK_ERROR -> R.string.github_updater_download_error
                InstallPhase.STORAGE_ERROR -> R.string.github_updater_storage_error
                InstallPhase.INVALID_APK -> R.string.github_updater_invalid_apk
                InstallPhase.LAUNCH_ERROR -> R.string.github_updater_launch_error
                InstallPhase.SETTINGS, InstallPhase.DENIED -> R.string.github_updater_permission
                InstallPhase.HANDED_OFF -> R.string.github_updater_handed_off
                else -> R.string.github_updater_verify
            }
            DownloadText(stringResource(message), miuix)
            return@Column
        }
        val context = LocalContext.current
        fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
        DownloadText(stringResource(R.string.github_updater_transfer, sample.host), miuix)
        val fraction = sample.total?.let { sample.bytes.toFloat() / it }
        if (miuix) {
            MiuixProgress(progress = fraction, height = 6.dp)
        } else {
            val color = LocalClassicColors.current.accent
            if (fraction == null) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = color)
            else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth(), color = color)
        }
        val amount = if (sample.total == null) stringResource(R.string.github_updater_received, size(sample.bytes))
            else stringResource(R.string.github_updater_fraction, sample.bytes * 100 / sample.total, size(sample.bytes), size(sample.total))
        DownloadText(amount, miuix)
        val speed = stringResource(R.string.github_updater_speed, size(sample.bytesPerSecond))
        val eta = sample.secondsLeft?.let { stringResource(R.string.github_updater_eta, DateUtils.formatElapsedTime(it)) }
            ?: stringResource(if (sample.total == null) R.string.github_updater_eta_unknown else R.string.github_updater_eta_pending)
        DownloadText("$speed  ·  $eta", miuix, secondary = true)
        DownloadText(stringResource(R.string.github_updater_install_notice), miuix, secondary = true)
    }
}

@Composable
private fun DownloadText(text: String, miuix: Boolean, secondary: Boolean = false) {
    if (miuix) {
        val colors = MiuixTheme.colorScheme
        MiuixText(text, style = if (secondary) MiuixTheme.textStyles.paragraph else MiuixTheme.textStyles.body1,
            color = if (secondary) colors.onSurfaceVariantSummary else colors.onSurface)
    } else {
        val colors = LocalClassicColors.current
        Text(text, style = if (secondary) ClassicTextStyles.meta else ClassicTextStyles.body,
            color = if (secondary) colors.textSecondary else colors.textPrimary)
    }
}
