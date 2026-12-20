package gov.anzong.androidnga.activity

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.post.PostAccountChoiceSession
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.post.PostAccountItem
import gov.anzong.androidnga.ui.post.PostEditorPanel
import gov.anzong.androidnga.ui.post.TopicPostEvent
import gov.anzong.androidnga.ui.post.TopicPostScreen
import gov.anzong.androidnga.ui.post.TopicPostViewModel
import kotlinx.coroutines.launch
import sp.phone.common.UserManagerImpl
import sp.phone.param.ParamKey
import sp.phone.param.PostParam
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.function.IntConsumer

class PostActivity : BaseActivity() {

    private lateinit var viewModel: TopicPostViewModel

    private var initialTitle: String = ""
    private var initialBody: String = ""
    private var showDiscardDialog by mutableStateOf(false)

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            viewModel.uploadImage(this, uri)
        }
    }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            handleBackNavigation()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        super.onCreate(savedInstanceState)

        val param = parsePostParam(intent)
        val action = param.postAction
        if (action == null) {
            finish()
            return
        }

        setTitle(getTitleResId(action))
        viewModel = ViewModelProvider(this)[TopicPostViewModel::class.java]

        initialTitle = param.postSubject.orEmpty()
        initialBody = param.postContent.orEmpty()
        val (accounts, selectedAccountIndex) = loadAccounts()
        viewModel.initialize(
            param = param,
            initialTitle = initialTitle,
            initialBody = initialBody,
            accounts = accounts,
            selectedAccountIndex = selectedAccountIndex,
            isMiuixStyle = isMiuixPage(),
        )

        onBackPressedDispatcher.addCallback(this, backCallback)
        observeEvents()

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            TopicPostScreen(
                state = uiState,
                onBack = ::handleBackNavigation,
                onSubmit = { viewModel.submitPost() },
                onTitleChange = viewModel::updateTitle,
                onBodyChange = viewModel::updateBody,
                onTransformBody = viewModel::transformBody,
                onInsertSnippet = viewModel::insertSnippet,
                onSelectCategory = viewModel::prependTitle,
                onRetryCategories = { viewModel.loadCategories(force = true) },
                onToggleAnonymous = { enabled ->
                    if (enabled) {
                        ToastUtils.info(ANONYMOUS_WARNING_TEXT)
                    }
                    viewModel.setAnonymous(enabled)
                },
                onToggleHidden = viewModel::setHidden,
                onTogglePreview = viewModel::togglePreview,
                onTogglePanel = viewModel::togglePanel,
                onClosePanel = viewModel::closePanel,
                onSelectAccount = ::selectAccount,
                onPickImage = { pickImageLauncher.launch(IMAGE_MIME_TYPE) },
                onInsertAttachment = { attachment ->
                    viewModel.insertSnippet(TopicPostViewModel.formatImageTag(attachment.url))
                },
            )
            if (showDiscardDialog) {
                DiscardDraftDialog(
                    isMiuixStyle = uiState.isMiuixStyle,
                    onDismiss = { showDiscardDialog = false },
                    onConfirmDiscard = {
                        showDiscardDialog = false
                        finishWithBackNavigation()
                    },
                )
            }
        }
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    private fun observeEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        is TopicPostEvent.PostSucceeded -> {
                            if (event.message.isNotBlank()) {
                                ToastUtils.success(event.message)
                            }
                            val replyTid = event.replyRefreshTid
                            if (replyTid != null && replyTid > 0) {
                                val resultIntent = Intent().putExtra(
                                    PostParam.EXTRA_REPLY_REFRESH_TID,
                                    replyTid,
                                )
                                setResult(Activity.RESULT_OK, resultIntent)
                            } else {
                                setResult(Activity.RESULT_OK)
                            }
                            finish()
                        }

                        is TopicPostEvent.ShowMessage -> {
                            if (event.isError) {
                                ToastUtils.error(event.message)
                            } else {
                                ToastUtils.info(event.message)
                            }
                        }

                        is TopicPostEvent.UploadFailed -> {
                            ToastUtils.error(event.message)
                        }
                    }
                }
            }
        }
    }

    private fun handleBackNavigation() {
        if (showDiscardDialog) {
            showDiscardDialog = false
            return
        }
        val state = viewModel.uiState.value
        if (state.activePanel != PostEditorPanel.None) {
            viewModel.closePanel()
            return
        }
        if (state.showPreview) {
            viewModel.togglePreview()
            return
        }
        if (hasUnsavedChanges()) {
            showDiscardDialog = true
            return
        }
        finishWithBackNavigation()
    }

    private fun hasUnsavedChanges(): Boolean {
        val state = viewModel.uiState.value
        return state.title != initialTitle || state.body.text != initialBody
    }

    private fun finishWithBackNavigation() {
        backCallback.isEnabled = false
        onBackPressedDispatcher.onBackPressed()
    }

    private fun selectAccount(index: Int) {
        val manager = UserManagerImpl.getInstance()
        val currentUsers = manager.userList
        if (index !in currentUsers.indices) return
        val session = PostAccountChoiceSession(currentUsers.size)
        session.choose(
            index,
            IntConsumer { chosen ->
                val changed = chosen != manager.activeUserIndex
                if (changed) {
                    manager.setActiveUser(chosen)
                }
                viewModel.selectAccount(chosen)
                if (changed) {
                    viewModel.preparePost()
                }
            },
        )
    }

    private fun loadAccounts(): Pair<List<PostAccountItem>, Int> {
        val manager = UserManagerImpl.getInstance()
        val users = manager.userList
        val items = users.mapIndexed { index, user ->
            PostAccountItem(
                index = index,
                userId = user.userId,
                nickName = user.nickName.orEmpty(),
                avatarUrl = user.avatarUrl,
            )
        }
        val selectedIndex = if (items.isEmpty()) {
            0
        } else {
            manager.activeUserIndex.coerceIn(0, items.lastIndex)
        }
        return items to selectedIndex
    }

    private fun parsePostParam(intent: Intent): PostParam {
        val tid = intent.getStringExtra(ParamKey.KEY_TID)
        val fid = intent.getIntExtra(ParamKey.KEY_FID, DEFAULT_FID)
        val title = intent.getStringExtra(EXTRA_TITLE)
        val pid = intent.getStringExtra(ParamKey.KEY_PID)
        val action = intent.getStringExtra(ParamKey.KEY_ACTION)
        val prefix = intent.getStringExtra(EXTRA_PREFIX)
        val stid = intent.getStringExtra(ParamKey.KEY_STID)
        return PostParam(tid, title, prefix).apply {
            postAction = action
            postPid = pid
            postFid = fid
            this.stid = stid
        }
    }

    private fun getTitleResId(action: String): Int = when (action) {
        PostParam.ACTION_REPLY,
        TopicPostViewModel.ACTION_QUOTE,
        -> R.string.reply_thread

        TopicPostViewModel.ACTION_MODIFY -> R.string.modify_thread
        else -> R.string.new_thread
    }

    companion object {
        private const val DEFAULT_FID = -7
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_PREFIX = "prefix"
        private const val IMAGE_MIME_TYPE = "image/*"
        private const val ANONYMOUS_WARNING_TEXT = "匿名发帖/回复每次将扣除一百铜币,慎重"
    }
}

@Composable
private fun DiscardDraftDialog(
    isMiuixStyle: Boolean,
    onDismiss: () -> Unit,
    onConfirmDiscard: () -> Unit,
) {
    if (isMiuixStyle) {
        NgaMiuixTheme {
            val scheme = MiuixTheme.colorScheme
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = scheme.surfaceContainer,
                titleContentColor = scheme.onSurface,
                textContentColor = scheme.onSurfaceVariantSummary,
                title = { Text(text = "放弃编辑？") },
                text = { Text(text = "当前内容尚未发送，确定要退出并放弃已输入的内容吗？") },
                confirmButton = {
                    TextButton(onClick = onConfirmDiscard) {
                        Text(text = "放弃", color = scheme.primary)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(text = "继续编辑", color = scheme.onSurfaceVariantSummary)
                    }
                },
            )
        }
    } else {
        AppM3Theme {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                title = { Text(text = "放弃编辑？") },
                text = { Text(text = "当前内容尚未发送，确定要退出并放弃已输入的内容吗？") },
                confirmButton = {
                    TextButton(onClick = onConfirmDiscard) {
                        Text(text = "放弃")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(text = "继续编辑")
                    }
                },
            )
        }
    }
}
