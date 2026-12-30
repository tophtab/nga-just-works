package gov.anzong.androidnga.ui.welcome

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.classicColorsFor
import com.justwen.androidnga.ui.compose.expressive.expressivePresetColorScheme
import com.justwen.androidnga.ui.compose.miuix.MiuixControlPopup
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuColumn
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuItem
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.drawer.MIUIX_BOTTOM_BAR_STYLES
import gov.anzong.androidnga.ui.settings.DarkModeOption
import sp.phone.common.Constants
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun WelcomeAppearance(draft: WelcomeDraft, dark: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewChoice(Modifier.weight(1f).testTag("welcome_classic"), stringResource(R.string.setting_ui_style_classic),
                classicPreview(draft.color, dark), draft.style == Constants.UI_STYLE_CLASSIC) {
                draft.style = Constants.UI_STYLE_CLASSIC
            }
            PreviewChoice(Modifier.weight(1f).testTag("welcome_miuix"), stringResource(R.string.setting_ui_style_miuix),
                miuixPreview(draft.bar, dark, draft.glass, false), draft.style == Constants.UI_STYLE_MIUIX) {
                draft.style = Constants.UI_STYLE_MIUIX
            }
            PreviewChoice(Modifier.weight(1f).testTag("welcome_expressive"), stringResource(R.string.welcome_expressive),
                expressivePreview(draft.preset, dark), draft.style == Constants.UI_STYLE_EXPRESSIVE) {
                draft.style = Constants.UI_STYLE_EXPRESSIVE
            }
        }
        MiuixGroupCard { ModeSelector(draft) }
        if (draft.style == Constants.UI_STYLE_MIUIX) {
            val titles = stringArrayResource(R.array.miuix_bottom_bar_style_entries)
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.welcome_bar), color = colors.onSurfaceVariant, fontSize = 14.sp)
                Text(stringResource(R.string.welcome_bar_api), color = colors.onSurfaceVariant, fontSize = 11.sp)
            }
            Column(Modifier.padding(horizontal = 12.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MIUIX_BOTTOM_BAR_STYLES.chunked(2).forEach { entries ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        entries.forEach { style ->
                            val supported = Build.VERSION.SDK_INT >= 33 || style == "classic" || style == "floating"
                            PreviewChoice(Modifier.weight(1f).testTag("welcome_bar_$style"),
                                titles[MIUIX_BOTTOM_BAR_STYLES.indexOf(style)], miuixPreview(style, dark, draft.glass, true),
                                draft.bar == style, bar = true, enabled = supported) { draft.bar = style }
                        }
                    }
                }
            }
            MiuixGroupCard(Modifier.padding(top = 10.dp)) {
                Column {
                    SwitchPreference(title = stringResource(R.string.setting_miuix_controls), checked = draft.glass,
                        onCheckedChange = { draft.glass = it })
                    Image(painterResource(if (dark) R.drawable.welcome_night_glass else R.drawable.welcome_day_glass),
                        stringResource(R.string.welcome_glass_example), contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                            .height(108.dp).clip(RoundedCornerShape(14.dp)))
                }
            }
        } else {
            MiuixGroupCard {
                Column {
                    if (draft.style == Constants.UI_STYLE_EXPRESSIVE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SwitchPreference(
                            title = stringResource(R.string.setting_title_expressive_dynamic_color),
                            summary = stringResource(R.string.welcome_dynamic_hint),
                            checked = draft.dynamic,
                            onCheckedChange = { draft.dynamic = it },
                        )
                    }
                    ColorSelector(draft, dark)
                }
            }
        }
    }
}

