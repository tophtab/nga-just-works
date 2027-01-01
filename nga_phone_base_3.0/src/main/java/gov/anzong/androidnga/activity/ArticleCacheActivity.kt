package gov.anzong.androidnga.activity

import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.ui.reader.ArticleReaderEvent
import gov.anzong.androidnga.ui.reader.ArticleReaderHostActions
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModel
import gov.anzong.androidnga.ui.reader.applyDisplayPrefs
import gov.anzong.androidnga.ui.reader.articleReaderComposeView
import gov.anzong.androidnga.ui.reader.readReaderDisplayPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.ui.fragment.dialog.AiSummaryDialog

/** Reads one validated cache entry; its tabs always carry actual stored page numbers. */
class ArticleCacheActivity : BaseActivity() {

    private var requestParam: ArticleListParam? = null
    private var entry: ArticleCacheEntry? = null
    private var readerViewModel: ArticleReaderViewModel? = null
    private var aiSummaryDialog: AiSummaryDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        requestParam = IntentCompat.getParcelableExtra(intent, ParamKey.KEY_PARAM, ArticleListParam::class.java)
        super.onCreate(savedInstanceState)
        val param = requestParam
        if (param == null || !param.loadCache || param.pid != 0 ||
            param.authorId != 0 || param.searchPost != 0
        ) {
            finish()
            return
        }
        val parsedEntry = try {
            ArticleCacheEntry.from(param).also { entry = it }
        } catch (_: IllegalArgumentException) {
            finish()
            return
        }
        if (!ownerMatches()) {
            finish()
            return
        }
        title = param.title
        lifecycleScope.launch {
            suspendRunCatching {
                withContext(Dispatchers.IO) {
                    ArticleCacheStore(filesDir).pages(parsedEntry, ArticleAccounts.currentOwner())
                }
            }.onSuccess { pages ->
                if (!isFinishing && !isDestroyed && ownerMatches()) {
                    if (pages.isEmpty()) failLoad() else initViews(pages)
                }
            }.onFailure {
                if (!isFinishing && !isDestroyed) failLoad()
            }
        }
    }

    private fun ownerMatches(): Boolean {
        val current = entry
        return current != null && (current.owner == null || current.owner == ArticleAccounts.currentOwner())
    }

    private fun failLoad() {
        ToastUtils.error("读取缓存失败！")
        finish()
    }

    private fun initViews(pages: List<Int>) {
        val param = requestParam ?: return
        val viewModel = ViewModelProvider(this)[ArticleReaderViewModel::class.java].also { readerViewModel = it }
        val prefs = readReaderDisplayPrefs(this)

        viewModel.initializeCached(
            param = param,
            pages = pages,
            initialTitle = param.title.orEmpty(),
            fontSizeSp = prefs.fontSizeSp,
            showImages = prefs.showImages,
            showAvatars = prefs.showAvatars,
            showSignatures = prefs.showSignatures,
            isMiuixStyle = isMiuixPage(),
            isDark = prefs.isDark,
            webViewTextZoom = prefs.webViewTextZoom,
            avatarSizePx = prefs.avatarSizePx,
            emoticonSizePx = prefs.emoticonSizePx,
        )
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) viewModel.onReaderResumed()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        is ArticleReaderEvent.ShowMessage -> ToastUtils.info(event.message)
                        else -> Unit
                    }
                }
            }
        }

        val callbacks = ArticleReaderHostActions.baseCallbacks(
            contextProvider = { this },
            fragmentManagerProvider = { supportFragmentManager },
            viewModel = viewModel,
            fallbackTitleProvider = { param.title.orEmpty() },
            currentTidProvider = { param.tid },
            onBack = { navigateBackFromReaderToolbar() },
            onAiSummaryFloor = { floor ->
                val title = viewModel.uiState.value.title.ifBlank { requestParam?.title.orEmpty() }
                aiSummaryDialog = ArticleReaderHostActions.openFloorAiSummary(this, floor, title, aiSummaryDialog) { !isFinishing && !isDestroyed }
            },
        )

        setContentView(
            articleReaderComposeView(
                context = this,
                activity = this,
                stateFlow = viewModel.uiState,
                authorLocationsFlow = viewModel.authorLocations,
                currentUserIdProvider = { UserManagerImpl.getInstance().activeUser?.userId },
                callbacks = callbacks,
            ),
        )
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    override fun onResume() {
        super.onResume()
        if (entry != null && !ownerMatches()) {
            finish()
            return
        }
        readerViewModel?.let { vm ->
            vm.onReaderResumed()
            vm.applyDisplayPrefs(readReaderDisplayPrefs(this))
        }
    }

    override fun onPause() {
        readerViewModel?.onReaderPaused()
        aiSummaryDialog?.dismiss()
        aiSummaryDialog = null
        super.onPause()
    }

    override fun onDestroy() {
        aiSummaryDialog?.dismiss()
        aiSummaryDialog = null
        super.onDestroy()
    }
}
