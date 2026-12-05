package sp.phone.ui.adapter

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Checkable

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Switch

/** Compose switch with the same colors/layout as SwitchPreference, without replacing row navigation. */
class BoardSubListMiuixSwitch(context: Context) : AbstractComposeView(context), Checkable {
    private data class SwitchState(val checked: Boolean, val enabled: Boolean, val title: String)

    private var switchState by mutableStateOf(SwitchState(false, true, ""))

    init {
        // RecyclerView pooling owns this composition; never retain the fragment's old view tree.
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
    }

    fun bind(checked: Boolean, enabled: Boolean, title: String?) {
        isEnabled = enabled
        switchState = SwitchState(checked, enabled, title.orEmpty())
    }

    override fun isChecked(): Boolean = switchState.checked

    override fun setChecked(checked: Boolean) {
        switchState = switchState.copy(checked = checked)
    }

    override fun toggle() = setChecked(!isChecked())

    @Composable
    override fun Content() {
        val state = switchState
        NgaMiuixTheme {
            Switch(
                checked = state.checked,
                enabled = state.enabled,
                modifier = Modifier
                    .sizeIn(minWidth = 49.dp, minHeight = 28.dp)
                    .semantics { contentDescription = state.title },
                // The model/request owner decides the value; binding also rolls back failures.
                onCheckedChange = { target ->
                    if (isEnabled && target != switchState.checked) performClick()
                },
            )
        }
    }

    companion object {
        /** Called only for Miuix rows. Keep the classic XML, positioning, and navigation owner. */
        @JvmStatic
        fun install(row: View) {
            val classic = row.findViewById<View>(R.id.check)
            val parent = classic.parent as ViewGroup
            val index = parent.indexOfChild(classic)
            val params = classic.layoutParams
            parent.removeViewAt(index)
            parent.addView(BoardSubListMiuixSwitch(row.context).apply { id = R.id.check }, index, params)
        }
    }
}
