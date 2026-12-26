package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixControlButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Preserve the original profile's paired information density without clipping long values. */
@Composable
internal fun MiuixMyProfileInfo(details: MiuixMyProfileDetails) {
    val fields = listOf(
        "邮箱" to details.email,
        "电话" to details.phone,
        "用户组" to details.group,
        "发帖数" to details.postCount,
        "金钱" to details.moneyLabel,
        "账号状态" to details.status,
        "注册时间" to details.registeredAt,
        "IP 属地" to (details.ipLocation?.takeIf(String::isNotBlank) ?: "暂无资料"),
    ) + listOfNotNull(details.mutedTime?.takeIf(String::isNotBlank)?.let { "禁言时间" to it })
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("基础信息", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface, modifier = Modifier.semantics { heading() })
        fields.chunked(2).forEachIndexed { rowIndex, pair ->
            Row(
                modifier = Modifier.fillMaxWidth().testTag("miuix_profile_info_row_$rowIndex"),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                pair.forEachIndexed { columnIndex, (label, value) ->
                    val index = rowIndex * 2 + columnIndex
                    ProfileInformationField(label, value,
                        modifier = Modifier.weight(1f).testTag("miuix_profile_field_$index"))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun MiuixMyProfileReputation(details: MiuixMyProfileDetails) {
    val fields = listOf("威望" to details.fame) + details.reputations.map { it.name to it.value }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("声望", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface, modifier = Modifier.semantics { heading() })
        Text("表示与 论坛/某版面/某用户 的关系", style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        fields.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                pair.forEach { (label, value) -> ProfileInformationField(label, value, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ProfileInformationField(label: String, value: String, modifier: Modifier) {
    val labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = labelColor, fontWeight = FontWeight.Medium)) { append("$label：") }
            append(value)
        },
        modifier = modifier,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurface,
    )
}

/** Direct page actions reuse the existing guarded callbacks; no popup or extra action owner. */
@Composable
internal fun MiuixMyProfileActionGrid(entries: List<MiuixDrawerEntry>) {
    if (entries.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("资料操作", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface, modifier = Modifier.semantics { heading() })
        entries.chunked(2).forEachIndexed { rowIndex, pair ->
            Row(
                modifier = Modifier.fillMaxWidth().testTag("miuix_profile_action_row_$rowIndex"),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                pair.forEachIndexed { columnIndex, entry ->
                    val index = rowIndex * 2 + columnIndex
                    MiuixControlButton(
                        onClick = entry.onClick,
                        modifier = Modifier.weight(1f).testTag("miuix_profile_action_$index"),
                        minWidth = 0.dp,
                        minHeight = 48.dp,
                        insideMargin = PaddingValues(12.dp),
                    ) {
                        Icon(entry.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(entry.title, modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body2)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
