package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixListCardItem
import gov.anzong.androidnga.ui.settings.DarkModeOption
import gov.anzong.androidnga.ui.settings.SettingsItem
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Theme-choice cards with a separate, immediately-applied follow-system switch. */
@Composable
internal fun MiuixDarkModePreference(item: SettingsItem.Choice) {
    val control = item.inlineDarkMode ?: return
    val light = item.values.indexOf(DarkModeOption.LIGHT).takeIf { it in item.entries.indices } ?: return
    val dark = item.values.indexOf(DarkModeOption.DARK).takeIf { it in item.entries.indices } ?: return
    val selected = if (control.followSystem) control.effectiveValue else item.selectedValue
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = MiuixCardHorizontalMargin),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DarkModePreviewCard(Modifier.weight(1f), item.entries[light], false,
                selected == DarkModeOption.LIGHT, item.enabled, "dark_mode_preview_light") {
                item.onValueSelected(DarkModeOption.LIGHT)
            }
            DarkModePreviewCard(Modifier.weight(1f), item.entries[dark], true,
                selected == DarkModeOption.DARK, item.enabled, "dark_mode_preview_dark") {
                item.onValueSelected(DarkModeOption.DARK)
            }
        }
        Spacer(Modifier.height(16.dp))
        MiuixListCardItem(0, 1, Modifier.fillMaxWidth()) {
            SwitchPreference(
                modifier = Modifier.testTag("dark_mode_follow_system"),
                title = control.followSystemTitle,
                checked = control.followSystem,
                enabled = item.enabled,
                onCheckedChange = control.onFollowSystemChange,
            )
        }
    }
}

@Composable
private fun DarkModePreviewCard(
    modifier: Modifier,
    title: String,
    dark: Boolean,
    selected: Boolean,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    // The preview is itself the artwork. Glass chrome would paint a second panel around the label.
    val colors = MiuixTheme.colorScheme
    val ring = RoundedCornerShape(20)
    Button(
        onClick = onClick,
        enabled = enabled,
        cornerRadius = 24.dp,
        modifier = modifier.testTag(tag).semantics { this.selected = selected },
        colors = ButtonDefaults.buttonColors(color = Color.Transparent),
        insideMargin = PaddingValues(0.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Canvas(
                Modifier.fillMaxWidth().aspectRatio(.96f)
                    .then(if (selected) Modifier.border(2.dp, colors.primary, ring) else Modifier)
                    .padding(5.dp).clip(ring),
            ) {
                // Scale the two sample rows with the preview, including on narrow split screens.
                drawRect(Brush.verticalGradient(listOf(Color(0xFF4E89FB), Color(0xFF63C5FB))))
                val w = size.width
                val h = size.height
                val panel = if (dark) Color.Black.copy(alpha = .17f) else Color.White.copy(alpha = .24f)
                val ink = if (dark) Color.White.copy(alpha = .40f) else Color(0xFF2970C8).copy(alpha = .62f)
                for (y in listOf(.20f, .52f)) {
                    drawRoundRect(panel, Offset(.075f*w, y*h), Size(.85f*w, .265f*h), CornerRadius(.085f*w))
                    drawRoundRect(ink, Offset(.15f*w, (y+.072f)*h), Size(.70f*w, .043f*h), CornerRadius(.025f*w))
                    drawRoundRect(ink, Offset(.15f*w, (y+.153f)*h), Size(.46f*w, .043f*h), CornerRadius(.025f*w))
                }
            }
            Text(
                title,
                Modifier.fillMaxWidth().padding(top = 8.dp),
                style = MiuixTheme.textStyles.body1,
                color = if (selected) colors.primary else colors.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}
