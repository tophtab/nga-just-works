package sp.phone.ui.fragment.dialog

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** One bottom-floating window. Only the body scrolls; close, retry and copy stay reachable. */
@Composable
internal fun MiuixAiSummarySheet(
    title: String,
    state: MiuixAiSummarySurfaceState,
    onRetry: () -> Unit,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    WindowDialog(
        show = state.show,
        modifier = Modifier.testTag("ai_profile_floating_surface"),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DpSize(24.dp, 24.dp),
        maxWidth = 640.dp,
        largeScreen = false,
        defaultWindowInsetsPadding = true,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        BoxWithConstraints {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, modifier = Modifier.weight(1f).semantics { heading() },
                        style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(12.dp))
                    TextButton(stringResource(R.string.ai_summary_close), onDismiss,
                        modifier = Modifier.testTag("ai_summary_close"), enabled = state.show,
                        minWidth = 48.dp, minHeight = 48.dp)
                }
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                    .testTag("ai_summary_scroll").verticalScroll(rememberScrollState())) {
                    val result = state.result
                    if (state.loading) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            InfiniteProgressIndicator(color = MiuixTheme.colorScheme.primary, size = 24.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.ai_summary_loading), modifier = Modifier.weight(1f),
                                style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    if (!result?.reasoning.isNullOrEmpty()) {
                        val description = stringResource(if (state.reasoningExpanded)
                            R.string.ai_summary_reasoning_expanded else R.string.ai_summary_reasoning_collapsed)
                        TextButton(
                            text = stringResource(if (state.reasoningExpanded)
                                R.string.ai_summary_hide_reasoning else R.string.ai_summary_show_reasoning),
                            onClick = state::toggleReasoning,
                            modifier = Modifier.fillMaxWidth().testTag("ai_summary_reasoning_toggle")
                                .semantics { stateDescription = description },
                            enabled = state.show,
                            minHeight = 48.dp,
                        )
                        if (state.reasoningExpanded) {
                            Text(result?.reasoning.orEmpty(), Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp)
                                .testTag("ai_summary_reasoning"), style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    if (!result?.answer.isNullOrEmpty()) {
                        // Match the original terminal-state selection/copy rule. Thinking is never copied.
                        if (state.canCopy) SelectionContainer { MiuixAiSummaryAnswer(result?.answer.orEmpty()) }
                        else MiuixAiSummaryAnswer(result?.answer.orEmpty())
                    }
                    if (!result?.errorMessage.isNullOrEmpty()) {
                        Text(result?.errorMessage.orEmpty(), Modifier.fillMaxWidth().padding(top = 12.dp)
                            .testTag("ai_summary_error"), style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth().testTag("ai_summary_actions")) {
                    TextButton(stringResource(R.string.ai_summary_retry), onRetry,
                        modifier = Modifier.weight(1f).testTag("ai_summary_retry"),
                        enabled = state.canRetry, minHeight = 48.dp)
                    Spacer(Modifier.width(20.dp))
                    TextButton(stringResource(R.string.ai_summary_copy), onCopy,
                        modifier = Modifier.weight(1f).testTag("ai_summary_copy"),
                        enabled = state.canCopy, minHeight = 48.dp,
                        colors = ButtonDefaults.textButtonColorsPrimary())
                }
            }
        }
    }
}

@Composable
private fun MiuixAiSummaryAnswer(answer: String) {
    Text(answer, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("ai_summary_answer"),
        style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
}
