package gov.anzong.androidnga.gallery

import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.classic.ClassicColors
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

    override val useMiuixLargeTitle: Boolean
        get() = false

    override val enableClassicSwipeBack: Boolean
        get() = false

    override fun classicContainerColor(colors: ClassicColors): Color = colors.windowBackground

    private val viewModel: ImageZoomViewModel by lazy {
        val (urls, startIndex) = resolveInitialGalleryState(
            rawUrls = intent.getStringArrayExtra(KEY_GALLERY_URLS),
            currentUrl = intent.getStringExtra(KEY_GALLERY_CUR_URL),
        )
        ViewModelProvider(
            this,
            viewModelFactory {
                initializer {
                    ImageZoomViewModel(
                        urls = urls,
                        initialIndex = startIndex,
                        fileSavedPrefix = getString(R.string.file_saved),
                    )
                }
            },
        )[ImageZoomViewModel::class.java]
    }

    private val toolbarState by lazy { mutableStateOf(viewModel.uiState.value) }
    private var showControls by mutableStateOf(true)
    private val showSaveProgress get() = isMiuixStyle && toolbarState.value.isDownloading

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (viewModel.uiState.value.urls.isEmpty()) {
            finish()
            return
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { toolbarState.value = it }
                }
                launch {
                    viewModel.events.collect { event ->
                        when (event) {
                            is ImageZoomEvent.Toast -> ToastUtils.show(event.message)
                            is ImageZoomEvent.ShareImage -> ShareUtils.shareImageUri(
                                this@ImageZoomActivity,
                                Uri.parse(event.uri),
                                event.mimeType,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun getTopAppBarData(): TopAppBarData =
        TopAppBarData(
            title = toolbarState.value.pageTitle,
            visible = showControls,
            leadingProgressLabel = if (showSaveProgress) getString(R.string.gallery_saving) else null,
        ).apply {
            optionMenuData = getOptionMenuData()
            navigationIconAction = { onBackPressedDispatcher.onBackPressed() }
        }

    override fun getOptionMenuData(): List<OptionMenuData> = buildList {
        if (!showSaveProgress) {
            add(
                OptionMenuData(
                    title = "下载保存",
                    icon = R.drawable.btn_ic_save,
                    type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
                    action = viewModel::downloadCurrent,
                ),
            )
        }
        add(
            OptionMenuData(
                title = getString(R.string.share),
                icon = R.drawable.btn_ic_share,
                type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
                action = viewModel::shareCurrent,
            ),
        )
        if (viewModel.uiState.value.urls.size > 1) {
            add(
                OptionMenuData(
                    title = getString(R.string.menu_download_all),
                    icon = R.drawable.ic_file_download,
                    type = OptionMenuData.OPTION_MENU_TYPE_HIDDEN,
                    action = viewModel::requestDownloadAll,
                ),
            )
        }
    }

    @Composable
    override fun ContentView() {
        val uiState by viewModel.uiState.collectAsState()
        val startIndex = remember { uiState.currentIndex }
        ImageZoomScreen(
            uiState = uiState,
            initialIndex = startIndex,
            onPageSelected = viewModel::onPageSelected,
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
            onToggleControls = { showControls = !showControls },
            uiState = uiState,
            initialIndex = startIndex,
            onPageSelected = viewModel::onPageSelected,
            onConfirmDownloadAll = viewModel::confirmDownloadAll,
            onDismissDownloadAll = viewModel::dismissDownloadAll,
        )
    }

    companion object {
        const val KEY_GALLERY_URLS = "keyGalleryUrl"
        const val KEY_GALLERY_CUR_URL = "keyGalleryCurUrl"
    }
}
