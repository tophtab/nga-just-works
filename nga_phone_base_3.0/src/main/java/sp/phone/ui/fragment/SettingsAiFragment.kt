package sp.phone.ui.fragment

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment
import gov.anzong.androidnga.ui.miuix.MiuixSettingsDialogSpec
import gov.anzong.androidnga.ui.miuix.dismissSettingsDialog
import gov.anzong.androidnga.ui.miuix.showSettingsDialog
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import okhttp3.Call
import sp.phone.ai.AiConfig
import sp.phone.ai.AiConfigStore
import sp.phone.ai.AiError
import sp.phone.ai.AiProfilePrompt
import sp.phone.ai.AiSummaryClient
import sp.phone.ui.fragment.dialog.ClassicComposeDialogHost
import sp.phone.ui.fragment.dialog.ClassicM3DialogCard

/** Pure Compose AI settings page where [AiConfigStore] owns all persistence. */
class SettingsAiFragment : BasePreferenceFragment() {

    private val mMainHandler = Handler(Looper.getMainLooper())
    private val mModelEditorState = AiModelEditorState()
    private val mProfilePromptEditorState = AiProfilePromptEditorState()

    private lateinit var mConfigStore: AiConfigStore
    private lateinit var mClient: AiSummaryClient
    private var mDialog: ComponentDialog? = null
    private var mMiuixDialog: MiuixSettingsDialogSpec? = null
    private var mTestCall: Call? = null
    private var mModelsCall: Call? = null
    private var mTestGeneration: Long = 0L

    private var mEndpoint: String = ""
    private var mModel: String = ""

