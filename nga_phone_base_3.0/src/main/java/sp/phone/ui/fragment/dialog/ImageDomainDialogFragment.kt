package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.ui.miuix.MiuixSettingsDialogSpec
import gov.anzong.androidnga.ui.miuix.SettingsDialogSession
import gov.anzong.androidnga.ui.miuix.dismissSettingsDialog
import gov.anzong.androidnga.ui.miuix.showSettingsDialog

/**
 * 「图片域名」的选择页：四个单选项，第四项直接就是一个输入框。
 *
 * 刻意不做成两个并列的 Preference 行——自定义值是「自定义」这个选项的参数，
 * 不是独立设置；拆成两行会让输入框在未选自定义时白占一行且常灰着。
 * 同理，第四项不带「自定义」标签：输入框自己就说明了它是什么。
 *
 * 本类直接读写 [PreferenceUtils]，不持有 Preference 引用，
 * 因此旋转重建后不会拿到失效对象。选中项的 summary 回显由宿主在对话框关闭后自行同步。
 */
class ImageDomainDialogFragment : BaseDialogFragment() {

    /**
     * 保存成功的回调，由宿主 fragment 实现。
     *
     * 本对话框直写 SharedPreferences，而框架的 ListPreference 还持着旧的内存值，
     * 宿主需要借此把两者拉回一致并刷新 summary。
     */
    fun interface OnImageDomainSavedListener {
        fun onImageDomainSaved()
    }

