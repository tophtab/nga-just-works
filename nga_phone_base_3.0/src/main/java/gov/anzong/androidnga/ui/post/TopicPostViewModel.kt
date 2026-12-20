package gov.anzong.androidnga.ui.post

import android.content.Context
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import gov.anzong.androidnga.http.OnHttpCallBack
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import sp.phone.mvp.model.TopicPostModel
import sp.phone.param.PostParam
import sp.phone.task.TopicPostTask
import sp.phone.util.FunctionUtils
import kotlin.coroutines.resume

interface TopicPostRepository {
    suspend fun preparePost(param: PostParam): Result<PostParam>
    suspend fun submitPost(param: PostParam): Result<String>
    suspend fun uploadImage(context: Context, uri: Uri, param: PostParam): Result<PostAttachmentItem>
    suspend fun loadTopicCategories(param: PostParam): Result<List<String>> = Result.success(emptyList())
}

class DefaultTopicPostRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TopicPostRepository {

    @Volatile
    private var topicPostModelInstance: TopicPostModel? = null

    private val topicPostModel: TopicPostModel
        get() = topicPostModelInstance ?: synchronized(this) {
            topicPostModelInstance ?: TopicPostModel(
                ioDispatcher = ioDispatcher,
                mainDispatcher = ioDispatcher,
            ).also { topicPostModelInstance = it }
        }

    override suspend fun preparePost(param: PostParam): Result<PostParam> =
        suspendCancellableCoroutine { continuation ->
            topicPostModel.getPostInfo(
                param,
                object : OnHttpCallBack<PostParam> {
                    override fun onSuccess(data: PostParam) {
                        if (continuation.isActive) {
                            continuation.resume(Result.success(data))
                        }
                    }

                    override fun onError(text: String?) {
                        if (continuation.isActive) {
                            continuation.resume(
                                Result.failure(IllegalStateException(text ?: DEFAULT_PREPARE_ERROR)),
                            )
                        }
                    }

                    override fun onError(msg: String?, t: Throwable?) {
                        if (continuation.isActive) {
                            val error = t ?: IllegalStateException(msg ?: DEFAULT_PREPARE_ERROR)
                            val wrapped = if (!msg.isNullOrBlank() && error.message != msg) {
                                IllegalStateException(msg, error)
                            } else {
                                error
                            }
                            continuation.resume(Result.failure(wrapped))
                        }
                    }
                },
            )
        }

    override suspend fun submitPost(param: PostParam): Result<String> =
        suspendCancellableCoroutine { continuation ->
            topicPostModel.post(
                param,
                object : TopicPostTask.CallBack {
                    override fun onArticlePostFinished(isSuccess: Boolean, result: String?) {
                        if (!continuation.isActive) return
                        val message = result?.trim().orEmpty()
                        if (isSuccess) {
                            continuation.resume(Result.success(message.ifEmpty { DEFAULT_POST_SUCCESS }))
                        } else {
                            continuation.resume(
                                Result.failure(IllegalStateException(message.ifEmpty { DEFAULT_POST_ERROR })),
                            )
                        }
                    }
                },
            )
        }

    override suspend fun uploadImage(
        context: Context,
        uri: Uri,
        param: PostParam,
    ): Result<PostAttachmentItem> =
        suspendCancellableCoroutine { continuation ->
            topicPostModel.uploadFile(
                uri,
                param,
                object : OnHttpCallBack<String> {
                    override fun onSuccess(data: String) {
                        if (continuation.isActive) {
                            // TopicPostModel.uploadFile already appends attachment & check codes to param.
                            continuation.resume(
                                Result.success(
                                    PostAttachmentItem(
                                        url = data,
                                        localUri = uri.toString(),
                                    ),
                                ),
                            )
                        }
                    }

                    override fun onError(text: String?) {
                        if (continuation.isActive) {
                            continuation.resume(
                                Result.failure(IllegalStateException(text ?: DEFAULT_UPLOAD_ERROR)),
                            )
                        }
                    }

                    override fun onError(msg: String?, t: Throwable?) {
                        if (continuation.isActive) {
                            val error = t ?: IllegalStateException(msg ?: DEFAULT_UPLOAD_ERROR)
                            val wrapped = if (!msg.isNullOrBlank() && error.message != msg) {
                                IllegalStateException(msg, error)
                            } else {
                                error
                            }
                            continuation.resume(Result.failure(wrapped))
                        }
                    }
                },
            )
        }

