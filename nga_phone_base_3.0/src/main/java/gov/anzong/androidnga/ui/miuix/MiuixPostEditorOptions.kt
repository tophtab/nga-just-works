package gov.anzong.androidnga.ui.miuix

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix-only projection of the Fragment's existing editor mode and anonymous checkbox.
 * No saved state or draft lives here; programmatic updates never invoke a listener.
 */
class MiuixPostEditorOptions @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    fun interface OnCheckedChangeListener {
        fun onCheckedChange(checked: Boolean)
    }

    private var visual by mutableStateOf(true)
    private var anonymous by mutableStateOf(false)
    private var visualListener: OnCheckedChangeListener? = null
    private var anonymousListener: OnCheckedChangeListener? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    }

    fun setState(visual: Boolean, anonymous: Boolean) {
        this.visual = visual
        this.anonymous = anonymous
    }

    fun setOnVisualChanged(listener: OnCheckedChangeListener?) {
        visualListener = listener
    }

    fun setOnAnonymousChanged(listener: OnCheckedChangeListener?) {
        anonymousListener = listener
    }

    @Composable
    override fun Content() {
        NgaMiuixTheme {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EditorOption(
                    label = stringResource(R.string.miuix_post_editor_visual),
                    checked = visual,
                    modifier = Modifier.weight(1f).testTag("post_editor_visual"),
                    onCheckedChange = { visualListener?.onCheckedChange(it) },
                )
                EditorOption(
                    label = stringResource(R.string.anony),
                    checked = anonymous,
                    modifier = Modifier.weight(1f).testTag("post_editor_anonymous"),
                    onCheckedChange = { anonymousListener?.onCheckedChange(it) },
                )
            }
        }
    }
}

@Composable
private fun EditorOption(
    label: String,
    checked: Boolean,
    modifier: Modifier,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // One row action and one TalkBack target; the real Miuix Checkbox draws its circle.
        Checkbox(
            state = if (checked) ToggleableState.On else ToggleableState.Off,
            onClick = null,
            modifier = Modifier.clearAndSetSemantics { },
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}