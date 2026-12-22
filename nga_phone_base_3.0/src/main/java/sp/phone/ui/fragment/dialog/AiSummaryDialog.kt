package sp.phone.ui.fragment.dialog

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import com.justwen.androidnga.ui.compose.widget.TextSelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import sp.phone.ai.AiConfigStore
import sp.phone.ai.AiError
import sp.phone.ai.AiSummaryClient
import sp.phone.ai.summary.AiSummarySources
import sp.phone.ai.summary.FloorSummaryInput
import sp.phone.ai.summary.SummaryController
import sp.phone.ui.fragment.SettingsAiFragment
import java.util.concurrent.Executor
import java.util.function.Supplier

/**
 * One transient, scrollable result surface shared by floor and profile menus. Its source page
 * owns this object and dismisses it on pause; plaintext input is never saved into a Bundle.
 */
class AiSummaryDialog private constructor(
    context: Context,
    title: String,
    private val target: String,
    private val input: SummaryController.InputSource,
    currentTarget: Supplier<String?>,
) {

    private val classicDialog: ComponentDialog?
    private val classicState: MiuixAiSummarySurfaceState?
    private val miuixSurface: MiuixAiSummarySurface?
    private val controller: SummaryController
    private var dismissed: Boolean = false

    init {
        miuixSurface = MiuixAiSummarySurface.create(
            context,
            title,
            Runnable { retry() },
            Runnable { copy(context) },
            Runnable { dismiss() },
        )
        if (miuixSurface != null) {
            classicDialog = null
            classicState = null
        } else {
            val state = MiuixAiSummarySurfaceState()
            classicState = state
            classicDialog = ClassicComposeDialogHost.createDialog(
                context = context,
                cancelable = true,
                onDismiss = { onClassicDialogDismissed() },
            ) {
                ClassicAiSummaryContent(
                    title = title,
                    state = state,
                    onRetry = { retry() },
                    onCopy = { copy(context) },
                    onClose = { dismiss() },
                )
            }
        }

        val configs = AiConfigStore(context.applicationContext)
        val client = AiSummaryClient()
        val handler = Handler(Looper.getMainLooper())
        controller = SummaryController(
            SummaryController.ConfigSource { configs.load() },
            SummaryController.Model { config, prompt, callback ->
                val call = client.summarize(
                    config,
                    prompt,
                    object : AiSummaryClient.Callback {
                        override fun onProgress(answer: String, reasoning: String) {
                            callback.onProgress(answer, reasoning)
                        }

                        override fun onSuccess(text: String) {
                            callback.onSuccess(text)
                        }

                        override fun onError(error: AiError) {
                            callback.onError(error.message)
                        }
                    },
                )
                SummaryController.Cancelable { call.cancel() }
            },
            Executor { handler.post(it) },
            Supplier { if (isShowing()) currentTarget.get() else null },
            object : SummaryController.Listener {
                override fun onState(state: SummaryController.State) {
                    render(state)
                }

                override fun onConfigurationRequired() {
                    dismiss()
                    ToastUtils.show(context.getString(R.string.ai_summary_configure_first))
                    SettingsAiFragment.open(context)
                }
            },
        )

        classicDialog?.setOnShowListener {
            retry()
        }
    }

    private fun retry() {
        if (dismissed) return
        setReasoningExpanded(false)
        controller.start(target, input)
    }

    private fun render(state: SummaryController.State) {
        if (miuixSurface != null) {
            miuixSurface.render(state)
            return
        }
        classicState?.update(state)
    }

    private fun setReasoningExpanded(expanded: Boolean) {
        if (miuixSurface != null) {
            if (!expanded) miuixSurface.collapseReasoning()
            return
        }
        val state = classicState ?: return
        if (state.reasoningExpanded != expanded) {
            state.toggleReasoning()
        }
    }

    private fun onClassicDialogDismissed() {
        if (!dismissed) {
            dismissed = true
            controller.cancel()
        }
        classicState?.requestDismiss()
        classicState?.finishDismiss(Runnable {})
    }

    private fun copy(context: Context) {
        val copyText = controller.state.copyText
        if (copyText.isEmpty()) {
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null) {
            clipboard.setPrimaryClip(
                ClipData.newPlainText(context.getString(R.string.ai_summary_action), copyText),
            )
            ToastUtils.show(context.getString(R.string.ai_summary_copied))
        }
    }

    fun dismiss() {
        if (dismissed) return
        dismissed = true
        // Close presentation first so cancel's IDLE publication cannot erase the exit content.
        if (miuixSurface != null) miuixSurface.dismiss()
        controller.cancel()
        classicDialog?.dismiss()
    }

    private fun show() {
        if (miuixSurface != null) {
            miuixSurface.show()
        } else {
            classicDialog?.show()
        }
    }

    private fun isShowing(): Boolean {
        return miuixSurface?.isShowing() ?: (classicDialog?.isShowing == true)
    }

    companion object {
        fun showFloor(
            context: Context,
            input: FloorSummaryInput,
            currentTarget: Supplier<String?>,
        ): AiSummaryDialog {
            val title = if (input.hasFloor()) {
                context.getString(R.string.ai_summary_floor_title, input.floor)
            } else {
                context.getString(R.string.ai_summary_action)
            }
            val result = AiSummaryDialog(
                context,
                title,
                input.target,
                AiSummarySources.floor(input),
                currentTarget,
            )
            result.show()
            return result
        }

        @JvmSynthetic
        fun showFloor(
            context: Context,
            input: FloorSummaryInput,
            currentTarget: () -> String?,
        ): AiSummaryDialog = showFloor(context, input, Supplier { currentTarget() })

        fun showProfile(
            context: Context,
            uid: String?,
            userName: String?,
            currentTarget: Supplier<String?>,
        ): AiSummaryDialog {
            val result = AiSummaryDialog(
                context,
                context.getString(R.string.ai_summary_profile_title),
                "profile:$uid",
                AiSummarySources.profile(uid, userName),
                currentTarget,
            )
            result.show()
            return result
        }

        @JvmSynthetic
        fun showProfile(
            context: Context,
            uid: String?,
            userName: String?,
            currentTarget: () -> String?,
        ): AiSummaryDialog = showProfile(context, uid, userName, Supplier { currentTarget() })
    }
}