    // Only the unsaved replacement is held in memory. Never put it in a Preference or Bundle.
    private var mPendingApiKey: String = ""
    private var mHasSavedConfig: Boolean = false
    private var mHasChanges: Boolean = false
    private var mTestEnabled: Boolean = true
    private var mTestSummary: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        setHasOptionsMenu(true)
        mConfigStore = AiConfigStore(requireContext())
        mClient = AiSummaryClient()
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.settings_ai_option_menu, menu)
        @Suppress("DEPRECATION")
        super.onCreateOptionsMenu(menu, inflater)
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.menu_ai_settings_save) {
            saveConfiguration()
            return true
        }
        @Suppress("DEPRECATION")
        return super.onOptionsItemSelected(item)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        loadConfiguration()
    }

    override fun buildSections(): List<SettingsSection> {
        val endpointSummary = if (mEndpoint.isEmpty()) {
            getString(R.string.ai_settings_endpoint_hint)
        } else {
            mEndpoint
        }
        val keySummaryRes = when {
            mPendingApiKey.isNotEmpty() -> R.string.ai_settings_key_pending
            mHasSavedConfig -> R.string.ai_settings_key_saved
            else -> R.string.ai_settings_key_empty
        }
        val modelSummary = if (mModel.isEmpty()) {
            getString(R.string.ai_settings_model_hint)
        } else {
            mModel
        }
        val promptSummary = getString(profilePromptTitle(mProfilePromptEditorState.getPrompt().style))
        return listOf(
            SettingsSection(
                title = null,
                items = listOf(
                    SettingsItem.Action(
                        key = KEY_ENDPOINT,
                        title = getString(R.string.ai_settings_endpoint_title),
                        summary = endpointSummary,
                        onClick = { showFieldEditor(KEY_ENDPOINT, getString(R.string.ai_settings_endpoint_title)) },
                    ),
                    SettingsItem.Action(
                        key = KEY_API_KEY,
                        title = getString(R.string.ai_settings_key_title),
                        summary = getString(keySummaryRes),
                        onClick = { showFieldEditor(KEY_API_KEY, getString(R.string.ai_settings_key_title)) },
                    ),
                    SettingsItem.Action(
                        key = KEY_MODEL,
                        title = getString(R.string.ai_settings_model_title),
                        summary = modelSummary,
                        onClick = { showFieldEditor(KEY_MODEL, getString(R.string.ai_settings_model_title)) },
                    ),
                    SettingsItem.Action(
                        key = KEY_PROFILE_PROMPT,
                        title = getString(R.string.ai_settings_profile_prompt_title),
                        summary = promptSummary,
                        onClick = {
                            showFieldEditor(KEY_PROFILE_PROMPT, getString(R.string.ai_settings_profile_prompt_title))
                        },
                    ),
                    SettingsItem.Action(
                        key = KEY_TEST,
                        title = getString(R.string.ai_settings_test_title),
                        summary = mTestSummary,
                        enabled = mTestEnabled,
                        onClick = { testConnection() },
                    ),
                ),
            ),
        )
    }

    private fun loadConfiguration() {
        mEndpoint = ""
        mModel = ""
        mPendingApiKey = ""
        mHasSavedConfig = false
        mHasChanges = false
        mModelEditorState.clearModels()
        mProfilePromptEditorState.reset(AiProfilePrompt.DEFAULT)
        try {
            val config = mConfigStore.load()
            mHasSavedConfig = config != null
            if (config != null) {
                mEndpoint = config.endpoint
                mModel = config.model
                mProfilePromptEditorState.reset(config.profilePrompt)
            }
            renderConfiguration()
        } catch (error: AiConfigStore.StorageException) {
            renderConfiguration()
            ToastUtils.error(error.message)
        }
    }

    private fun renderConfiguration() {
        refreshRows()
    }

    private fun showFieldEditor(key: String, title: String) {
        invalidateConnectionTest()
        dismissEditor()
        if (isMiuixHost(requireActivity()) && showMiuixFieldEditor(key, title)) {
            return
        }
        if (KEY_MODEL == key) {
            showModelEditor()
            return
        }
        if (KEY_PROFILE_PROMPT == key) {
            showProfilePromptEditor()
            return
        }
        val secret = KEY_API_KEY == key
        val hintRes = if (secret) {
            if (mHasSavedConfig || mPendingApiKey.isNotEmpty()) {
                R.string.ai_settings_key_keep_hint
            } else {
                R.string.ai_settings_key_hint
            }
        } else {
            R.string.ai_settings_endpoint_hint
        }
        var dialogRef: ComponentDialog? = null
        val dialog = ClassicComposeDialogHost.createDialog(
            context = requireContext(),
            softInputResize = true,
            onDismiss = {
                if (mDialog === dialogRef) {
                    mDialog = null
                }
            },
        ) { dismiss ->
            // Transient in-memory draft only; never prefill an API key and never use saved state.
            var draft by remember { mutableStateOf(if (secret) "" else mEndpoint) }
            DisposableEffect(Unit) {
                onDispose { draft = "" }
            }
            ClassicM3DialogCard(
                title = title,
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                scrollableBody = false,
                onConfirm = {
                    val committed = draft
                    draft = ""
                    updateField(key, committed)
                    dismiss()
                },
                onDismiss = {
                    draft = ""
                    dismiss()
                },
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(text = stringResource(hintRes)) },
                    visualTransformation = if (secret) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = if (secret) {
                        KeyboardOptions(
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        )
                    } else {
                        KeyboardOptions(
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        )
                    },
                )
            }
        }
        dialogRef = dialog
        if (secret) {
            dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        mDialog = dialog
        dialog.show()
    }

    private fun showMiuixFieldEditor(key: String, title: String): Boolean {
        if (KEY_MODEL == key) return showMiuixModelEditor()
        if (KEY_PROFILE_PROMPT == key) return showMiuixProfilePromptEditor()
        val secret = KEY_API_KEY == key
        val hint = if (secret) {
            if (mHasSavedConfig || mPendingApiKey.isNotEmpty()) {
                R.string.ai_settings_key_keep_hint
            } else {
                R.string.ai_settings_key_hint
            }
        } else {
            R.string.ai_settings_endpoint_hint
        }
        val request = MiuixSettingsDialogSpec(
            title,
            if (secret) "" else mEndpoint,
            getString(hint),
            false,
            secret,
            emptyList(),
            -1,
            -1,
            false,
            { text, _ ->
                updateField(key, text)
                mMiuixDialog = null
                true
            },
            Runnable { mMiuixDialog = null },
        )
        request.uriInput = !secret
        mMiuixDialog = request
        if (showSettingsDialog(this, request)) return true
        request.dismiss()
        return false
    }

    private fun showMiuixProfilePromptEditor(): Boolean {
        val generation = mProfilePromptEditorState.open()
        val styles = AiProfilePrompt.Style.values()
        val titles = styles.map { getString(profilePromptTitle(it)) }
        var holder: MiuixSettingsDialogSpec? = null
        val selectedStyle = mProfilePromptEditorState.getSelectedStyle() ?: AiProfilePrompt.Style.FORUM_ROAST
        val request = MiuixSettingsDialogSpec(
            getString(R.string.ai_settings_profile_prompt_title),
            mProfilePromptEditorState.getCustomText(),
            getString(R.string.ai_settings_profile_prompt_hint),
            true,
            false,
            titles,
            selectedStyle.ordinal,
            AiProfilePrompt.Style.CUSTOM.ordinal,
            false,
            { text, selected ->
                if (!mProfilePromptEditorState.isActive(generation)) {
                    false
                } else {
                    mProfilePromptEditorState.selectStyle(styles[selected])
                    mProfilePromptEditorState.setCustomText(text)
                    try {
                        val previous = mProfilePromptEditorState.getPrompt()
                        val updated = mProfilePromptEditorState.confirm()
                        mHasChanges = mHasChanges || previous != updated
                        renderConfiguration()
                        mMiuixDialog = null
                        true
                    } catch (error: IllegalArgumentException) {
                        holder?.error = error.message.orEmpty()
                        false
                    }
                }
            },
            Runnable {
                if (mProfilePromptEditorState.isActive(generation)) {
                    mProfilePromptEditorState.close()
                }
                if (mMiuixDialog === holder) {
                    mMiuixDialog = null
                }
            },
        )
        holder = request
        mMiuixDialog = request
        if (showSettingsDialog(this, request)) return true
        request.dismiss()
        return false
    }

    private fun showMiuixModelEditor(): Boolean {
        val generation = mModelEditorState.open(mModel)
        var holder: MiuixSettingsDialogSpec? = null
        val request = MiuixSettingsDialogSpec(
            getString(R.string.ai_settings_model_title),
            mModelEditorState.getCustomModel(),
            getString(R.string.ai_settings_model_hint),
            false,
            false,
            emptyList(),
            -1,
            -1,
            false,
            { text, selected ->
                if (!mModelEditorState.isActive(generation)) {
                    false
                } else {
                    val current = holder
                    if (current == null) {
                        false
                    } else if (selected == current.inputOption) {
                        mModelEditorState.selectCustom()
                        mModelEditorState.setCustomModel(text)
                        updateField(KEY_MODEL, mModelEditorState.getModel().orEmpty())
                        mMiuixDialog = null
                        true
                    } else if (selected >= 0 && selected < current.options.size) {
                        mModelEditorState.selectModel(current.options[selected])
                        updateField(KEY_MODEL, mModelEditorState.getModel().orEmpty())
                        mMiuixDialog = null
                        true
                    } else {
                        false
                    }
                }
            },
            Runnable {
                if (mModelEditorState.isActive(generation)) {
                    invalidateModelDiscovery()
                }
                if (mMiuixDialog === holder) {
                    mMiuixDialog = null
                }
            },
        )
        holder = request
        request.setOnOptionChange { selected ->
            if (mModelEditorState.isActive(generation)) {
                if (selected == request.inputOption) {
                    mModelEditorState.selectCustom()
                } else if (selected >= 0 && selected < request.options.size) {
                    mModelEditorState.selectModel(request.options[selected])
                }
            }
        }
        renderMiuixModelEditor(request)
        mMiuixDialog = request
        if (!showSettingsDialog(this, request)) {
            request.dismiss()
            return false
        }
        try {
            mModelsCall = mClient.listModels(
                mEndpoint,
                currentApiKey(),
                object : AiSummaryClient.ModelsCallback {
                    override fun onSuccess(models: List<String>) {
                        mMainHandler.post { finishMiuixModelDiscovery(generation, request, models) }
                    }

                    override fun onError(error: AiError) {
                        mMainHandler.post { finishMiuixModelDiscovery(generation, request, null) }
                    }
                },
            )
        } catch (_: AiConfigStore.StorageException) {
            finishMiuixModelDiscovery(generation, request, null)
        } catch (_: RuntimeException) {
            finishMiuixModelDiscovery(generation, request, null)
        }
        return true
    }

    private fun renderMiuixModelEditor(request: MiuixSettingsDialogSpec) {
        val models = mModelEditorState.getModels()
        val titles = ArrayList(models)
        titles.add(getString(R.string.ai_settings_model_custom))
        val statusRes = when (mModelEditorState.getLoadStatus()) {
            AiModelEditorState.LoadStatus.LOADING -> R.string.ai_settings_models_loading
            AiModelEditorState.LoadStatus.EMPTY -> R.string.ai_settings_models_empty
            AiModelEditorState.LoadStatus.FAILED -> R.string.ai_settings_models_failed
            AiModelEditorState.LoadStatus.READY -> 0
        }
        request.updateOptions(
            titles,
            if (mModelEditorState.isCustom()) models.size else models.indexOf(mModelEditorState.getModel()),
            models.size,
            if (statusRes == 0) "" else getString(statusRes),
        )
    }

    private fun finishMiuixModelDiscovery(
        generation: Long,
        request: MiuixSettingsDialogSpec,
        models: List<String>?,
    ) {
        if (mMiuixDialog !== request || !request.show || !isAdded || !isResumed) return
        val accepted = if (models == null) {
            mModelEditorState.loadFailed(generation)
        } else {
            mModelEditorState.modelsLoaded(generation, models)
        }
        if (accepted) {
            mModelsCall = null
            renderMiuixModelEditor(request)
        }
    }

    private fun showProfilePromptEditor() {
        val generation = mProfilePromptEditorState.open()
        val styles = AiProfilePrompt.Style.values()
        var dialogRef: ComponentDialog? = null
        val dialog = ClassicComposeDialogHost.createDialog(
            context = requireContext(),
            softInputResize = true,
            onDismiss = {
                if (mDialog === dialogRef) {
                    mProfilePromptEditorState.close()
                    mDialog = null
                }
            },
        ) { dismiss ->
            var selectedStyle by remember {
                mutableStateOf(mProfilePromptEditorState.getSelectedStyle() ?: AiProfilePrompt.Style.FORUM_ROAST)
            }
            var customText by remember { mutableStateOf(mProfilePromptEditorState.getCustomText()) }
            var errorMessage by remember { mutableStateOf<String?>(null) }

            ClassicM3DialogCard(
                title = stringResource(R.string.ai_settings_profile_prompt_title),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = {
                    if (mProfilePromptEditorState.isActive(generation)) {
                        mProfilePromptEditorState.selectStyle(selectedStyle)
                        mProfilePromptEditorState.setCustomText(customText)
                        try {
                            val previous = mProfilePromptEditorState.getPrompt()
                            val updated = mProfilePromptEditorState.confirm()
                            mHasChanges = mHasChanges || previous != updated
                            renderConfiguration()
                            dismiss()
                        } catch (error: IllegalArgumentException) {
                            errorMessage = error.message
                            ToastUtils.error(error.message)
                        }
                    }
                },
                onDismiss = dismiss,
            ) {
                styles.forEach { style ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (mProfilePromptEditorState.isActive(generation)) {
                                    selectedStyle = style
                                    errorMessage = null
                                    mProfilePromptEditorState.selectStyle(style)
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedStyle == style,
                            onClick = {
                                if (mProfilePromptEditorState.isActive(generation)) {
                                    selectedStyle = style
                                    errorMessage = null
                                    mProfilePromptEditorState.selectStyle(style)
                                }
                            },
                        )
                        Text(
                            text = stringResource(profilePromptTitle(style)),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (selectedStyle == AiProfilePrompt.Style.CUSTOM) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { value ->
                            customText = value
                            errorMessage = null
                            if (mProfilePromptEditorState.isActive(generation)) {
                                mProfilePromptEditorState.setCustomText(value)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4,
                        maxLines = 8,
                        isError = errorMessage != null,
                        placeholder = { Text(text = stringResource(R.string.ai_settings_profile_prompt_hint)) },
                        supportingText = errorMessage?.let { err -> { Text(text = err) } },
                    )
                }
            }
        }
        dialogRef = dialog
        mDialog = dialog
        dialog.show()
    }

    private fun showModelEditor() {
        val generation = mModelEditorState.open(mModel)
        val modelsState = mutableStateOf(mModelEditorState.getModels())
        val loadStatusState = mutableStateOf(mModelEditorState.getLoadStatus())
        val isCustomState = mutableStateOf(mModelEditorState.isCustom())
        val selectedModelState = mutableStateOf(
            if (mModelEditorState.isCustom()) null else mModelEditorState.getModel(),
        )
        var dialogRef: ComponentDialog? = null

        fun syncModelUi() {
            modelsState.value = mModelEditorState.getModels()
            loadStatusState.value = mModelEditorState.getLoadStatus()
            isCustomState.value = mModelEditorState.isCustom()
            selectedModelState.value = if (mModelEditorState.isCustom()) null else mModelEditorState.getModel()
        }

        val dialog = ClassicComposeDialogHost.createDialog(
            context = requireContext(),
            softInputResize = true,
            onDismiss = {
                if (mDialog === dialogRef) {
                    invalidateModelDiscovery()
                    mDialog = null
                }
            },
        ) { dismiss ->
            val models by modelsState
            val loadStatus by loadStatusState
            val isCustom by isCustomState
            val selectedModel by selectedModelState
            var customText by remember { mutableStateOf(mModelEditorState.getCustomModel()) }

            val statusRes = when (loadStatus) {
                AiModelEditorState.LoadStatus.LOADING -> R.string.ai_settings_models_loading
                AiModelEditorState.LoadStatus.EMPTY -> R.string.ai_settings_models_empty
                AiModelEditorState.LoadStatus.FAILED -> R.string.ai_settings_models_failed
                AiModelEditorState.LoadStatus.READY -> 0
            }

            ClassicM3DialogCard(
                title = stringResource(R.string.ai_settings_model_title),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                scrollableBody = false,
                onConfirm = {
                    if (mModelEditorState.isActive(generation)) {
                        updateField(KEY_MODEL, mModelEditorState.getModel().orEmpty())
                    }
                    dismiss()
                },
                onDismiss = dismiss,
            ) {
                if (statusRes != 0) {
                    Text(
                        text = stringResource(statusRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    models.forEach { model ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (mModelEditorState.isActive(generation)) {
                                        mModelEditorState.selectModel(model)
                                        syncModelUi()
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = !isCustom && selectedModel == model,
                                onClick = {
                                    if (mModelEditorState.isActive(generation)) {
                                        mModelEditorState.selectModel(model)
                                        syncModelUi()
                                    }
                                },
                            )
                            Text(
                                text = model,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (mModelEditorState.isActive(generation)) {
                                    mModelEditorState.selectCustom()
                                    syncModelUi()
                                }
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isCustom,
                            onClick = {
                                if (mModelEditorState.isActive(generation)) {
                                    mModelEditorState.selectCustom()
                                    syncModelUi()
                                }
                            },
                        )
                        Text(
                            text = stringResource(R.string.ai_settings_model_custom),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (isCustom) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { value ->
                            customText = value
                            if (mModelEditorState.isActive(generation)) {
                                mModelEditorState.setCustomModel(value)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(text = stringResource(R.string.ai_settings_model_hint)) },
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                    )
                }
            }
        }
        dialogRef = dialog
        mDialog = dialog
        dialog.show()

        try {
            mModelsCall = mClient.listModels(
                mEndpoint,
                currentApiKey(),
                object : AiSummaryClient.ModelsCallback {
                    override fun onSuccess(models: List<String>) {
                        mMainHandler.post { finishModelDiscovery(generation, dialog, models, ::syncModelUi) }
                    }

                    override fun onError(error: AiError) {
                        mMainHandler.post { finishModelDiscovery(generation, dialog, null, ::syncModelUi) }
                    }
                },
            )
        } catch (_: AiConfigStore.StorageException) {
            finishModelDiscovery(generation, dialog, null, ::syncModelUi)
        } catch (_: RuntimeException) {
            finishModelDiscovery(generation, dialog, null, ::syncModelUi)
        }
    }

    private fun finishModelDiscovery(
        generation: Long,
        dialog: ComponentDialog,
        models: List<String>?,
        render: () -> Unit,
    ) {
        if (mDialog !== dialog || !isAdded || !isResumed) {
            return
        }
        val accepted = if (models == null) {
            mModelEditorState.loadFailed(generation)
        } else {
            mModelEditorState.modelsLoaded(generation, models)
        }
        if (accepted) {
            mModelsCall = null
            render()
        }
    }

    private fun invalidateModelDiscovery() {
        mModelEditorState.close()
        mModelsCall?.cancel()
        mModelsCall = null
    }

    private fun updateField(key: String, value: String) {
        invalidateConnectionTest()
        invalidateModelDiscovery()
        when (key) {
            KEY_API_KEY -> {
                // An empty editor retains the current Key, including an unsaved replacement.
                if (value.trim().isNotEmpty()) {
                    if (mPendingApiKey != value) {
                        mModelEditorState.clearModels()
                    }
                    mPendingApiKey = value
                    mHasChanges = true
                }
            }
            KEY_ENDPOINT -> {
                if (mEndpoint != value) {
                    mModelEditorState.clearModels()
                }
                mHasChanges = mHasChanges || mEndpoint != value
                mEndpoint = value
            }
            KEY_MODEL -> {
                mHasChanges = mHasChanges || mModel != value
                mModel = value
            }
        }
        renderConfiguration()
    }

    @Throws(AiConfigStore.StorageException::class)
    private fun currentConfiguration(): AiConfig {
        return AiConfig(mEndpoint, currentApiKey(), mModel, mProfilePromptEditorState.getPrompt())
    }

    @Throws(AiConfigStore.StorageException::class)
    private fun currentApiKey(): String {
        var apiKey = mPendingApiKey
        if (apiKey.isEmpty()) {
            val savedConfig = mConfigStore.load()
            if (savedConfig != null) {
                apiKey = savedConfig.apiKey
            }
        }
        return apiKey
    }

    private fun saveConfiguration() {
        invalidateConnectionTest()
        dismissEditor()
        try {
            val config = currentConfiguration()
            mConfigStore.save(config)
            mEndpoint = config.endpoint
            mModel = config.model
            mPendingApiKey = ""
            mHasSavedConfig = true
            mHasChanges = false
            renderConfiguration()
            ToastUtils.success(R.string.ai_settings_saved)
        } catch (error: AiConfigStore.StorageException) {
            ToastUtils.error(error.message)
        } catch (error: IllegalArgumentException) {
            ToastUtils.error(error.message)
        }
    }

    private fun testConnection() {
        invalidateConnectionTest()
        dismissEditor()
        val config = try {
            currentConfiguration()
        } catch (error: AiConfigStore.StorageException) {
            mTestSummary = error.message
            refreshRows()
            ToastUtils.error(error.message)
            return
        } catch (error: IllegalArgumentException) {
            mTestSummary = error.message
            refreshRows()
            ToastUtils.error(error.message)
            return
        }
        val generation = mTestGeneration
        mTestEnabled = false
        mTestSummary = getString(R.string.ai_settings_testing)
        refreshRows()
        try {
            mTestCall = mClient.testConnection(
                config,
                object : AiSummaryClient.Callback {
                    override fun onSuccess(text: String) {
                        // Connection tests never display the service's raw response.
                        mMainHandler.post { finishConnectionTest(generation, null) }
                    }

                    override fun onError(error: AiError) {
                        mMainHandler.post { finishConnectionTest(generation, error.message) }
                    }
                },
            )
        } catch (_: RuntimeException) {
            finishConnectionTest(generation, getString(R.string.ai_settings_test_failed))
        }
    }

    private fun finishConnectionTest(generation: Long, errorMessage: String?) {
        if (generation != mTestGeneration || !isAdded || !isResumed) {
            return
        }
        mTestCall = null
        mTestEnabled = true
        if (errorMessage != null) {
            mTestSummary = errorMessage
            refreshRows()
            ToastUtils.error(errorMessage)
        } else {
            val message = if (mHasChanges || !mHasSavedConfig) {
                R.string.ai_settings_test_success_unsaved
            } else {
                R.string.ai_settings_test_success
            }
            mTestSummary = getString(message)
            refreshRows()
            ToastUtils.success(message)
        }
    }

    private fun invalidateConnectionTest() {
        mTestGeneration++
        mTestCall?.cancel()
        mTestCall = null
        mTestEnabled = true
        mTestSummary = null
        refreshRows()
    }

    private fun dismissEditor() {
        invalidateModelDiscovery()
        mProfilePromptEditorState.close()
        val miuixDialog = mMiuixDialog
        if (miuixDialog != null) {
            mMiuixDialog = null
            dismissSettingsDialog(this, miuixDialog)
        }
        val dialog = mDialog
        if (dialog != null) {
            mDialog = null
            dialog.dismiss()
        }
    }

    override fun onResume() {
        super.onResume()
        setTitle(getString(R.string.ai_settings_title))
    }

    override fun onPause() {
        invalidateConnectionTest()
        dismissEditor()
        super.onPause()
    }

    override fun onDestroyView() {
        invalidateConnectionTest()
        dismissEditor()
        mPendingApiKey = ""
        mModelEditorState.clearModels()
        mProfilePromptEditorState.reset(AiProfilePrompt.DEFAULT)
        mMainHandler.removeCallbacksAndMessages(null)
        super.onDestroyView()
    }

    companion object {
        private const val KEY_ENDPOINT = "ai_settings_endpoint"
        private const val KEY_API_KEY = "ai_settings_api_key"
        private const val KEY_MODEL = "ai_settings_model"
        private const val KEY_PROFILE_PROMPT = "ai_settings_profile_prompt"
        private const val KEY_TEST = "ai_settings_test"

        @JvmStatic
        fun open(context: Context) {
            val intent = Intent(context, LauncherSubActivity::class.java)
            intent.putExtra("fragment", SettingsAiFragment::class.java.name)
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

        private fun profilePromptTitle(style: AiProfilePrompt.Style): Int = when (style) {
            AiProfilePrompt.Style.FORUM_ROAST -> R.string.ai_settings_profile_prompt_roast
            AiProfilePrompt.Style.DETAILED -> R.string.ai_settings_profile_prompt_detailed
            AiProfilePrompt.Style.CUSTOM -> R.string.ai_settings_profile_prompt_custom
        }
    }
}
