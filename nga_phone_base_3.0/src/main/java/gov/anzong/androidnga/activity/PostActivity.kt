package gov.anzong.androidnga.activity

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialog
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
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
import java.util.function.IntConsumer

class PostActivity : BaseActivity() {

    private lateinit var viewModel: TopicPostViewModel

    private var initialTitle: String = ""
    private var initialBody: String = ""
    private var showDiscardDialog by mutableStateOf(false)
    private var closePanelRestoreImeTick by mutableStateOf(0)
    private var accountChoiceSession: PostAccountChoiceSession? = null
    private var accountSnapshot: List<PostAccountItem> = emptyList()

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
        WindowCompat.setDecorFitsSystemWindows(window, false)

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
        accountSnapshot = accounts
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
                restoreImeTick = closePanelRestoreImeTick,
                onBack = ::handleBackNavigation,
                onSubmit = { viewModel.submitPost() },
                onTitleChange = viewModel::updateTitle,
                onBodyChange = viewModel::updateBody,
                onTransformBody = viewModel::transformBody,
                onInsertSnippet = viewModel::insertSnippet,
                onSelectCategory = viewModel::prependTitle,
                onRetryCategories = { viewModel.loadCategories(force = true) },
                onToggleAnonymous = { enabled ->
                    if (enabled) ToastUtils.info(ANONYMOUS_WARNING_TEXT)
                    viewModel.setAnonymous(enabled)
                },
                onToggleWysiwyg = viewModel::setWysiwyg,
                onTogglePanel = viewModel::togglePanel,
                onClosePanel = viewModel::closePanel,
                onOpenAccountPicker = ::prepareAccountPicker,
                onSelectAccount = ::selectAccount,
                onPickImage = { pickImageLauncher.launch(IMAGE_MIME_TYPE) },
                onInsertAttachment = { attachment ->
                    viewModel.insertSnippet(TopicPostViewModel.formatImageTag(attachment.url))
                },
            )
            DiscardDraftDialog(
                show = showDiscardDialog,
                isMiuixStyle = uiState.isMiuixStyle,
                onDismiss = { showDiscardDialog = false },
                onConfirmDiscard = {
                    showDiscardDialog = false
                    finishWithBackNavigation()
                },
            )
        }
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    private fun observeEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        is TopicPostEvent.PostSucceeded -> {
                            if (event.message.isNotBlank()) ToastUtils.success(event.message)
                            val replyTid = event.replyRefreshTid
                            if (replyTid != null && replyTid > 0) {
                                setResult(
                                    Activity.RESULT_OK,
                                    Intent().putExtra(PostParam.EXTRA_REPLY_REFRESH_TID, replyTid),
                                )
                            } else {
                                setResult(Activity.RESULT_OK)
                            }
                            finish()
                        }

                        is TopicPostEvent.ShowMessage -> {
                            if (event.isError) ToastUtils.error(event.message) else ToastUtils.info(event.message)
                        }

                        is TopicPostEvent.UploadFailed -> ToastUtils.error(event.message)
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
            closePanelRestoreImeTick++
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

    private fun prepareAccountPicker() {
        val (accounts, selectedIndex) = loadAccounts()
        accountSnapshot = accounts
        accountChoiceSession = PostAccountChoiceSession(accounts.size)
        viewModel.updateAccounts(accounts, selectedIndex)
    }

    private fun selectAccount(index: Int) {
        val snapshot = accountSnapshot
        val session = accountChoiceSession ?: PostAccountChoiceSession(snapshot.size).also { accountChoiceSession = it }
        session.choose(
            index,
            IntConsumer { chosen ->
                val expected = snapshot.getOrNull(chosen) ?: return@IntConsumer
                val manager = UserManagerImpl.getInstance()
                val currentUsers = manager.userList
                if (chosen !in currentUsers.indices || currentUsers[chosen].userId != expected.userId) return@IntConsumer
                val changed = chosen != manager.activeUserIndex
                if (changed) manager.setActiveUser(chosen)
                viewModel.selectAccount(chosen)
                if (changed) viewModel.preparePost()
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
        val selectedIndex = if (items.isEmpty()) 0 else manager.activeUserIndex.coerceIn(0, items.lastIndex)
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
    show: Boolean,
    isMiuixStyle: Boolean,
    onDismiss: () -> Unit,
    onConfirmDiscard: () -> Unit,
) {
    if (isMiuixStyle) {
        NgaMiuixTheme {
            MiuixConfirmationDialog(
                show = show,
                title = "放弃编辑？",
                message = "当前内容尚未发送，确定要退出并放弃已输入的内容吗？",
                confirmText = "放弃",
                cancelText = "继续编辑",
                onConfirm = onConfirmDiscard,
                onNegative = onDismiss,
                onCancel = onDismiss,
            )
        }
    } else if (show) {
        ClassicTheme {
            ClassicAlertDialog(
                onDismissRequest = onDismiss,
                title = "放弃编辑？",
                confirmText = "放弃",
                onConfirm = onConfirmDiscard,
                dismissText = "继续编辑",
                onDismiss = onDismiss,
            ) {
                ClassicDialogBodyText(
                    text = "当前内容尚未发送，确定要退出并放弃已输入的内容吗？",
                )
            }
        }
    }
}