@Composable
private fun ClassicAiSummaryContent(
    title: String,
    state: MiuixAiSummarySurfaceState,
    onRetry: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val buttonColors = ButtonDefaults.textButtonColors(
        contentColor = colors.accent,
        disabledContentColor = colors.textDisabled,
    )
    val result = state.result
    ClassicDialogSurface(
        title = title,
        scrollableBody = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 380.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (state.loading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = ClassicDimens.spaceMD),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(ClassicDimens.spaceXL),
                        color = colors.accent,
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(ClassicDimens.spaceMD))
                    Text(
                        text = stringResource(R.string.ai_summary_loading),
                        style = ClassicTextStyles.subtitle,
                        color = colors.textSecondary,
                    )
                }
            }

            if (!result?.reasoning.isNullOrEmpty()) {
                val description = stringResource(
                    if (state.reasoningExpanded) {
                        R.string.ai_summary_reasoning_expanded
                    } else {
                        R.string.ai_summary_reasoning_collapsed
                    },
                )
                TextButton(
                    onClick = { state.toggleReasoning() },
                    colors = buttonColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { stateDescription = description },
                ) {
                    Text(
                        text = stringResource(
                            if (state.reasoningExpanded) {
                                R.string.ai_summary_hide_reasoning
                            } else {
                                R.string.ai_summary_show_reasoning
                            },
                        ),
                        style = ClassicTextStyles.button,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.reasoningExpanded) {
                    ClassicDialogBodyText(
                        text = result?.reasoning.orEmpty(),
                        style = ClassicTextStyles.subtitle,
                        color = colors.textSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = ClassicDimens.spaceMD),
                    )
                }
            }

            if (!result?.answer.isNullOrEmpty()) {
                val answer = result?.answer.orEmpty()
                if (state.canCopy) {
                    TextSelectionContainer {
                        ClassicDialogBodyText(
                            text = answer,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    ClassicDialogBodyText(
                        text = answer,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (!result?.errorMessage.isNullOrEmpty()) {
                ClassicDialogBodyText(
                    text = result?.errorMessage.orEmpty(),
                    color = colors.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = ClassicDimens.spaceMD),
                )
            }
        }

        Spacer(modifier = Modifier.height(ClassicDimens.spaceXL))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onClose, colors = buttonColors) {
                Text(text = stringResource(R.string.ai_summary_close), style = ClassicTextStyles.button)
            }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(
                onClick = onRetry,
                enabled = state.canRetry,
                colors = buttonColors,
            ) {
                Text(text = stringResource(R.string.ai_summary_retry), style = ClassicTextStyles.button)
            }
            Spacer(modifier = Modifier.width(ClassicDimens.spaceSM))
            TextButton(
                onClick = onCopy,
                enabled = state.canCopy,
                colors = buttonColors,
            ) {
                Text(text = stringResource(R.string.ai_summary_copy), style = ClassicTextStyles.button)
            }
        }
    }
}
