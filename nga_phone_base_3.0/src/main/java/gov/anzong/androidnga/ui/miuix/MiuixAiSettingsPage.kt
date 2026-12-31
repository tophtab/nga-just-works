package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import sp.phone.ui.fragment.SettingsAiFragment
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Save
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val aiSaveIcon by lazy { MiuixIcons.Symbol.Save.toImageVector() }

/** Bound the preview, never the editor or the service ID. Keep the distinguishing suffix. */
internal fun aiSettingsPreview(value: String): String {
    val line = value.replace('\n', ' ').replace('\r', ' ')
    if (line.codePointCount(0, line.length) <= 56) return line
    return line.substring(0, line.offsetByCodePoints(0, 34)) + "…" +
        line.substring(line.offsetByCodePoints(line.length, -18))
}

@Composable
internal fun MiuixAiSettingsPage(page: MiuixPageContent, sections: List<SettingsSection>) {
    val actions = sections.flatMap { it.items }.filterIsInstance<SettingsItem.Action>()
    val test = actions.single { it.key == SettingsAiFragment.KEY_TEST }
    val prompt = actions.single { it.key == SettingsAiFragment.KEY_PROFILE_PROMPT }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 840.dp).fillMaxWidth().then(page.scrollModifier)
                .verticalScroll(rememberScrollState()).padding(miuixListPadding(page.padding, extraBottom = 24.dp)),
        ) {
            SmallTitle(stringResource(R.string.ai_settings_service_group))
            MiuixGroupCard {
                actions.forEach { if (it !== test && it !== prompt) AiFieldRow(it) }
            }
            SmallTitle(stringResource(R.string.ai_settings_profile_group))
            MiuixGroupCard { AiFieldRow(prompt) }
            // This action belongs to the grey page, not the last card. It never commits the draft.
            MiuixControlTextButton(
                text = test.title,
                onClick = test.onClick,
                enabled = test.enabled,
                minHeight = 48.dp,
                modifier = Modifier.padding(horizontal = MiuixCardHorizontalMargin).fillMaxWidth(),
            )
            Row(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp)
                    .semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Polite
                        if (!test.enabled) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!test.enabled) InfiniteProgressIndicator(color = MiuixTheme.colorScheme.primary)
                Text(
                    text = test.summary ?: stringResource(R.string.ai_settings_test_hint),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.body2,
                )
            }
        }
    }
}

@Composable
private fun AiFieldRow(item: SettingsItem.Action) {
    ArrowPreference(
        title = item.title,
        summary = item.summary?.let(::aiSettingsPreview),
        enabled = item.enabled,
        modifier = Modifier.miuixRowClip(),
        onClick = item.onClick,
    )
}