    override suspend fun loadTopicCategories(param: PostParam): Result<List<String>> =
        suspendCancellableCoroutine { continuation ->
            topicPostModel.loadTopicCategory(
                param,
                object : OnHttpCallBack<List<String>> {
                    override fun onSuccess(data: List<String>) {
                        if (continuation.isActive) {
                            continuation.resume(Result.success(data))
                        }
                    }

                    override fun onError(text: String?) {
                        if (continuation.isActive) {
                            continuation.resume(
                                Result.failure(IllegalStateException(text ?: DEFAULT_CATEGORY_ERROR)),
                            )
                        }
                    }

                    override fun onError(msg: String?, t: Throwable?) {
                        if (continuation.isActive) {
                            val error = t ?: IllegalStateException(msg ?: DEFAULT_CATEGORY_ERROR)
                            continuation.resume(Result.failure(error))
                        }
                    }
                },
            )
        }

    fun detach() {
        topicPostModelInstance?.detach()
    }

    private companion object {
        const val DEFAULT_PREPARE_ERROR = "获取附件验证码失败，将无法上传附件！！"
        const val DEFAULT_POST_SUCCESS = "发贴完毕"
        const val DEFAULT_POST_ERROR = "发帖失败"
        const val DEFAULT_UPLOAD_ERROR = "上传图片失败"
        const val DEFAULT_CATEGORY_ERROR = "加载分类失败"
    }
}

