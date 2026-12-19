package gov.anzong.androidnga.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ImageZoomUiState(
    val urls: List<String>,
    val currentIndex: Int,
    val isLoading: Boolean = true,
    val isDownloading: Boolean = false,
    val showDownloadAllDialog: Boolean = false,
) {
    val currentUrl: String?
        get() = urls.getOrNull(currentIndex)

    val pageTitle: String
        get() = if (urls.isEmpty()) "" else "${currentIndex + 1} / ${urls.size}"
}

sealed interface ImageZoomEvent {
    data class Toast(val message: String) : ImageZoomEvent
    data class ShareImage(val file: File) : ImageZoomEvent
}

fun resolveInitialGalleryState(
    rawUrls: Array<String>?,
    currentUrl: String?,
): Pair<List<String>, Int> {
    val urls = rawUrls
        ?.filter { !it.isNullOrBlank() }
        ?.takeIf { it.isNotEmpty() }
        ?: listOfNotNull(currentUrl?.takeIf { it.isNotBlank() })
    val initialIndex = if (currentUrl != null) {
        urls.indexOf(currentUrl).coerceAtLeast(0)
    } else {
        0
    }
    return urls to initialIndex
}

class ImageZoomViewModel(
    urls: List<String>,
    initialIndex: Int,
    private val fileSavedPrefix: String = "文件已保存至",
    private val dataSource: ImageDownloadDataSource = ImageDownloadRepository(),
    private val workDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scopeOverride: CoroutineScope? = null,
) : ViewModel() {

    private val scope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private val clampedIndex = if (urls.isEmpty()) 0 else initialIndex.coerceIn(0, urls.lastIndex)

    private val _uiState = MutableStateFlow(
        ImageZoomUiState(
            urls = urls,
            currentIndex = clampedIndex,
            isLoading = urls.isNotEmpty(),
        ),
    )
    val uiState: StateFlow<ImageZoomUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ImageZoomEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ImageZoomEvent> = _events.asSharedFlow()

    private val downloadedFiles = HashMap<String, File>()

    fun onPageSelected(index: Int) {
        _uiState.update { state ->
            if (index !in state.urls.indices || index == state.currentIndex) state
            else state.copy(currentIndex = index)
        }
    }

    fun onImageSettled() {
        _uiState.update { state ->
            if (!state.isLoading) state else state.copy(isLoading = false)
        }
    }

    fun requestDownloadAll() {
        if (_uiState.value.urls.isEmpty()) return
        _uiState.update { it.copy(showDownloadAllDialog = true) }
    }

    fun dismissDownloadAll() {
        _uiState.update { it.copy(showDownloadAllDialog = false) }
    }

    fun confirmDownloadAll() {
        _uiState.update { it.copy(showDownloadAllDialog = false) }
        downloadUrls(_uiState.value.urls, shareAfterDownload = false)
    }

    fun downloadCurrent() {
        val url = _uiState.value.currentUrl ?: return
        downloadUrls(listOf(url), shareAfterDownload = false)
    }

    fun shareCurrent() {
        val url = _uiState.value.currentUrl ?: return
        val cached = downloadedFiles[url]
        if (cached != null && cached.exists()) {
            _events.tryEmit(ImageZoomEvent.ShareImage(cached))
            return
        }
        downloadUrls(listOf(url), shareAfterDownload = true)
    }

    private fun downloadUrls(urls: List<String>, shareAfterDownload: Boolean) {
        if (urls.isEmpty()) return
        if (_uiState.value.isDownloading) {
            _events.tryEmit(ImageZoomEvent.Toast(BUSY_MESSAGE))
            return
        }
        _uiState.update { it.copy(isDownloading = true) }
        scope.launch {
            try {
                val savedResults = withContext(workDispatcher) {
                    urls.mapIndexed { index, url -> dataSource.saveImage(url, index) }
                }
                savedResults.forEach { saved ->
                    downloadedFiles[saved.url] = saved.file
                }
                if (savedResults.size == 1) {
                    val only = savedResults[0]
                    _events.tryEmit(ImageZoomEvent.Toast(fileSavedPrefix + only.file.absolutePath))
                    if (shareAfterDownload) {
                        _events.tryEmit(ImageZoomEvent.ShareImage(only.file))
                    }
                } else if (savedResults.size > 1) {
                    _events.tryEmit(ImageZoomEvent.Toast(ALL_SAVED_MESSAGE))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _events.tryEmit(ImageZoomEvent.Toast(FAILED_MESSAGE))
            } finally {
                _uiState.update { it.copy(isDownloading = false) }
            }
        }
    }

    class Factory(
        private val urls: List<String>,
        private val initialIndex: Int,
        private val fileSavedPrefix: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(ImageZoomViewModel::class.java)) {
                "Unsupported ViewModel class: ${modelClass.name}"
            }
            return ImageZoomViewModel(
                urls = urls,
                initialIndex = initialIndex,
                fileSavedPrefix = fileSavedPrefix,
            ) as T
        }
    }

    companion object {
        const val BUSY_MESSAGE = "图片正在下载，防止风怒！！"
        const val ALL_SAVED_MESSAGE = "所有图片已保存"
        const val FAILED_MESSAGE = "下载失败"
    }
}