    private var mEntryValues: Array<String> = emptyArray()
    private var mSelectedIndex by mutableIntStateOf(NgaImageHost.MODE_AUTO)
    private var mCustomText by mutableStateOf("")
    private var mCustomError by mutableStateOf<String?>(null)
    private var mFocusCustomTick by mutableIntStateOf(0)
    private var mMiuix = false
    private var mMiuixDialog: MiuixSettingsDialogSpec? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mMiuix = isMiuixHost(requireActivity())
        // Keep the existing child-Fragment saved-listener route, without a second dialog/window.
        if (mMiuix) setShowsDialog(false)
    }

    override fun onStart() {
        super.onStart()
        if (!mMiuix || mMiuixDialog != null) return
        val entries = resources
            .getStringArray(gov.anzong.androidnga.common.R.array.image_domain)
            .copyOf()
        entries[NgaImageHost.MODE_CUSTOM] = getString(R.string.setting_image_domain_custom_option)
        mEntryValues = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain_value)
        var requestHolder: MiuixSettingsDialogSpec? = null
        val request = MiuixSettingsDialogSpec(
            title = getString(R.string.setting_image_domain),
            initialText = readCustomValue(),
            hint = getString(R.string.setting_image_domain_custom_hint),
            multiline = false,
            secret = false,
            options = entries.toList(),
            selectedOption = readSelectedIndex(),
            inputOption = NgaImageHost.MODE_CUSTOM,
            inlineInput = true,
            confirmation = SettingsDialogSession.Confirmation { text, selected ->
                if (isInvalidCustom(text, selected)) {
                    requestHolder?.error = getString(R.string.setting_image_domain_custom_invalid)
                    return@Confirmation false
                }
                saveSelection(text, selected)
                mMiuixDialog = null
                dismiss()
                true
            },
            onCancel = Runnable {
                mMiuixDialog = null
                if (isAdded && !isRemoving) dismissAllowingStateLoss()
            },
        )
        requestHolder = request
        request.uriInput = true
        mMiuixDialog = request
        if (!showSettingsDialog(this, request)) {
            request.dismiss()
        }
    }

    override fun onDestroyView() {
        dismissMiuixDialog()
        super.onDestroyView()
    }

    override fun onDestroy() {
        // setShowsDialog(false) has no Fragment view, so onDestroyView is not guaranteed.
        dismissMiuixDialog()
        super.onDestroy()
    }

    private fun dismissMiuixDialog() {
        val request = mMiuixDialog
        mMiuixDialog = null
        if (request != null) {
            dismissSettingsDialog(this, request)
        }
    }

    private fun readCustomValue(): String {
        return try {
            PreferenceUtils.getData(PreferenceKey.KEY_IMAGE_DOMAIN_CUSTOM, "")
        } catch (_: RuntimeException) {
            // A damaged legacy value must not prevent the settings page from opening.
            // The empty value is intentionally safe until the user supplies a new address.
            ""
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        // 前三项的文案只有 arrays.xml 一份，不写死，免得选项列表出现多处副本。
        val entries = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain)
        mEntryValues = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain_value)

        // 初次绑定不抢焦点，免得打开对话框就弹一脸软键盘。
        if (savedInstanceState != null) {
            mSelectedIndex = savedInstanceState.getInt(STATE_SELECTED_INDEX, readSelectedIndex())
            mCustomText = savedInstanceState.getString(STATE_CUSTOM_TEXT, readCustomValue())
        } else {
            mSelectedIndex = readSelectedIndex()
            mCustomText = readCustomValue()
        }
        mCustomError = null

        return ClassicComposeDialogHost.createDialog(this, softInputResize = true) { dismiss ->
            val customFocusRequester = remember { FocusRequester() }
            val customOptionDesc = stringResource(R.string.setting_image_domain_custom_option)

            LaunchedEffect(mFocusCustomTick) {
                if (mFocusCustomTick > 0) {
                    customFocusRequester.requestFocus()
                }
            }

            ClassicM3DialogCard(
                title = stringResource(R.string.setting_image_domain),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = {
                    if (onPositiveClick()) {
                        dismiss()
                    }
                },
                onDismiss = dismiss,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                ) {
                    for (index in 0 until OPTION_COUNT) {
                        if (index != NgaImageHost.MODE_CUSTOM) {
                            val label = if (index < entries.size) entries[index] else ""
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .selectable(
                                        selected = mSelectedIndex == index,
                                        role = Role.RadioButton,
                                        onClick = { select(index, focusCustomInput = false) },
                                    )
                                    .semantics(mergeDescendants = true) {},
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = mSelectedIndex == index,
                                    onClick = null,
                                    modifier = Modifier.clearAndSetSemantics {},
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = mSelectedIndex == NgaImageHost.MODE_CUSTOM,
                                    onClick = { select(NgaImageHost.MODE_CUSTOM, focusCustomInput = true) },
                                    modifier = Modifier.semantics {
                                        contentDescription = customOptionDesc
                                    },
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                OutlinedTextField(
                                    value = mCustomText,
                                    onValueChange = {
                                        mCustomText = it
                                        mCustomError = null
                                        if (mSelectedIndex != NgaImageHost.MODE_CUSTOM) {
                                            mSelectedIndex = NgaImageHost.MODE_CUSTOM
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(customFocusRequester)
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused && mSelectedIndex != NgaImageHost.MODE_CUSTOM) {
                                                select(NgaImageHost.MODE_CUSTOM, focusCustomInput = false)
                                            }
                                        },
                                    placeholder = {
                                        Text(text = stringResource(R.string.setting_image_domain_custom_hint))
                                    },
                                    singleLine = true,
                                    isError = mCustomError != null,
                                    supportingText = mCustomError?.let { error ->
                                        { Text(text = error) }
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Done,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            if (onPositiveClick()) {
                                                dismiss()
                                            }
                                        },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_SELECTED_INDEX, mSelectedIndex)
        outState.putString(STATE_CUSTOM_TEXT, mCustomText)
        super.onSaveInstanceState(outState)
    }

    private fun select(index: Int, focusCustomInput: Boolean) {
        mSelectedIndex = index
        if (index != NgaImageHost.MODE_CUSTOM) {
            mCustomError = null
        } else if (focusCustomInput) {
            mFocusCustomTick++
        }
    }

    override fun onPositiveClick(): Boolean {
        val custom = mCustomText

        // 填了却填错时当场拦下：静默存个坏值再回退默认，用户只会看到「设了没用」。
        // 留空是合法的「未配置」，读取侧回退默认。
        if (isInvalidCustom(custom, mSelectedIndex)) {
            mCustomError = getString(R.string.setting_image_domain_custom_invalid)
            mFocusCustomTick++
            return false
        }

        saveSelection(custom, mSelectedIndex)
        return true
    }

    private fun isInvalidCustom(custom: String, selected: Int): Boolean {
        return selected == NgaImageHost.MODE_CUSTOM &&
            custom.trim().isNotEmpty() &&
            NgaImageHost.sanitizeBaseUrlInput(custom) == null
    }

    private fun saveSelection(custom: String, selected: Int) {
        // 原样存用户输入，归一化留给读取侧，这样下次打开还能看到自己填的那行字。
        PreferenceUtils.putData(PreferenceKey.KEY_IMAGE_DOMAIN_CUSTOM, custom)
        if (selected in mEntryValues.indices) {
            PreferenceUtils.putData(PreferenceKey.KEY_IMAGE_DOMAIN, mEntryValues[selected])
        }
        NgaImageHost.invalidate()

        (parentFragment as? OnImageDomainSavedListener)?.onImageDomainSaved()
    }

    private fun readSelectedIndex(): Int {
        try {
            val storedValue = PreferenceUtils.getData(PreferenceKey.KEY_IMAGE_DOMAIN, "0")
            val count = minOf(mEntryValues.size, OPTION_COUNT)
            for (i in 0 until count) {
                if (mEntryValues[i] == storedValue) {
                    return i
                }
            }
        } catch (_: RuntimeException) {
            // A legacy/corrupt preference may have a non-string type; show 自动 rather than
            // allowing ListPreference's read path to crash the settings dialog.
        }
        return NgaImageHost.MODE_AUTO
    }

    private companion object {
        private const val OPTION_COUNT = 4
        private const val STATE_SELECTED_INDEX = "image_domain_selected_index"
        private const val STATE_CUSTOM_TEXT = "image_domain_custom_text"
    }
}
