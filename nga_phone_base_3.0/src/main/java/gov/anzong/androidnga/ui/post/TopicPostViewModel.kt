package gov.anzong.androidnga.ui.post

import android.content.Context
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.mvp.model.TopicPostModel
import sp.phone.param.PostParam
import sp.phone.util.FunctionUtils

interface TopicPostRepository {
    suspend fun preparePost(param: PostParam): Result<PostParam>
    suspend fun submitPost(param: PostParam): Result<String>
    suspend fun uploadImage(context: Context, uri: Uri, param: PostParam): Result<PostAttachmentItem>
    suspend fun loadTopicCategories(param: PostParam): Result<List<String>> = Result.success(emptyList())
}

class DefaultTopicPostRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TopicPostRepository {

    private val topicPostModel: TopicPostModel by lazy { TopicPostModel(ioDispatcher) }

    override suspend fun preparePost(param: PostParam): Result<PostParam> =
        topicPostModel.getPostInfo(param)

    override suspend fun submitPost(param: PostParam): Result<String> =
        topicPostModel.post(param).map { it.trim().ifEmpty { DEFAULT_POST_SUCCESS } }

    override suspend fun uploadImage(
        context: Context,
        uri: Uri,
        param: PostParam,
    ): Result<PostAttachmentItem> =
        topicPostModel.uploadFile(uri, param).map { url ->
            PostAttachmentItem(url = url, localUri = uri.toString())
        }

    override suspend fun loadTopicCategories(param: PostParam): Result<List<String>> =
        topicPostModel.loadTopicCategory(param)

    private companion object {
        const val DEFAULT_POST_SUCCESS = "发贴完毕"
    }
}

