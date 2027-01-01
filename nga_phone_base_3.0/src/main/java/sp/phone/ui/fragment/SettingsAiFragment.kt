package sp.phone.ui.fragment

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import com.justwen.androidnga.ui.compose.classic.ClassicRadioOptionRow
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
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

/** Pure Compose AI settings page where [AiConfigStore] owns all persistence. */
class SettingsAiFragment : BasePreferenceFragment() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val modelEditorState = AiModelEditorState()
    private val profilePromptEditorState = AiProfilePromptEditorState()

    private lateinit var configStore: AiConfigStore
    private lateinit var client: AiSummaryClient
    private var dialog: ComponentDialog? = null
    private var miuixDialog: MiuixSettingsDialogSpec? = null
    private var testCall: Call? = null
    private var modelsCall: Call? = null
    private var loadJob: Job? = null
    private var modelsJob: Job? = null
    private var testJob: Job? = null
    private var saveJob: Job? = null
    private var saving = false
    private var testGeneration = 0L

    private var endpoint = ""
    private var model = ""
    private var pendingApiKey = "" // Unsaved replacement only; never put in Preference or Bundle.
    private var hasSavedConfig = false
    private var hasChanges = false
    private var testEnabled = true
    private var testSummary: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configStore = AiConfigStore(requireContext())
        client = AiSummaryClient()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(
            object : MenuProvider {
                override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                    menuInflater.inflate(R.menu.settings_ai_option_menu, menu)
                }

                override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                    if (menuItem.itemId == R.id.menu_ai_settings_save) {
                        saveConfiguration()
                        return true
                    }
                    return false
                }
            },
            viewLifecycleOwner,
            Lifecycle.State.RESUMED,
        )
        loadConfiguration()
    }

    override fun buildSections(): List<SettingsSection> {
        val keySummaryRes = when {
            pendingApiKey.isNotEmpty() -> R.string.ai_settings_key_pending
            hasSavedConfig -> R.string.ai_settings_key_saved
            else -> R.string.ai_settings_key_empty
        }
        fun fieldItem(key: String, titleRes: Int, summary: String) =
            getString(titleRes).let { title -> SettingsItem.Action(key, title, summary) { showFieldEditor(key, title) } }
        return listOf(
            SettingsSection(
                title = null,
                items = listOf(
                    fieldItem(KEY_ENDPOINT, R.string.ai_settings_endpoint_title, endpoint.ifEmpty { getString(R.string.ai_settings_endpoint_hint) }),
                    fieldItem(KEY_API_KEY, R.string.ai_settings_key_title, getString(keySummaryRes)),
                    fieldItem(KEY_MODEL, R.string.ai_settings_model_title, model.ifEmpty { getString(R.string.ai_settings_model_hint) }),
                    fieldItem(KEY_PROFILE_PROMPT, R.string.ai_settings_profile_prompt_title, getString(profilePromptTitle(profilePromptEditorState.getPrompt().style))),
                    SettingsItem.Action(KEY_TEST, getString(R.string.ai_settings_test_title), testSummary, enabled = testEnabled, onClick = ::testConnection),
                ),
            ),
        )
    }

    private fun loadConfiguration() {
        loadJob?.cancel()
        endpoint = ""; model = ""; pendingApiKey = ""; hasSavedConfig = false; hasChanges = false
        modelEditorState.clearModels()
        profilePromptEditorState.reset(AiProfilePrompt.DEFAULT)
        refreshRows()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val config = configStore.loadAsync()
                if (!isAdded || view == null) return@launch
                if (config != null) {
                    hasSavedConfig = true
                    endpoint = config.endpoint
                    model = config.model
                    profilePromptEditorState.reset(config.profilePrompt)
                }
                refreshRows()
            } catch (error: CancellationException) {
                throw error
            } catch (error: AiConfigStore.StorageException) {
                if (!isAdded || view == null) return@launch
                refreshRows()
                ToastUtils.error(error.message)
            } finally {
                loadJob = null
            }
        }
    }

    private fun fieldHintRes(secret: Boolean): Int = when {
        !secret -> R.string.ai_settings_endpoint_hint
        hasSavedConfig || pendingApiKey.isNotEmpty() -> R.string.ai_settings_key_keep_hint
        else -> R.string.ai_settings_key_hint
    }

    private fun showFieldEditor(key: String, title: String) {
        invalidateConnectionTest()
        dismissEditor()
        if (isMiuixHost(requireActivity()) && showMiuixFieldEditor(key, title)) return
        when (key) {
            KEY_MODEL -> showClassicModelEditor()
            KEY_PROFILE_PROMPT -> showClassicProfilePromptEditor()
            else -> showClassicTextEditor(key, title, secret = KEY_API_KEY == key)
        }
    }

    private fun showClassicDialog(
        secure: Boolean = false,
        onDismissExtra: () -> Unit = {},
        content: @Composable (dismiss: () -> Unit) -> Unit,
    ): ComponentDialog {
        var dialogRef: ComponentDialog? = null
        val created = ClassicComposeDialogHost.createDialog(
            context = requireContext(),
            softInputResize = true,
            onDismiss = {
                if (dialog === dialogRef) {
                    onDismissExtra()
                    dialog = null
                }
            },
            content = content,
        )
        dialogRef = created
        if (secure) {
            created.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        created.window?.decorView?.let { decor ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                decor.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                decor.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            }
        }
        dialog = created
        created.show()
        return created
    }

    private fun showMiuixDialog(request: MiuixSettingsDialogSpec): Boolean {
        miuixDialog = request
        if (showSettingsDialog(this, request)) return true
        request.dismiss()
        miuixDialog = null
        return false
    }

    private fun confirmProfilePrompt(
        generation: Long,
        style: AiProfilePrompt.Style,
        customText: String,
        onError: (String) -> Unit,
    ): Boolean {
        if (!profilePromptEditorState.isActive(generation)) return false
        profilePromptEditorState.selectStyle(style)
        profilePromptEditorState.setCustomText(customText)
        return try {
            loadJob?.cancel()
            loadJob = null
            val previous = profilePromptEditorState.getPrompt()
            val updated = profilePromptEditorState.confirm()
            hasChanges = hasChanges || previous != updated
            refreshRows()
            true
        } catch (error: IllegalArgumentException) {
            onError(error.message.orEmpty())
            false
        }
    }

    private fun startModelDiscovery(generation: Long, isStillOpen: () -> Boolean, onUpdated: () -> Unit) {
        modelsJob?.cancel()
        fun finish(models: List<String>?) {
            if (!isStillOpen() || !isAdded || !isResumed) return
            val accepted = if (models == null) modelEditorState.loadFailed(generation) else modelEditorState.modelsLoaded(generation, models)
            if (accepted) {
                modelsCall = null
                onUpdated()
            }
        }
        val requestEndpoint = endpoint
        val pendingKeySnapshot = pendingApiKey
        modelsJob = viewLifecycleOwner.lifecycleScope.launch {
            var createdCall: Call? = null
            try {
                createdCall = withContext(Dispatchers.IO) {
                    val apiKey = pendingKeySnapshot.ifEmpty { configStore.loadAsync()?.apiKey.orEmpty() }
                    ensureActive()
                    client.listModels(requestEndpoint, apiKey, object : AiSummaryClient.ModelsCallback {
                        override fun onSuccess(models: List<String>) { mainHandler.post { finish(models) } }
                        override fun onError(error: AiError) { mainHandler.post { finish(null) } }
                    })
                }
                if (!isStillOpen() || !isAdded || !isResumed || !modelEditorState.isActive(generation)) {
                    createdCall.cancel()
                    return@launch
                }
                modelsCall = createdCall
            } catch (error: CancellationException) {
                createdCall?.cancel()
                throw error
            } catch (_: Exception) {
                createdCall?.cancel()
                finish(null)
            } finally {
                modelsJob = null
            }
        }
    }

    private fun showMiuixFieldEditor(key: String, title: String): Boolean = when (key) {
        KEY_MODEL -> showMiuixModelEditor()
        KEY_PROFILE_PROMPT -> showMiuixProfilePromptEditor()
        else -> {
            val secret = KEY_API_KEY == key
            showMiuixDialog(
                MiuixSettingsDialogSpec(
                    title = title,
                    initialText = if (secret) "" else endpoint,
                    hint = getString(fieldHintRes(secret)),
                    secret = secret,
                    confirmation = { text, _ -> updateField(key, text); miuixDialog = null; true },
                    onCancel = Runnable { miuixDialog = null },
                ).apply { uriInput = !secret },
            )
        }
    }

    private fun showMiuixProfilePromptEditor(): Boolean {
        val generation = profilePromptEditorState.open()
        val styles = AiProfilePrompt.Style.entries
        var holder: MiuixSettingsDialogSpec? = null
        val selectedStyle = profilePromptEditorState.getSelectedStyle() ?: AiProfilePrompt.Style.FORUM_ROAST
        val request = MiuixSettingsDialogSpec(
            title = getString(R.string.ai_settings_profile_prompt_title),
            initialText = profilePromptEditorState.getCustomText(),
            hint = getString(R.string.ai_settings_profile_prompt_hint),
            multiline = true,
            options = styles.map { getString(profilePromptTitle(it)) },
            selectedOption = selectedStyle.ordinal,
            inputOption = AiProfilePrompt.Style.CUSTOM.ordinal,
            confirmation = { text, selected ->
                confirmProfilePrompt(generation, styles[selected], text) { holder?.error = it }
                    .also { if (it) miuixDialog = null }
            },
            onCancel = Runnable {
                if (profilePromptEditorState.isActive(generation)) profilePromptEditorState.close()
                if (miuixDialog === holder) miuixDialog = null
            },
        )
        holder = request
        return showMiuixDialog(request)
    }

    private fun showMiuixModelEditor(): Boolean {
        val generation = modelEditorState.open(model)
        var holder: MiuixSettingsDialogSpec? = null
        val request = MiuixSettingsDialogSpec(
            title = getString(R.string.ai_settings_model_title),
            initialText = modelEditorState.getCustomModel(),
            hint = getString(R.string.ai_settings_model_hint),
            confirmation = { text, selected ->
                val current = holder
                if (!modelEditorState.isActive(generation) || current == null) false
                else if (selected == current.inputOption) {
                    modelEditorState.selectCustom()
                    modelEditorState.setCustomModel(text)
                    updateField(KEY_MODEL, modelEditorState.getModel().orEmpty())
                    miuixDialog = null
                    true
                } else if (selected in current.options.indices) {
                    modelEditorState.selectModel(current.options[selected])
                    updateField(KEY_MODEL, modelEditorState.getModel().orEmpty())
                    miuixDialog = null
                    true
                } else false
            },
            onCancel = Runnable {
                if (modelEditorState.isActive(generation)) invalidateModelDiscovery()
                if (miuixDialog === holder) miuixDialog = null
            },
        )
        holder = request
        request.setOnOptionChange { selected ->
            if (!modelEditorState.isActive(generation)) return@setOnOptionChange
            if (selected == request.inputOption) modelEditorState.selectCustom()
            else if (selected in request.options.indices) modelEditorState.selectModel(request.options[selected])
        }
        renderMiuixModelEditor(request)
        if (!showMiuixDialog(request)) return false
        startModelDiscovery(generation, { miuixDialog === request && request.show }) { renderMiuixModelEditor(request) }
        return true
    }

    private fun renderMiuixModelEditor(request: MiuixSettingsDialogSpec) {
        val models = modelEditorState.getModels()
        val statusRes = modelStatusRes(modelEditorState.getLoadStatus())
        request.updateOptions(
            models + getString(R.string.ai_settings_model_custom),
            if (modelEditorState.isCustom()) models.size else models.indexOf(modelEditorState.getModel()),
            models.size,
            if (statusRes == 0) "" else getString(statusRes),
        )
    }

    private fun showClassicTextEditor(key: String, title: String, secret: Boolean) {
        val hintRes = fieldHintRes(secret)
        showClassicDialog(secure = secret) { dismiss ->
            var draft by remember { mutableStateOf(if (secret) "" else endpoint) }
            val focusRequester = remember { FocusRequester() }
            val keyboardController = LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) {
                withFrameNanos { }
                focusRequester.requestFocus()
                keyboardController?.show()
            }
            DisposableEffect(Unit) { onDispose { draft = "" } }
            ClassicDialogSurface(
                title = title,
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                scrollableBody = false,
                onConfirm = { val committed = draft; draft = ""; updateField(key, committed); dismiss() },
                onDismiss = { draft = ""; dismiss() },
            ) {
                ClassicOutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    singleLine = true,
                    placeholder = stringResource(hintRes),
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                        platformImeOptions = PlatformImeOptions("nm"),
                    ),
                )
            }
        }.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
        )
    }

    private fun showClassicProfilePromptEditor() {
        val generation = profilePromptEditorState.open()
        showClassicDialog(onDismissExtra = { profilePromptEditorState.close() }) { dismiss ->
            var selectedStyle by remember { mutableStateOf(profilePromptEditorState.getSelectedStyle() ?: AiProfilePrompt.Style.FORUM_ROAST) }
            var customText by remember { mutableStateOf(profilePromptEditorState.getCustomText()) }
            var errorMessage by remember { mutableStateOf<String?>(null) }
            var userSwitchedToCustom by remember { mutableStateOf(false) }
            val customFocusRequester = remember { FocusRequester() }
            val keyboardController = LocalSoftwareKeyboardController.current
            LaunchedEffect(selectedStyle, userSwitchedToCustom) {
                if (selectedStyle == AiProfilePrompt.Style.CUSTOM && userSwitchedToCustom) {
                    withFrameNanos { }
                    customFocusRequester.requestFocus()
                    keyboardController?.show()
                } else if (selectedStyle != AiProfilePrompt.Style.CUSTOM) {
                    keyboardController?.hide()
                }
            }

            ClassicDialogSurface(
                title = stringResource(R.string.ai_settings_profile_prompt_title),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = {
                    val ok = confirmProfilePrompt(generation, selectedStyle, customText) { errorMessage = it; ToastUtils.error(it) }
                    if (ok) dismiss()
                },
                onDismiss = dismiss,
            ) {
                AiProfilePrompt.Style.entries.forEach { style ->
                    ClassicRadioOptionRow(
                        text = stringResource(profilePromptTitle(style)),
                        selected = selectedStyle == style,
                        onClick = {
                            if (profilePromptEditorState.isActive(generation)) {
                                userSwitchedToCustom = style == AiProfilePrompt.Style.CUSTOM
                                selectedStyle = style; errorMessage = null; profilePromptEditorState.selectStyle(style)
                            }
                        },
                    )
                }
                if (selectedStyle == AiProfilePrompt.Style.CUSTOM) {
                    Spacer(Modifier.height(ClassicDimens.spaceSM))
                    ClassicOutlinedTextField(
                        value = customText,
                        onValueChange = { value ->
                            customText = value; errorMessage = null
                            if (profilePromptEditorState.isActive(generation)) profilePromptEditorState.setCustomText(value)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(customFocusRequester),
                        minLines = 4,
                        maxLines = 8,
                        isError = errorMessage != null,
                        placeholder = stringResource(R.string.ai_settings_profile_prompt_hint),
                        supportingText = errorMessage?.let { err -> { Text(err) } },
                        keyboardOptions = KeyboardOptions(platformImeOptions = PlatformImeOptions("nm")),
                    )
                }
            }
        }
    }

    private fun showClassicModelEditor() {
        val generation = modelEditorState.open(model)
        val modelsState = mutableStateOf(modelEditorState.getModels())
        val loadStatusState = mutableStateOf(modelEditorState.getLoadStatus())
        val isCustomState = mutableStateOf(modelEditorState.isCustom())
        val selectedModelState = mutableStateOf(if (modelEditorState.isCustom()) null else modelEditorState.getModel())

        fun syncModelUi() {
            modelsState.value = modelEditorState.getModels()
            loadStatusState.value = modelEditorState.getLoadStatus()
            isCustomState.value = modelEditorState.isCustom()
            selectedModelState.value = if (modelEditorState.isCustom()) null else modelEditorState.getModel()
        }

        val created = showClassicDialog(onDismissExtra = ::invalidateModelDiscovery) { dismiss ->
            val models by modelsState
            val loadStatus by loadStatusState
            val isCustom by isCustomState
            val selectedModel by selectedModelState
            var customText by remember { mutableStateOf(modelEditorState.getCustomModel()) }
            val statusRes = modelStatusRes(loadStatus)
            var userSwitchedToCustom by remember { mutableStateOf(false) }
            val customFocusRequester = remember { FocusRequester() }
            val keyboardController = LocalSoftwareKeyboardController.current
            val maxModelListHeight = minOf(240.dp, (LocalConfiguration.current.screenHeightDp * 0.30f).dp)
            LaunchedEffect(isCustom, userSwitchedToCustom) {
                if (isCustom && userSwitchedToCustom) {
                    withFrameNanos { }
                    customFocusRequester.requestFocus()
                    keyboardController?.show()
                } else if (!isCustom) {
                    keyboardController?.hide()
                }
            }

            ClassicDialogSurface(
                title = stringResource(R.string.ai_settings_model_title),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                scrollableBody = false,
                onConfirm = {
                    if (modelEditorState.isActive(generation)) updateField(KEY_MODEL, modelEditorState.getModel().orEmpty())
                    dismiss()
                },
                onDismiss = dismiss,
            ) {
                if (statusRes != 0) {
                    Text(
                        text = stringResource(statusRes),
                        style = ClassicTextStyles.caption,
                        color = LocalClassicColors.current.textSecondary,
                        modifier = Modifier.padding(bottom = ClassicDimens.spaceSM),
                    )
                }
                Column(Modifier.fillMaxWidth().heightIn(max = maxModelListHeight).verticalScroll(rememberScrollState())) {
                    models.forEach { item ->
                        ClassicRadioOptionRow(
                            text = item,
                            selected = !isCustom && selectedModel == item,
                            compact = true,
                            onClick = {
                                if (modelEditorState.isActive(generation)) {
                                    userSwitchedToCustom = false
                                    modelEditorState.selectModel(item); syncModelUi()
                                }
                            },
                        )
                    }
                    ClassicRadioOptionRow(
                        text = stringResource(R.string.ai_settings_model_custom),
                        selected = isCustom,
                        compact = true,
                        onClick = {
                            if (modelEditorState.isActive(generation)) {
                                userSwitchedToCustom = true
                                modelEditorState.selectCustom(); syncModelUi()
                            }
                        },
                    )
                }
                if (isCustom) {
                    Spacer(Modifier.height(ClassicDimens.spaceSM))
                    ClassicOutlinedTextField(
                        value = customText,
                        onValueChange = { value ->
                            customText = value
                            if (modelEditorState.isActive(generation)) modelEditorState.setCustomModel(value)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(customFocusRequester),
                        singleLine = true,
                        placeholder = stringResource(R.string.ai_settings_model_hint),
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                            platformImeOptions = PlatformImeOptions("nm"),
                        ),
                    )
                }
            }
        }
        startModelDiscovery(generation, { dialog === created }, ::syncModelUi)
    }

    private fun invalidateModelDiscovery() {
        modelEditorState.close()
        modelsJob?.cancel()
        modelsJob = null
        modelsCall?.cancel()
        modelsCall = null
    }

    private fun updateField(key: String, value: String) {
        loadJob?.cancel()
        loadJob = null
        invalidateConnectionTest()
        invalidateModelDiscovery()
        when (key) {
            KEY_API_KEY -> if (value.trim().isNotEmpty()) {
                if (pendingApiKey != value) modelEditorState.clearModels()
                pendingApiKey = value
                hasChanges = true
            }
            KEY_ENDPOINT -> {
                if (endpoint != value) modelEditorState.clearModels()
                hasChanges = hasChanges || endpoint != value
                endpoint = value
            }
            KEY_MODEL -> {
                hasChanges = hasChanges || model != value
                model = value
            }
        }
        refreshRows()
    }

    private suspend fun currentApiKeyAsync(pendingKeySnapshot: String = pendingApiKey): String =
        pendingKeySnapshot.ifEmpty { configStore.loadAsync()?.apiKey.orEmpty() }

    private fun saveConfiguration() {
        if (saving) return
        loadJob?.cancel()
        loadJob = null
        invalidateConnectionTest()
        dismissEditor()
        val targetEndpoint = endpoint
        val targetModel = model
        val pendingKeySnapshot = pendingApiKey
        val targetPrompt = profilePromptEditorState.getPrompt()
        saving = true
        saveJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val apiKey = currentApiKeyAsync(pendingKeySnapshot)
                val config = AiConfig(targetEndpoint, apiKey, targetModel, targetPrompt)
                configStore.saveAsync(config)
                if (!isAdded || view == null) return@launch
                endpoint = config.endpoint
                model = config.model
                pendingApiKey = ""
                hasSavedConfig = true
                hasChanges = false
                refreshRows()
                ToastUtils.success(R.string.ai_settings_saved)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error !is AiConfigStore.StorageException && error !is IllegalArgumentException) throw error
                if (isAdded && view != null) {
                    ToastUtils.error(error.message)
                }
            } finally {
                saving = false
                saveJob = null
            }
        }
    }

    private fun testConnection() {
        invalidateConnectionTest()
        dismissEditor()
        val targetEndpoint = endpoint
        val targetModel = model
        val pendingKeySnapshot = pendingApiKey
        val targetPrompt = profilePromptEditorState.getPrompt()
        val generation = testGeneration
        testEnabled = false
        testSummary = getString(R.string.ai_settings_testing)
        refreshRows()
        testJob = viewLifecycleOwner.lifecycleScope.launch {
            var createdCall: Call? = null
            try {
                createdCall = withContext(Dispatchers.IO) {
                    val apiKey = currentApiKeyAsync(pendingKeySnapshot)
                    val config = AiConfig(targetEndpoint, apiKey, targetModel, targetPrompt)
                    ensureActive()
                    client.testConnection(config, object : AiSummaryClient.Callback {
                        override fun onSuccess(text: String) { mainHandler.post { finishConnectionTest(generation, null) } }
                        override fun onError(error: AiError) { mainHandler.post { finishConnectionTest(generation, error.message) } }
                    })
                }
                if (generation != testGeneration || !isAdded || !isResumed) {
                    createdCall.cancel()
                    return@launch
                }
                testCall = createdCall
            } catch (error: CancellationException) {
                createdCall?.cancel()
                throw error
            } catch (error: Exception) {
                createdCall?.cancel()
                val message = when (error) {
                    is AiConfigStore.StorageException, is IllegalArgumentException -> error.message
                    is RuntimeException -> getString(R.string.ai_settings_test_failed)
                    else -> throw error
                }
                finishConnectionTest(generation, message)
            } finally {
                testJob = null
            }
        }
    }

    private fun finishConnectionTest(generation: Long, errorMessage: String?) {
        if (generation != testGeneration || !isAdded || !isResumed) return
        testCall = null
        testEnabled = true
        if (errorMessage != null) {
            testSummary = errorMessage
            refreshRows()
            ToastUtils.error(errorMessage)
        } else {
            val message = if (hasChanges || !hasSavedConfig) R.string.ai_settings_test_success_unsaved else R.string.ai_settings_test_success
            testSummary = getString(message)
            refreshRows()
            ToastUtils.success(message)
        }
    }

    private fun invalidateConnectionTest() {
        testGeneration++
        testJob?.cancel()
        testJob = null
        testCall?.cancel()
        testCall = null
        testEnabled = true
        testSummary = null
        refreshRows()
    }

    private fun dismissEditor() {
        invalidateModelDiscovery()
        profilePromptEditorState.close()
        miuixDialog?.let { miuixDialog = null; dismissSettingsDialog(this, it) }
        dialog?.let { dialog = null; it.dismiss() }
    }

    override fun onResume() { super.onResume(); setTitle(getString(R.string.ai_settings_title)) }
    override fun onPause() {
        loadJob?.cancel()
        loadJob = null
        invalidateConnectionTest()
        dismissEditor()
        super.onPause()
    }
    override fun onDestroyView() {
        loadJob?.cancel()
        loadJob = null
        saveJob?.cancel()
        saveJob = null
        saving = false
        invalidateConnectionTest()
        dismissEditor()
        pendingApiKey = ""
        modelEditorState.clearModels()
        profilePromptEditorState.reset(AiProfilePrompt.DEFAULT)
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroyView()
    }

    companion object {
        private const val KEY_ENDPOINT = "ai_settings_endpoint"
        private const val KEY_API_KEY = "ai_settings_api_key"
        private const val KEY_MODEL = "ai_settings_model"
        internal const val KEY_PROFILE_PROMPT = "ai_settings_profile_prompt"
        internal const val KEY_TEST = "ai_settings_test"

        fun open(context: Context) {
            val intent = Intent(context, LauncherSubActivity::class.java).apply {
                putExtra("fragment", SettingsAiFragment::class.java.name)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

        private fun profilePromptTitle(style: AiProfilePrompt.Style): Int = when (style) {
            AiProfilePrompt.Style.FORUM_ROAST -> R.string.ai_settings_profile_prompt_roast
            AiProfilePrompt.Style.DETAILED -> R.string.ai_settings_profile_prompt_detailed
            AiProfilePrompt.Style.CUSTOM -> R.string.ai_settings_profile_prompt_custom
        }

        private fun modelStatusRes(status: AiModelEditorState.LoadStatus): Int = when (status) {
            AiModelEditorState.LoadStatus.LOADING -> R.string.ai_settings_models_loading
            AiModelEditorState.LoadStatus.EMPTY -> R.string.ai_settings_models_empty
            AiModelEditorState.LoadStatus.FAILED -> R.string.ai_settings_models_failed
            AiModelEditorState.LoadStatus.READY -> 0
        }
    }
}
