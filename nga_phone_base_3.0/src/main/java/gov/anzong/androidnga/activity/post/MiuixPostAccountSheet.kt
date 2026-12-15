package gov.anzong.androidnga.activity.post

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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import java.util.function.IntConsumer
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.window.WindowDialog

/** Both PostActivity's Miuix menu and the reply header use this one account window. */
object MiuixPostAccountSheet {
    class State(count: Int) {
        private val session = PostAccountChoiceSession(count)
        var show by mutableStateOf(true)
            private set

        fun choose(index: Int, apply: IntConsumer) {
            try {
                session.choose(index, apply)
            } finally {
                show = session.isOpen
            }
        }

        fun requestDismiss() {
            if (session.requestDismiss()) show = false
        }

        fun finishDismiss(cleanup: Runnable) = session.finishDismiss(cleanup)
    }

    @JvmStatic
    fun createView(
        activity: FragmentActivity,
        names: List<String>,
        selectedIndex: Int,
        state: State,
        onChoose: IntConsumer,
        onDismissFinished: Runnable,
    ): ComposeView = ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setViewTreeNavigationEventDispatcherOwner(activity)
        setContent {
            NgaMiuixTheme {
                val choose by rememberUpdatedState(onChoose)
                val finished by rememberUpdatedState(onDismissFinished)
                WindowDialog(
                    show = state.show,
                    outsideMargin = DpSize(12.dp, 12.dp),
                    insideMargin = DpSize(24.dp, 24.dp),
                    defaultWindowInsetsPadding = true,
                    maxWidth = 640.dp,
                    largeScreen = false,
                    cornerRadius = 28.dp,
                    onDismissRequest = state::requestDismiss,
                    onDismissFinished = { state.finishDismiss(finished) },
                ) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val listHeight = maxHeight * 0.65f
                        Column(Modifier.fillMaxWidth().testTag("post_account_sheet")) {
                            Text(
                                text = stringResource(R.string.miuix_switch_account),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.semantics { heading() },
                            )
                            Spacer(Modifier.height(12.dp))
                            Column(
                                // Measure fixed title/cancel first, then constrain only this list.
                                Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = listHeight)
                                    .verticalScroll(rememberScrollState()).selectableGroup(),
                            ) {
                                names.forEachIndexed { index, name ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .selectable(
                                                selected = index == selectedIndex,
                                                enabled = state.show,
                                                role = Role.RadioButton,
                                                onClick = { state.choose(index, IntConsumer { choose.accept(it) }) },
                                            )
                                            .padding(vertical = 12.dp)
                                            .testTag("post_account_$index"),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = name.ifBlank { stringResource(R.string.post_sheet_account_unnamed) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        RadioButton(
                                            selected = index == selectedIndex,
                                            onClick = null,
                                            enabled = state.show,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            TextButton(
                                text = stringResource(android.R.string.cancel),
                                onClick = state::requestDismiss,
                                enabled = state.show,
                                minHeight = 48.dp,
                                modifier = Modifier.fillMaxWidth().testTag("post_account_cancel"),
                            )
                        }
                    }
                }
            }
        }
    }
}
