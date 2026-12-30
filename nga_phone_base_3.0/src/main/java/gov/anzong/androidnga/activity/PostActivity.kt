package gov.anzong.androidnga.activity

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.drawer.MiuixAccountMenu
import gov.anzong.androidnga.activity.post.PostAccountChoiceSession
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.post.PostAccountItem
import gov.anzong.androidnga.ui.post.TopicPostEvent
import gov.anzong.androidnga.ui.post.TopicPostScreen
import gov.anzong.androidnga.ui.post.TopicPostViewModel
import kotlinx.coroutines.launch
import sp.phone.common.PhoneConfiguration
import sp.phone.common.User
import sp.phone.common.UserManagerImpl
import sp.phone.param.ParamKey
import sp.phone.param.PostParam
import sp.phone.util.ActivityUtils

class PostActivity : BaseActivity() {

    private lateinit var viewModel: TopicPostViewModel

    private var accountChoiceSession: PostAccountChoiceSession? = null
    private var accountSnapshot: List<PostAccountItem> = emptyList()
    private var miuixPostAccountState: UserManager.AccountState? = null
    private var preImeBackInvokedCallback: OnBackInvokedCallback? = null
    private var preImeBackCallbackRegistered: Boolean = false

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            viewModel.uploadImage(this, uri)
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

        val miuixAccounts = if (isMiuixPage()) UserManager.accountState.value else null
        miuixPostAccountState = miuixAccounts
        val (accounts, selectedAccountIndex) = miuixAccounts?.let {
            it.users.toPostAccountItems() to it.activeIndex
        } ?: loadAccounts()
        accountSnapshot = accounts
        val floatingSendButton = PhoneConfiguration.getInstance().isFloatingPostSendButton()
        val defaultWysiwyg = PhoneConfiguration.getInstance().postEditorWysiwyg
        viewModel.initialize(
            param = param,
            initialTitle = param.postSubject.orEmpty(),
            initialBody = param.postContent.orEmpty(),
            accounts = accounts,
            selectedAccountIndex = selectedAccountIndex,
            isMiuixStyle = isMiuixPage(),
            isFloatingSendButton = floatingSendButton,
            defaultWysiwyg = defaultWysiwyg,
        )
        viewModel.setFloatingSendButton(floatingSendButton)