@Composable
private fun PreviewChoice(
    modifier: Modifier, title: String, @DrawableRes picture: Int, selected: Boolean,
    bar: Boolean = false, enabled: Boolean = true, click: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val border = if (selected) colors.primary else colors.onSurface.copy(alpha = .08f)
    val ink = if (selected) colors.primary else colors.onSurface
    val shape = RoundedCornerShape(17.dp)
    Column(modifier.clip(shape).background(if (selected) colors.primary.copy(alpha = .10f) else colors.surface)
        .border(if (selected) 2.dp else 1.dp, border, shape)
        .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = click).padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(picture), null, contentScale = ContentScale.Crop,
            alignment = if (bar) Alignment.Center else Alignment.TopCenter, alpha = if (enabled) 1f else .44f,
            modifier = Modifier.fillMaxWidth().height(if (bar) 40.dp else 170.dp).clip(RoundedCornerShape(12.dp)))
        Text(if (selected) "✓ $title" else title, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
            color = if (enabled) ink else ink.copy(alpha = .45f), fontSize = if (bar) 13.sp else 14.sp,
            lineHeight = 19.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun ModeSelector(draft: WelcomeDraft) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { expanded = true }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.settings_appearance_dark_mode), color = colors.onSurface, fontSize = 16.sp)
            Text(DarkModeOption.labelFor(draft.mode) + "  ⌄", color = colors.onSurfaceVariant, fontSize = 14.sp)
        }
        MiuixControlPopup(show = expanded, popupPositionProvider = MiuixPopupMenu.AnchoredMenuPositionProvider,
            alignment = PopupPositionProvider.Align.TopEnd, onDismissRequest = { expanded = false }) {
            MiuixMenuColumn {
                DarkModeOption.values.forEachIndexed { index, mode ->
                    MiuixMenuItem(DarkModeOption.labelFor(mode), DarkModeOption.values.size, draft.mode == mode, index) {
                        expanded = false
                        draft.mode = mode
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSelector(draft: WelcomeDraft, dark: Boolean) {
    val classic = draft.style == Constants.UI_STYLE_CLASSIC
    val colors = MaterialTheme.colorScheme
    if (classic && dark) {
        Text(stringResource(R.string.welcome_night_color), color = colors.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        return
    }
    val keys = stringArrayResource(if (classic) R.array.material_theme_value else R.array.expressive_color_scheme_value)
    val names = stringArrayResource(if (classic) R.array.material_theme else R.array.expressive_color_scheme)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(stringResource(if (classic) R.string.welcome_classic_color else R.string.welcome_color), color = colors.onSurface)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).selectableGroup(), horizontalArrangement = Arrangement.SpaceEvenly) {
            keys.forEachIndexed { index, key ->
                val swatch = if (classic) classicColorsFor(false, index).primary else expressivePresetColorScheme(key, false).primary
                val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && draft.dynamic
                val selected = if (classic) draft.color == index else !dynamic && draft.preset == key
                Box(Modifier.size(44.dp).semantics { contentDescription = names[index] }
                    .selectable(selected, role = Role.RadioButton) {
                        if (classic) draft.color = index else {
                            draft.dynamic = false
                            draft.preset = key
                        }
                    }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(30.dp).background(swatch, CircleShape), contentAlignment = Alignment.Center) {
                        if (selected) Text("✓", color = Color.White)
                    }
                }
            }
        }
    }
}

private fun classicPreview(index: Int, night: Boolean): Int = when (index) {
    0 -> if (night) R.drawable.welcome_night_classic_2 else R.drawable.welcome_day_classic_0
    1 -> if (night) R.drawable.welcome_night_classic_2 else R.drawable.welcome_day_classic_1
    else -> if (night) R.drawable.welcome_night_classic_2 else R.drawable.welcome_day_classic_2
}

private fun expressivePreview(preset: String, night: Boolean): Int = when (preset) {
    "terracotta" -> if (night) R.drawable.welcome_night_expressive_terracotta else R.drawable.welcome_day_expressive_terracotta
    "emerald" -> if (night) R.drawable.welcome_night_expressive_emerald else R.drawable.welcome_day_expressive_emerald
    "rose" -> if (night) R.drawable.welcome_night_expressive_rose else R.drawable.welcome_day_expressive_rose
    "ocean" -> if (night) R.drawable.welcome_night_expressive_ocean else R.drawable.welcome_day_expressive_ocean
    "citrus" -> if (night) R.drawable.welcome_night_expressive_citrus else R.drawable.welcome_day_expressive_citrus
    else -> if (night) R.drawable.welcome_night_expressive_violet else R.drawable.welcome_day_expressive_violet
}

private fun miuixPreview(style: String, night: Boolean, glass: Boolean, bar: Boolean): Int {
    return when (style) {
        "floating" -> when {
            bar && night -> R.drawable.welcome_bar_night_m_floating_0
            bar -> R.drawable.welcome_bar_day_m_floating_0
            night -> if (glass) R.drawable.welcome_night_m_floating_1 else R.drawable.welcome_night_m_floating_0
            else -> if (glass) R.drawable.welcome_day_m_floating_1 else R.drawable.welcome_day_m_floating_0
        }
        "os4" -> when {
            bar && night -> if (glass) R.drawable.welcome_bar_night_m_os4_1 else R.drawable.welcome_bar_night_m_os4_0
            bar -> if (glass) R.drawable.welcome_bar_day_m_os4_1 else R.drawable.welcome_bar_day_m_os4_0
            night -> if (glass) R.drawable.welcome_night_m_os4_1 else R.drawable.welcome_night_m_os4_0
            else -> if (glass) R.drawable.welcome_day_m_os4_1 else R.drawable.welcome_day_m_os4_0
        }
        "liquid" -> when {
            bar && night -> if (glass) R.drawable.welcome_bar_night_m_liquid_1 else R.drawable.welcome_bar_night_m_liquid_0
            bar -> if (glass) R.drawable.welcome_bar_day_m_liquid_1 else R.drawable.welcome_bar_day_m_liquid_0
            night -> if (glass) R.drawable.welcome_night_m_liquid_1 else R.drawable.welcome_night_m_liquid_0
            else -> if (glass) R.drawable.welcome_day_m_liquid_1 else R.drawable.welcome_day_m_liquid_0
        }
        else -> when {
            bar && night -> R.drawable.welcome_bar_night_m_classic_0
            bar -> R.drawable.welcome_bar_day_m_classic_0
            night -> if (glass) R.drawable.welcome_night_m_classic_1 else R.drawable.welcome_night_m_classic_0
            else -> if (glass) R.drawable.welcome_day_m_classic_1 else R.drawable.welcome_day_m_classic_0
        }
    }
}