class TopicPostViewModel(
    private val repository: TopicPostRepository = DefaultTopicPostRepository(),
    private val externalScope: CoroutineScope? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    constructor() : this(DefaultTopicPostRepository())

    private data class InitKey(
        val action: String?,
        val fid: Int,
        val tid: String?,
        val pid: String?,
        val stid: String?,
    )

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
        force: Boolean = false,
    ) {
        val key = InitKey(
            action = param.postAction,
            fid = param.postFid,
            tid = param.postTid,
            pid = param.postPid,
            stid = param.stid,
        )
        if (!force && initializedKey == key) {
            return
        }
        initializedKey = key
        loadCategoriesJob?.cancel()

        val resolvedAction = param.postAction?.takeIf { it.isNotBlank() } ?: ACTION_NEW
        val resolvedTitle = initialTitle.ifEmpty { param.postSubject.orEmpty() }
        val resolvedBody = initialBody.ifEmpty { param.postContent.orEmpty() }
        val safeAccountIndex = if (accounts.isEmpty()) {
            0
        } else {
            selectedAccountIndex.coerceIn(0, accounts.lastIndex)
        }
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
                selection = TextRange(resolvedBody.length),
            ),
            accounts = accounts,
            selectedAccountIndex = safeAccountIndex,
            showTitleField = showTitleField,
            isMiuixStyle = isMiuixStyle,
        )

        preparePost()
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
    }

    fun prependTitle(prefix: String) {
        if (prefix.isEmpty()) return
        _uiState.update { state ->
            state.copy(title = prefix + state.title)
        }
    }

    fun updateBody(body: TextFieldValue) {
        _uiState.update { it.copy(body = body) }
    }

    fun transformBody(transform: (TextFieldValue) -> TextFieldValue) {
        _uiState.update { state ->
            state.copy(body = transform(state.body))
        }
    }

    fun insertSnippet(snippet: String) {
        transformBody { current ->
            insertIntoBody(current, snippet)
        }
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
    }

    fun setHidden(enabled: Boolean) {
        _uiState.update { it.copy(isHidden = enabled) }
    }

    fun togglePreview() {
        _uiState.update { it.copy(showPreview = !it.showPreview) }
    }

    fun togglePanel(panel: PostEditorPanel) {
        var shouldLoadCategories = false
        _uiState.update { state ->
            val next = if (state.activePanel == panel) PostEditorPanel.None else panel
            shouldLoadCategories = next == PostEditorPanel.Category && state.categories.isEmpty()
            state.copy(activePanel = next)
        }
        if (shouldLoadCategories) {
            loadCategories()
        }
    }

    fun loadCategories(force: Boolean = false) {
        val snapshot = _uiState.value
        if (!force && (snapshot.categories.isNotEmpty() || snapshot.isLoadingCategories)) {
            return
        }
        loadCategoriesJob?.cancel()
        val targetParam = snapshot.param
        _uiState.update { it.copy(isLoadingCategories = true) }
        loadCategoriesJob = coroutineScope.launch {
            val result = withContext(ioDispatcher) {
                repository.loadTopicCategories(targetParam)
            }
            result.onSuccess { list ->
                _uiState.update { state ->
                    state.copy(
                        categories = list,
                        isLoadingCategories = false,
                    )
                }
            }.onFailure { error ->
                val message = error.message?.takeIf { it.isNotBlank() } ?: "加载分类失败"
                _uiState.update { state ->
                    state.copy(isLoadingCategories = false)
                }
                _events.tryEmit(TopicPostEvent.ShowMessage(message, isError = true))
            }
        }
    }

    fun closePanel() {
        _uiState.update { state ->
            if (state.activePanel == PostEditorPanel.None) {
                state
            } else {
                state.copy(activePanel = PostEditorPanel.None)
            }
        }
    }

    fun selectAccount(index: Int) {
        _uiState.update { state ->
            if (state.accounts.isEmpty() || index !in state.accounts.indices) {
                state
            } else {
                state.copy(selectedAccountIndex = index)
            }
        }
    }

    fun uploadImage(context: Context, uri: Uri) {
        if (_uiState.value.isUploading) return
        val targetParam = _uiState.value.param
        _uiState.update { it.copy(isUploading = true, statusMessage = null) }
        coroutineScope.launch {
            val result = withContext(ioDispatcher) {
                repository.uploadImage(context, uri, targetParam)
            }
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
                _events.tryEmit(TopicPostEvent.ShowMessage("上传成功", isError = false))
            }.onFailure { error ->
                val message = error.message?.takeIf { it.isNotBlank() } ?: "上传图片失败"
                _uiState.update { state ->
                    state.copy(
                        isUploading = false,
                        statusMessage = message,
                    )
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

    override fun onCleared() {
        super.onCleared()
        prepareJob?.cancel()
        loadCategoriesJob?.cancel()
        (repository as? DefaultTopicPostRepository)?.detach()
    }

    companion object {
        const val ACTION_NEW = "new"
        const val ACTION_QUOTE = "quote"
        const val ACTION_MODIFY = "modify"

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
            // Keep quoted history and explicit BBCode intact. Only plain replies use the optional
            // rainbow filter, matching TopicPostPresenter.post.
            var start = rawBody.lastIndexOf("[/quote]")
            start = if (start < 0) 0 else start + "[/quote]".length
            while (start < rawBody.length && rawBody[start].isWhitespace()) {
                start++
            }
            if (start < rawBody.length &&
                rawBody.indexOf('[', start) < 0 &&
                rawBody.indexOf(']', start) < 0
            ) {
                val tail = rawBody.substring(start)
                val colored = try {
                    FunctionUtils.ColorTxtCheck(tail)
                } catch (_: Throwable) {
                    tail
                }
                return rawBody.substring(0, start) + colored
            }
            return rawBody
        }
    }
}
