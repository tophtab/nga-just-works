package gov.anzong.androidnga.appearance

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.R
import java.util.function.BooleanSupplier
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.window.WindowDialog

/** Fragment-owned state survives view teardown, but deliberately not Activity restoration. */
class MiuixRecommendationSheetState {
    var show by mutableStateOf(true)
        private set
    private var finished = false

    fun requestDismiss() { show = false }

    fun performAction(action: () -> Boolean) {
        if (show && action()) requestDismiss()
    }

    fun finishDismiss(cleanup: () -> Unit) {
        if (show || finished) return
        finished = true
        cleanup()
    }
}

/** Only the official dialog creates a window; the Fragment supplies an attached Compose owner. */
object MiuixRecommendationUi {
    @JvmStatic
    fun createView(
        activity: FragmentActivity,
        state: MiuixRecommendationSheetState,
        onDontRemind: BooleanSupplier,
        onConfirm: BooleanSupplier,
        onDismissFinished: Runnable,
    ): ComposeView = ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setViewTreeNavigationEventDispatcherOwner(activity)
        // No animation will run for a previously dismissed, recreated view; onStart cleans it up.
        if (!state.show) return@apply
        setContent {
            val dark = remember { NgaUiStyle.isNightMode() }
            val controller = remember(dark) {
                ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
            }
            // Theme only this popup. The underlying Activity intentionally remains classic.
            MiuixTheme(controller = controller) {
                WindowDialog(
                    show = state.show,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                    outsideMargin = DialogDefaults.outsideMargin,
                    insideMargin = DpSize(24.dp, 24.dp),
                    defaultWindowInsetsPadding = true,
                    maxWidth = 640.dp,
                    largeScreen = false,
                    onDismissRequest = state::requestDismiss,
                    onDismissFinished = { state.finishDismiss(onDismissFinished::run) },
                ) {
                    BoxWithConstraints {
                        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                                Text(
                                    text = stringResource(R.string.miuix_recommendation_title),
                                    modifier = Modifier.fillMaxWidth().semantics { heading() },
                                    textAlign = TextAlign.Center,
                                    style = MiuixTheme.textStyles.body1,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            Spacer(Modifier.height(24.dp))
                            MiuixDialogButtons(
                                dismissText = stringResource(R.string.miuix_recommendation_dont_remind),
                                confirmText = stringResource(R.string.miuix_recommendation_confirm),
                                onDismiss = { state.performAction(onDontRemind::getAsBoolean) },
                                onConfirm = { state.performAction(onConfirm::getAsBoolean) },
                                confirmEnabled = state.show,
                            )
                        }
                    }
                }
            }
        }
    }
}