        observeEvents()
        if (miuixAccounts != null) {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    UserManager.accountState.collect { syncMiuixPostAccounts(it) }
                }
            }
        }

        val composeView = ComposeView(this).apply {
            setContent {
                val uiState by viewModel.uiState.collectAsState()
                TopicPostScreen(
                    state = uiState,
                    onBack = ::exitPost,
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
                    onTogglePanel = viewModel::togglePanel,
                    onClosePanel = viewModel::closePanel,
                    onSetWysiwyg = { enabled ->
                        PhoneConfiguration.getInstance().postEditorWysiwyg = enabled
                        viewModel.setWysiwyg(enabled)
                    },
                    onOpenAccountPicker = ::prepareAccountPicker,
                    onSelectAccount = ::selectAccount,
                    onPickImage = { pickImageLauncher.launch(IMAGE_MIME_TYPE) },
                    onInsertAttachment = { attachment ->
                        viewModel.insertSnippet(TopicPostViewModel.formatImageTag(attachment.url))
                    },
                    accountAction = {
                        MiuixAccountMenu(
                            accountStates = UserManager.accountState,
                            enabled = !uiState.isSending && !uiState.isUploading,
                            onSwitch = ::selectMiuixAccount,
                            onLogin = ::loginFromPost,
                        )
                    },
                )
            }
        }
        val rootContainer = PreImeBackContainer(
            context = this,
            onImeVisibilityChanged = ::updatePreImeBackRegistration,
            onPreImeBack = { onBackPressedDispatcher.onBackPressed() },
        ).apply {
            addView(
                composeView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        setContentView(rootContainer)
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    override fun onResume() {
        super.onResume()
        if (::viewModel.isInitialized) {
            viewModel.setFloatingSendButton(PhoneConfiguration.getInstance().isFloatingPostSendButton())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val imeVisible = ViewCompat.getRootWindowInsets(window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            updatePreImeBackRegistration(imeVisible)
        }
    }

    override fun finish() {
        unregisterPreImeBackCallback()
        hideSoftKeyboard()
        super.finish()
    }

    override fun onDestroy() {
        unregisterPreImeBackCallback()
        super.onDestroy()
    }

    private fun exitPost() {
        finish()
        if (isMiuixStyle) MiuixTransitions.applyClose(this)
    }

    private fun hideSoftKeyboard() {
        val target = currentFocus ?: window?.decorView ?: return
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        target.windowToken?.let { imm?.hideSoftInputFromWindow(it, 0) }
        window?.let { WindowCompat.getInsetsController(it, it.decorView).hide(WindowInsetsCompat.Type.ime()) }
    }

    private fun updatePreImeBackRegistration(imeVisible: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (isDestroyed || isFinishing) {
            unregisterPreImeBackCallback()
            return
        }
        if (imeVisible) {
            if (!preImeBackCallbackRegistered) {
                val callback = preImeBackInvokedCallback
                    ?: OnBackInvokedCallback { onBackPressedDispatcher.onBackPressed() }
                        .also { preImeBackInvokedCallback = it }
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                    callback,
                )
                preImeBackCallbackRegistered = true
            }
        } else {
            unregisterPreImeBackCallback()
        }
    }

    private fun unregisterPreImeBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !preImeBackCallbackRegistered) return
        preImeBackInvokedCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        preImeBackCallbackRegistered = false
    }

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
            { chosen ->
                val expected = snapshot.getOrNull(chosen) ?: return@choose
                val manager = UserManagerImpl.getInstance()
                val currentUsers = manager.userList
                if (chosen !in currentUsers.indices || currentUsers[chosen].userId != expected.userId) return@choose
                val changed = chosen != manager.activeUserIndex
                if (changed) manager.setActiveUser(chosen)
                viewModel.selectAccount(chosen)
                if (changed) viewModel.preparePost()
            },
        )
    }

    private fun selectMiuixAccount(snapshot: UserManager.AccountState, index: Int) {
        if (!canUseMiuixPostAccountMenu() || snapshot !== UserManager.accountState.value ||
            index !in snapshot.users.indices || index == snapshot.activeIndex
        ) return
        UserManagerImpl.getInstance().setActiveUser(index)
        syncMiuixPostAccounts(UserManager.accountState.value)
    }

    private fun loginFromPost() {
        if (canUseMiuixPostAccountMenu()) ActivityUtils.startLoginActivity(this)
    }

    private fun canUseMiuixPostAccountMenu(): Boolean {
        val state = viewModel.uiState.value
        return lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && !isFinishing && !isDestroyed &&
            !state.isSending && !state.isUploading
    }

    private fun syncMiuixPostAccounts(snapshot: UserManager.AccountState) {
        if (snapshot !== UserManager.accountState.value) return
        val previous = miuixPostAccountState
        val state = viewModel.uiState.value
        val accounts = snapshot.users.toPostAccountItems()
        if (snapshot === previous && state.accounts == accounts && state.selectedAccountIndex == snapshot.activeIndex) return
        miuixPostAccountState = snapshot
        viewModel.updateAccounts(accounts, snapshot.activeIndex)
        val previousUid = state.accounts.getOrNull(state.selectedAccountIndex)?.userId
        // Re-prepare for a changed posting identity (including re-login), without reinitializing the draft.
        if (previousUid != snapshot.activeUser?.userId || previous?.activeUser?.cid != snapshot.activeUser?.cid) {
            viewModel.preparePost()
        }
    }

    private fun List<User>.toPostAccountItems(): List<PostAccountItem> =
        mapIndexed { index, user ->
            PostAccountItem(
                index = index,
                userId = user.userId,
                nickName = user.nickName.orEmpty(),
                avatarUrl = user.avatarUrl,
            )
        }

    private fun loadAccounts(): Pair<List<PostAccountItem>, Int> {
        val manager = UserManagerImpl.getInstance()
        val items = manager.userList.toPostAccountItems()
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

private class PreImeBackContainer(
    context: Context,
    private val onImeVisibilityChanged: (Boolean) -> Unit,
    private val onPreImeBack: () -> Unit,
) : FrameLayout(context) {

    private var imeVisible: Boolean = false

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val visible = WindowInsetsCompat.toWindowInsetsCompat(insets, this)
            .isVisible(WindowInsetsCompat.Type.ime())
        if (visible != imeVisible) {
            imeVisible = visible
            onImeVisibilityChanged(visible)
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && isImeCurrentlyVisible()) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0) keyDispatcherState?.startTracking(event, this)
                return true
            }
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled && event.isTracking) {
                onPreImeBack()
                return true
            }
        }
        return super.dispatchKeyEventPreIme(event)
    }

    private fun isImeCurrentlyVisible(): Boolean =
        imeVisible || ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true
}
