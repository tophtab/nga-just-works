package sp.phone.ui.fragment.dialog

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.NumberPicker
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.DialogFragment
import gov.anzong.androidnga.R
import sp.phone.util.ActivityUtils

class GotoDialogFragment : DialogFragment() {

    private var maxFloor = 0
    private var maxPage = 1
    private var canPage = true
    private var canFloor = false
    private var isMiuix = false
    private val miuixDialogState = MiuixInputDialogState()

    private var pageMode by mutableStateOf(true)
    private var selectedValue by mutableIntStateOf(1)

    override fun onCreate(savedInstanceState: Bundle?) {
        val bundle = arguments ?: Bundle.EMPTY
        maxPage = bundle.getInt("page", 1)
        maxFloor = bundle.getInt("floor_max", maxOf(0, bundle.getInt("floor", 0) - 1))
        canPage = bundle.getBoolean("can_page", maxPage > 0)
        canFloor = bundle.getBoolean("can_floor", maxFloor > 0)
        super.onCreate(savedInstanceState)
        isCancelable = true
        isMiuix = MiuixInputDialogHost.isMiuixHost(this)
        if (isMiuix) {
            showsDialog = false
        } else {
            setStyle(STYLE_NO_FRAME, 0)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (!isMiuix) return super.onCreateView(inflater, container, savedInstanceState)
        return MiuixInputDialogHost.createGotoView(
            this,
            miuixDialogState,
            maxPage,
            maxFloor,
            canPage,
            canFloor,
        ) { page, value ->
            dispatchJumpResult(page, value)
        }
    }

    override fun onStart() {
        super.onStart()
        if (isMiuix) {
            MiuixInputDialogHost.attach(this, miuixDialogState)
        } else {
            dialog?.setCanceledOnTouchOutside(true)
        }
    }

    override fun onDestroyView() {
        if (isMiuix) MiuixInputDialogHost.detach(view)
        super.onDestroyView()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        if (savedInstanceState != null) {
            pageMode = savedInstanceState.getBoolean(STATE_PAGE_MODE, canPage)
            selectedValue = savedInstanceState.getInt(STATE_SELECTED_VALUE, defaultValueFor(pageMode))
        } else {
            pageMode = canPage
            selectedValue = defaultValueFor(pageMode)
        }

        return ClassicComposeDialogHost.createDialog(
            fragment = this,
            cancelable = true,
            softInputResize = true,
        ) { dismiss ->
            val minimum = if (pageMode) 1 else 0
            val maximum = if (pageMode) maxOf(1, maxPage) else maxOf(0, maxFloor)
            val clampedValue = selectedValue.coerceIn(minimum, maximum)
            var pickerRef by remember { mutableStateOf<NumberPicker?>(null) }

            ClassicM3DialogCard(
                title = stringResource(R.string.goto_floor_description),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = {
                    pickerRef?.clearFocus()
                    val value = (pickerRef?.value ?: selectedValue).coerceIn(minimum, maximum)
                    dismiss()
                    dispatchJumpResult(pageMode, value)
                },
                onDismiss = dismiss,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AndroidView(
                        factory = { ctx ->
                            NumberPicker(ctx).apply {
                                wrapSelectorWheel = true
                                setOnValueChangedListener { _, _, newVal ->
                                    selectedValue = newVal
                                }
                            }.also { pickerRef = it }
                        },
                        update = { picker ->
                            pickerRef = picker
                            if (picker.minValue != minimum) picker.minValue = minimum
                            if (picker.maxValue != maximum) picker.maxValue = maximum
                            if (picker.value != clampedValue) picker.value = clampedValue
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ModeOptionRow(
                            label = stringResource(R.string.input_dialog_page),
                            selected = pageMode,
                            enabled = canPage,
                            onSelect = { selectMode(true) },
                        )
                        ModeOptionRow(
                            label = stringResource(R.string.input_dialog_floor),
                            selected = !pageMode,
                            enabled = canFloor,
                            onSelect = { selectMode(false) },
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_PAGE_MODE, pageMode)
        outState.putInt(STATE_SELECTED_VALUE, selectedValue)
        super.onSaveInstanceState(outState)
    }

    private fun selectMode(page: Boolean) {
        pageMode = page
        selectedValue = defaultValueFor(page)
    }

    private fun defaultValueFor(page: Boolean): Int =
        if (page) maxOf(1, maxPage) else maxOf(0, maxFloor)

    @Suppress("DEPRECATION")
    private fun dispatchJumpResult(page: Boolean, value: Int): Boolean {
        val target = targetFragment ?: return false
        val intent = Intent()
        if (page) {
            intent.putExtra("page", value)
        } else {
            intent.putExtra("floor", value)
        }
        target.onActivityResult(ActivityUtils.REQUEST_CODE_JUMP_PAGE, Activity.RESULT_OK, intent)
        return true
    }

    private companion object {
        private const val STATE_PAGE_MODE = "goto_page_mode"
        private const val STATE_SELECTED_VALUE = "goto_selected_value"
    }
}

@Composable
private fun ModeOptionRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}