class TopicPostViewModel(
    private val repository: TopicPostRepository = DefaultTopicPostRepository(),
    private val externalScope: CoroutineScope? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val savedStateHandle: SavedStateHandle? = null,
) : ViewModel() {

    constructor(savedStateHandle: SavedStateHandle) : this(
        repository = DefaultTopicPostRepository(),
        savedStateHandle = savedStateHandle,
    )

    private data class InitKey(
        val action: String?,
        val fid: Int,
        val tid: String?,
        val pid: String?,
        val stid: String?,
    ) {
        fun token(): String = "${action.orEmpty()}|$fid|${tid.orEmpty()}|${pid.orEmpty()}|${stid.orEmpty()}"
    }

    private val coroutineScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private val _uiState = MutableStateFlow(TopicPostUiState())
    val uiState: StateFlow<TopicPostUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<TopicPostEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TopicPostEvent> = _events.asSharedFlow()

    private var initializedKey: InitKey? = null
    private var prepareJob: Job? = null
    private var loadCategoriesJob: Job? = null

    fun initialize(
        param: PostParam,
        initialTitle: String = "",
        initialBody: String = "",
        accounts: List<PostAccountItem> = emptyList(),
        selectedAccountIndex: Int = 0,
        isMiuixStyle: Boolean = false,
        isFloatingSendButton: Boolean = true,
        defaultWysiwyg: Boolean = true,
        force: Boolean = false,
    ) {
        val key = InitKey(
            action = param.postAction,
            fid = param.postFid,
            tid = param.postTid,
            pid = param.postPid,
            stid = param.stid,
        )
        if (!force && initializedKey == key) return
        initializedKey = key
        loadCategoriesJob?.cancel()

        val resolvedAction = param.postAction?.takeIf { it.isNotBlank() } ?: ACTION_NEW
        val restored = !force && savedStateHandle?.get<String>(KEY_DRAFT_TOKEN) == key.token()
        val resolvedTitle = if (restored) {
            savedStateHandle?.get<String>(KEY_DRAFT_TITLE) ?: initialTitle.ifEmpty { param.postSubject.orEmpty() }
        } else {
            initialTitle.ifEmpty { param.postSubject.orEmpty() }
        }
        val resolvedBody = if (restored) {
            savedStateHandle?.get<String>(KEY_DRAFT_BODY) ?: initialBody.ifEmpty { param.postContent.orEmpty() }
        } else {
            initialBody.ifEmpty { param.postContent.orEmpty() }
        }
        val selStart = if (restored) {
            (savedStateHandle?.get<Int>(KEY_DRAFT_SEL_START) ?: resolvedBody.length).coerceIn(0, resolvedBody.length)
        } else {
            resolvedBody.length
        }
        val selEnd = if (restored) {
            (savedStateHandle?.get<Int>(KEY_DRAFT_SEL_END) ?: selStart).coerceIn(0, resolvedBody.length)
        } else {
            resolvedBody.length
        }
        val resolvedAnonymous = if (restored) savedStateHandle?.get<Boolean>(KEY_DRAFT_ANONYMOUS) ?: false else false
        val resolvedWysiwyg = if (restored) {
            savedStateHandle?.get<Boolean>(KEY_DRAFT_WYSIWYG) ?: defaultWysiwyg
        } else {
            defaultWysiwyg
        }
        val safeAccountIndex = if (accounts.isEmpty()) 0 else selectedAccountIndex.coerceIn(0, accounts.lastIndex)
        val showTitleField = if (isMiuixStyle) {
            resolvedAction != PostParam.ACTION_REPLY && resolvedAction != ACTION_QUOTE
        } else {
            true
        }

        _uiState.value = TopicPostUiState(
            param = param,
            action = resolvedAction,
            title = resolvedTitle,
            body = TextFieldValue(
                text = resolvedBody,
                selection = TextRange(selStart, selEnd),
            ),
            isAnonymous = resolvedAnonymous,
            isWysiwyg = resolvedWysiwyg,
            accounts = accounts,
            selectedAccountIndex = safeAccountIndex,
            showTitleField = showTitleField,
            isMiuixStyle = isMiuixStyle,
            isFloatingSendButton = isFloatingSendButton,
        )
        persistDraft()
        preparePost()
    }

    fun setFloatingSendButton(enabled: Boolean) {
        _uiState.update { state ->
            if (state.isFloatingSendButton == enabled) state else state.copy(isFloatingSendButton = enabled)
        }
    }

    fun preparePost() {
        prepareJob?.cancel()
        val targetParam = _uiState.value.param
        _uiState.update { it.copy(isPreparing = true, statusMessage = null) }
        prepareJob = coroutineScope.launch {
            val result = withContext(ioDispatcher) {
                repository.preparePost(targetParam)
            }
            result.onSuccess { preparedParam ->
                _uiState.update { state ->
                    state.copy(
                        param = preparedParam,
                        isPrepared = true,
                        isPreparing = false,
                    )
                }
            }.onFailure { error ->
                val message = error.message?.takeIf { it.isNotBlank() }
                    ?: "获取附件验证码失败，将无法上传附件！！"
                _uiState.update { state ->
                    state.copy(
                        isPreparing = false,
                        statusMessage = message,
                    )
                }
                _events.tryEmit(TopicPostEvent.ShowMessage(message, isError = true))
            }
        }
    }

    fun updateTitle(title: String) {
        _uiState.update { it.copy(title = title) }
        persistDraft()
    }

    fun prependTitle(prefix: String) {
        if (prefix.isEmpty()) return
        _uiState.update { state ->
            state.copy(title = prefix + state.title)
        }
        persistDraft()
    }

    fun updateBody(body: TextFieldValue) {
        _uiState.update { it.copy(body = body) }
        persistDraft()
    }

    fun transformBody(transform: (TextFieldValue) -> TextFieldValue) {
        _uiState.update { state ->
            state.copy(body = transform(state.body))
        }
        persistDraft()
    }

    fun insertSnippet(snippet: String) {
        transformBody { current -> insertIntoBody(current, snippet) }
    }

    fun wrapSelection(openTag: String, closeTag: String) {
        transformBody { current ->
            val text = current.text
            val start = current.selection.min.coerceIn(0, text.length)
            val end = current.selection.max.coerceIn(start, text.length)
            val selected = text.substring(start, end)
            val updatedText = buildString(text.length + openTag.length + closeTag.length) {
                append(text, 0, start)
                append(openTag)
                append(selected)
                append(closeTag)
                append(text, end, text.length)
            }
            val newSelection = TextRange(start + openTag.length, end + openTag.length)
            TextFieldValue(text = updatedText, selection = newSelection)
        }
    }

    fun setAnonymous(enabled: Boolean) {
        _uiState.update { it.copy(isAnonymous = enabled) }
        persistDraft()
    }

    fun togglePanel(panel: PostEditorPanel) {
        var shouldLoadCategories = false
        var wysiwygChanged = false
        _uiState.update { state ->
            val next = if (state.activePanel == panel) PostEditorPanel.None else panel
            shouldLoadCategories = next == PostEditorPanel.Category && state.categories.isEmpty()
            val nextWysiwyg = if (panel == PostEditorPanel.Format) false else state.isWysiwyg
            wysiwygChanged = nextWysiwyg != state.isWysiwyg
            state.copy(activePanel = next, isWysiwyg = nextWysiwyg)
        }
        if (wysiwygChanged) {
            persistDraft()
        }
        if (shouldLoadCategories) {
            loadCategories()
        }
    }

    fun setWysiwyg(enabled: Boolean) {
        _uiState.update { it.copy(isWysiwyg = enabled) }
        persistDraft()
    }

    fun loadCategories(force: Boolean = false) {
        val snapshot = _uiState.value
        if (!force && (snapshot.categories.isNotEmpty() || snapshot.isLoadingCategories)) return
        loadCategoriesJob?.cancel()
        val targetParam = snapshot.param
        _uiState.update { it.copy(isLoadingCategories = true) }
        loadCategoriesJob = coroutineScope.launch {
            val result = withContext(ioDispatcher) {
                repository.loadTopicCategories(targetParam)
            }
            result.onSuccess { list ->
                _uiState.update { state ->
                    state.copy(categories = list, isLoadingCategories = false)
                }
            }.onFailure { error ->
                val message = error.message?.takeIf { it.isNotBlank() } ?: "加载分类失败"
                _uiState.update { it.copy(isLoadingCategories = false) }
                _events.tryEmit(TopicPostEvent.ShowMessage(message, isError = true))
            }
        }
    }

    fun closePanel() {
        _uiState.update { state ->
            if (state.activePanel == PostEditorPanel.None) state else state.copy(activePanel = PostEditorPanel.None)
        }
    }

    fun updateAccounts(accounts: List<PostAccountItem>, selectedIndex: Int) {
        val safeIndex = if (accounts.isEmpty()) 0 else selectedIndex.coerceIn(0, accounts.lastIndex)
        _uiState.update { it.copy(accounts = accounts, selectedAccountIndex = safeIndex) }
    }

    fun selectAccount(index: Int) {
        _uiState.update { state ->
            if (state.accounts.isEmpty() || index !in state.accounts.indices) state
            else state.copy(selectedAccountIndex = index)
        }
    }

    fun uploadImage(context: Context, uri: Uri) = startImageUpload { targetParam ->
        repository.uploadImage(context, uri, targetParam)
    }

    internal fun startImageUpload(upload: suspend (PostParam) -> Result<PostAttachmentItem>) {
        if (_uiState.value.isUploading) {
            _events.tryEmit(TopicPostEvent.ShowMessage("正在上传图片，请稍候", isError = true))
            return
        }
        val targetParam = _uiState.value.param
        _uiState.update { it.copy(isUploading = true, statusMessage = null) }
        coroutineScope.launch {
            val result = withContext(ioDispatcher) { upload(targetParam) }
            result.onSuccess { item ->
                if (item.attachCode.isNotEmpty() || item.checkCode.isNotEmpty()) {
                    targetParam.appendAttachment(item.attachCode, item.checkCode)
                }
                val snippet = formatImageTag(item.url)
                _uiState.update { state ->
                    state.copy(
                        isUploading = false,
                        attachments = state.attachments + item,
                        body = insertIntoBody(state.body, snippet),
                    )
                }
                persistDraft()
                _events.tryEmit(TopicPostEvent.ShowMessage("上传成功", isError = false))
            }.onFailure { error ->
                val message = error.message?.takeIf { it.isNotBlank() } ?: "上传图片失败"
                _uiState.update { state ->
                    state.copy(isUploading = false, statusMessage = message)
                }
                _events.tryEmit(TopicPostEvent.UploadFailed(message))
            }
        }
    }

    fun submitPost(
        commitTitle: String = uiState.value.title,
        commitBody: String = uiState.value.body.text,
    ) {
        val snapshot = _uiState.value
        if (snapshot.isSending) {
            _events.tryEmit(TopicPostEvent.ShowMessage("请勿重复提交", isError = true))
            return
        }
        if (snapshot.isUploading) {
            _events.tryEmit(TopicPostEvent.ShowMessage("正在上传图片，请稍候", isError = true))
            return
        }
        if (snapshot.action == ACTION_NEW && commitTitle.isBlank()) {
            _events.tryEmit(TopicPostEvent.ShowMessage("请输入标题", isError = true))
            return
        }
        if (commitBody.isBlank()) {
            _events.tryEmit(TopicPostEvent.ShowMessage("请输入内容", isError = true))
            return
        }

        val preparedContent = prepareContentForSubmit(commitBody)
        val param = snapshot.param
        param.setAnonymous(snapshot.isAnonymous)
        param.postSubject = commitTitle
        param.postContent = preparedContent

        _uiState.update { it.copy(isSending = true, statusMessage = null) }
        coroutineScope.launch {
            val result = withContext(ioDispatcher) {
                repository.submitPost(param)
            }
            result.onSuccess { rawMessage ->
                val message = rawMessage.ifBlank { "发贴完毕" }
                _uiState.update { it.copy(isSending = false, statusMessage = message) }
                clearDraft()
                val replyRefreshTid = computeReplyRefreshTid(param)
                _events.tryEmit(
                    TopicPostEvent.PostSucceeded(
                        message = message,
                        replyRefreshTid = replyRefreshTid,
                    ),
                )
            }.onFailure { error ->
                val message = error.message?.takeIf { it.isNotBlank() } ?: "发帖失败"
                _uiState.update { it.copy(isSending = false, statusMessage = message) }
                _events.tryEmit(TopicPostEvent.ShowMessage(message, isError = true))
            }
        }
    }

    private fun persistDraft() {
        val handle = savedStateHandle ?: return
        val key = initializedKey ?: return
        val state = _uiState.value
        handle[KEY_DRAFT_TOKEN] = key.token()
        handle[KEY_DRAFT_TITLE] = state.title
        handle[KEY_DRAFT_BODY] = state.body.text
        handle[KEY_DRAFT_SEL_START] = state.body.selection.start
        handle[KEY_DRAFT_SEL_END] = state.body.selection.end
        handle[KEY_DRAFT_ANONYMOUS] = state.isAnonymous
        handle[KEY_DRAFT_WYSIWYG] = state.isWysiwyg
    }

    private fun clearDraft() {
        val handle = savedStateHandle ?: return
        handle.remove<String>(KEY_DRAFT_TOKEN)
        handle.remove<String>(KEY_DRAFT_TITLE)
        handle.remove<String>(KEY_DRAFT_BODY)
        handle.remove<Int>(KEY_DRAFT_SEL_START)
        handle.remove<Int>(KEY_DRAFT_SEL_END)
        handle.remove<Boolean>(KEY_DRAFT_ANONYMOUS)
        handle.remove<Boolean>(KEY_DRAFT_WYSIWYG)
    }

    override fun onCleared() {
        super.onCleared()
        prepareJob?.cancel()
        loadCategoriesJob?.cancel()
    }

    companion object {
        const val ACTION_NEW = "new"
        const val ACTION_QUOTE = "quote"
        const val ACTION_MODIFY = "modify"

        private const val KEY_DRAFT_TOKEN = "post_draft_token"
        private const val KEY_DRAFT_TITLE = "post_draft_title"
        private const val KEY_DRAFT_BODY = "post_draft_body"
        private const val KEY_DRAFT_SEL_START = "post_draft_sel_start"
        private const val KEY_DRAFT_SEL_END = "post_draft_sel_end"
        private const val KEY_DRAFT_ANONYMOUS = "post_draft_anonymous"
        private const val KEY_DRAFT_WYSIWYG = "post_draft_wysiwyg"

        internal fun insertIntoBody(current: TextFieldValue, snippet: String): TextFieldValue {
            val text = current.text
            val start = current.selection.min.coerceIn(0, text.length)
            val end = current.selection.max.coerceIn(start, text.length)
            val updatedText = buildString(text.length - (end - start) + snippet.length) {
                append(text, 0, start)
                append(snippet)
                append(text, end, text.length)
            }
            val cursor = start + snippet.length
            return TextFieldValue(text = updatedText, selection = TextRange(cursor))
        }

        internal fun formatImageTag(url: String): String {
            val trimmed = url.trim()
            return when {
                trimmed.startsWith("[img]", ignoreCase = true) -> "$trimmed\n"
                trimmed.startsWith("./") ||
                    trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true) -> "[img]$trimmed[/img]\n"
                else -> "[img]./$trimmed[/img]\n"
            }
        }

        internal fun computeReplyRefreshTid(param: PostParam): Int? {
            if (PostParam.ACTION_REPLY != param.postAction) return null
            val parsed = param.postTid?.trim()?.toIntOrNull() ?: return null
            return parsed.takeIf { it > 0 }
        }

        internal fun prepareContentForSubmit(rawBody: String): String {
            var start = rawBody.lastIndexOf("[/quote]")
            start = if (start < 0) 0 else start + "[/quote]".length
            while (start < rawBody.length && rawBody[start].isWhitespace()) start++
            if (start < rawBody.length && rawBody.indexOf('[', start) < 0 && rawBody.indexOf(']', start) < 0) {
                val tail = rawBody.substring(start)
                val colored = runCatching { FunctionUtils.ColorTxtCheck(tail) }.getOrDefault(tail)
                return rawBody.substring(0, start) + colored
            }
            return rawBody
        }
    }
}
