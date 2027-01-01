package gov.anzong.androidnga.ui.welcome

import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.ClassicSwitch
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import gov.anzong.androidnga.R
import sp.phone.common.Constants
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun WelcomeHabits(flow: WelcomeFlow, style: String) {
    val draft = flow.draft
    val miuix = style == Constants.UI_STYLE_MIUIX
    val classic = style == Constants.UI_STYLE_CLASSIC
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 10.dp)) {
        listOf(
            R.string.welcome_board_group to listOf(WelcomeToggle.ORDER, WelcomeToggle.TABS),
            R.string.welcome_read_group to listOf(WelcomeToggle.ATTACHMENTS, WelcomeToggle.SIGNATURE),
            R.string.welcome_account_group to listOf(WelcomeToggle.CLIPBOARD, null),
        ).forEachIndexed { group, (title, items) ->
            if (classic && group != 0) HorizontalDivider(color = LocalClassicColors.current.divider)
            if (miuix) {
                SmallTitle(text = stringResource(title))
            } else {
                Text(stringResource(title), color = LocalClassicColors.current.accent,
                    fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = if (classic) 16.dp else 24.dp, top = 12.dp, bottom = 7.dp))
            }
            val rows: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth()) {
                    items.forEachIndexed { i, item ->
                        val (name, note) = when (item) {
                            WelcomeToggle.ORDER -> R.string.setting_title_sort_by_post to null
                            WelcomeToggle.TABS -> R.string.setting_title_board_sub_tabs to R.string.welcome_board_hint
                            WelcomeToggle.ATTACHMENTS -> R.string.title_show_post_attachments to R.string.summary_show_post_attachments
                            WelcomeToggle.SIGNATURE -> R.string.showSignature to null
                            WelcomeToggle.CLIPBOARD -> R.string.setting_clipboard_nga_link_title to R.string.welcome_clipboard_hint
                            null -> R.string.welcome_checkin to R.string.welcome_checkin_hint
                        }
                        val label = stringResource(name)
                        val hint = note?.let { stringResource(it) }
                        val checked = if (item != null) draft.checked(item) else draft.signIn
                        val change: (Boolean) -> Unit = { enabled ->
                            if (item != null) draft.set(item, enabled) else draft.signIn = enabled
                        }
                        if (miuix) {
                            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp),
                                color = colors.onSurface.copy(alpha = .08f))
                            SwitchPreference(title = label, summary = hint, checked = checked,
                                enabled = !flow.saving, onCheckedChange = change)
                        } else {
                            val surface = if (classic) Modifier else Modifier
                                .padding(horizontal = 12.dp, vertical = 1.dp)
                                .clip(ExpressiveShapes.segmentedItem(i, items.size))
                                .background(LocalClassicColors.current.rowPrimary)
                            Row(surface.fillMaxWidth().toggleable(checked, enabled = !flow.saving,
                                role = Role.Switch, onValueChange = change).heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                RowCopy(label, hint, Modifier.weight(1f))
                                ClassicSwitch(checked, onCheckedChange = null, enabled = !flow.saving)
                            }
                        }
                    }
                }
            }
            if (miuix) MiuixGroupCard(content = rows) else rows()
        }
        if (!miuix) Spacer(Modifier.height(12.dp))
        val aiContent: @Composable () -> Unit = { AiFields(flow, miuix) }
        when {
            miuix -> MiuixGroupCard(content = aiContent)
            classic -> {
                HorizontalDivider(color = LocalClassicColors.current.divider)
                aiContent()
            }
            else -> Column(Modifier.padding(horizontal = 12.dp).clip(ExpressiveShapes.card)
                .background(LocalClassicColors.current.rowPrimary)) { aiContent() }
        }
    }
    LaunchedEffect(flow.editAi, flow.error) {
        if (flow.editAi) {
            androidx.compose.runtime.withFrameNanos { }
            scroll.scrollTo(scroll.maxValue)
        }
    }
}

@Composable
private fun RowCopy(title: String, summary: String?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        Text(title, color = colors.onSurface, fontSize = 16.sp, lineHeight = 23.sp)
        if (summary != null) Text(summary, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun AiFields(flow: WelcomeFlow, miuix: Boolean) {
    val colors = MaterialTheme.colorScheme
    val window = LocalActivity.current?.window
    DisposableEffect(window, flow.editAi) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val decor = window?.decorView
        val autofill = decor?.importantForAutofill
        val editing = flow.editAi
        val capture = if (editing && Build.VERSION.SDK_INT >= 30) decor?.importantForContentCapture else null
        val protect = editing && window != null && window.attributes.flags and flag == 0
        if (protect) window.addFlags(flag)
        if (editing && decor != null) {
            decor.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= 30) {
                decor.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            }
        }
        onDispose {
            if (protect) window.clearFlags(flag)
            if (editing && decor != null) {
                if (autofill != null) decor.importantForAutofill = autofill
                if (capture != null) decor.importantForContentCapture = capture
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().testTag("welcome_ai").clickable(enabled = !flow.saving) {
            flow.editAi = !flow.editAi
        }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RowCopy(stringResource(R.string.ai_settings_title), stringResource(R.string.welcome_ai_hint), Modifier.weight(1f))
            val optional = stringResource(R.string.welcome_optional)
            if (miuix) {
                val tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                Text(optional, style = MiuixTheme.textStyles.body2, color = tint)
                Spacer(Modifier.size(6.dp))
                Icon(
                    painter = rememberSymbolPainter(if (flow.editAi) MiuixIcons.Symbol.ExpandLess else MiuixIcons.Symbol.ExpandMore),
                    contentDescription = null, tint = tint, modifier = Modifier.size(16.dp),
                )
            } else {
                Text(optional + if (flow.editAi) "  ⌃" else "  ⌄", color = colors.onSurfaceVariant, fontSize = 14.sp)
            }
        }
        if (!flow.editAi) return@Column
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AiInput(R.string.ai_settings_endpoint_title, flow.endpoint, KeyboardType.Uri, flow) { flow.endpoint = it }
            AiInput(R.string.ai_settings_key_title, flow.secret, KeyboardType.Password, flow) { flow.secret = it }
            AiInput(R.string.ai_settings_model_title, flow.model, KeyboardType.Text, flow) { flow.model = it }
            flow.error?.let { Text(it, color = colors.error, fontSize = 14.sp) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.welcome_ai_note), Modifier.weight(1f),
                    color = colors.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
                TextButton(onClick = flow::omitAi, enabled = !flow.saving) { Text(stringResource(R.string.welcome_ai_omit)) }
            }
        }
    }
}

@Composable
private fun AiInput(label: Int, value: String, type: KeyboardType, flow: WelcomeFlow, change: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { flow.error = null; change(it) },
        label = { Text(stringResource(label)) },
        enabled = !flow.saving,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}
