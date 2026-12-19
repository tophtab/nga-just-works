package gov.anzong.androidnga.gallery

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ShareUtils
import gov.anzong.androidnga.base.util.ToastUtils
import kotlinx.coroutines.launch

/**
 * Full-screen image gallery with pinch zoom ([ImageZoomPager]), save, share, and batch download.
 */
class ImageZoomActivity : BaseComposeActivity() {

    override val useMaterial3Classic: Boolean
        get() = true

    override val useMiuixLargeTitle: Boolean
        get() = false

    private var pageTitleState by mutableStateOf("")

    private val viewModel: ImageZoomViewModel by lazy {
        val (urls, startIndex) = resolveInitialGalleryState(
            rawUrls = intent.getStringArrayExtra(KEY_GALLERY_URLS),
            currentUrl = intent.getStringExtra(KEY_GALLERY_CUR_URL),
        )
        ViewModelProvider(
            this,
            ImageZoomViewModel.Factory(
                urls = urls,
                initialIndex = startIndex,
                fileSavedPrefix = getString(R.string.file_saved),
            ),
        )[ImageZoomViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageTitleState = viewModel.uiState.value.pageTitle

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        pageTitleState = state.pageTitle
                    }
                }
                launch {
                    viewModel.events.collect { event ->
                        when (event) {
                            is ImageZoomEvent.Toast -> ToastUtils.show(event.message)
                            is ImageZoomEvent.ShareImage -> ShareUtils.shareImage(this@ImageZoomActivity, event.file)
                        }
                    }
                }
            }
        }
    }

    override fun getTopAppBarData(): TopAppBarData {
        return TopAppBarData(title = pageTitleState).apply {
            optionMenuData = getOptionMenuData()
            navigationIconAction = { onBackPressedDispatcher.onBackPressed() }
        }
    }

    override fun getOptionMenuData(): List<OptionMenuData> {
        return listOf(
            OptionMenuData(
                title = "下载保存",
                icon = R.drawable.btn_ic_save,
                type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
                action = viewModel::downloadCurrent,
            ),
            OptionMenuData(
                title = getString(R.string.share),
                icon = R.drawable.btn_ic_share,
                type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
                action = viewModel::shareCurrent,
            ),
            OptionMenuData(
                title = getString(R.string.menu_download_all),
                icon = R.drawable.ic_file_download,
                type = OptionMenuData.OPTION_MENU_TYPE_HIDDEN,
                action = viewModel::requestDownloadAll,
            ),
        )
    }

    @Composable
    override fun ContentView() {
        val uiState by viewModel.uiState.collectAsState()
        val startIndex = remember { uiState.currentIndex }
        ImageZoomScreen(
            uiState = uiState,
            initialIndex = startIndex,
            onPageSelected = viewModel::onPageSelected,
            onImageSettled = viewModel::onImageSettled,
            onConfirmDownloadAll = viewModel::confirmDownloadAll,
            onDismissDownloadAll = viewModel::dismissDownloadAll,
        )
    }

    @Composable
    override fun MiuixContentView(page: MiuixPageContent) {
        val uiState by viewModel.uiState.collectAsState()
        val startIndex = remember { uiState.currentIndex }
        MiuixImageZoomScreen(
            page = page,
            uiState = uiState,
            initialIndex = startIndex,
            onPageSelected = viewModel::onPageSelected,
            onImageSettled = viewModel::onImageSettled,
            onConfirmDownloadAll = viewModel::confirmDownloadAll,
            onDismissDownloadAll = viewModel::dismissDownloadAll,
        )
    }

    companion object {
        const val KEY_GALLERY_URLS = "keyGalleryUrl"
        const val KEY_GALLERY_RECT = "keyGalleryRect"
        const val KEY_GALLERY_CUR_URL = "keyGalleryCurUrl"
    }
}
