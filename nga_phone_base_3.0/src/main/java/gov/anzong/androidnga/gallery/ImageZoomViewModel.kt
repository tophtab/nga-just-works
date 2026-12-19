package gov.anzong.androidnga.gallery

import androidx.lifecycle.ViewModel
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

data class ImageZoomUiState(
    val urls: List<String>,
    val currentIndex: Int,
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
    data class ShareImage(val uri: String, val mimeType: String) : ImageZoomEvent
}

fun resolveInitialGalleryState(
    rawUrls: Array<String>?,
    currentUrl: String?,
): Pair<List<String>, Int> {
    val urls = rawUrls
        ?.filter { it.isNotBlank() }
        ?.takeIf { it.isNotEmpty() }
        ?: listOfNotNull(currentUrl?.takeIf { it.isNotBlank() })
    val initialIndex = currentUrl?.let { urls.indexOf(it).coerceAtLeast(0) } ?: 0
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

    private val _uiState = MutableStateFlow(ImageZoomUiState(urls = urls, currentIndex = clampedIndex))
    val uiState: StateFlow<ImageZoomUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ImageZoomEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ImageZoomEvent> = _events.asSharedFlow()

    private val downloadedImages = HashMap<String, SavedImageResult>()

    fun onPageSelected(index: Int) {
        _uiState.update { state ->
            if (index !in state.urls.indices || index == state.currentIndex) state
            else state.copy(currentIndex = index)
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
        val cached = downloadedImages[url]
        if (cached != null) {
            _events.tryEmit(ImageZoomEvent.ShareImage(cached.shareUri, cached.mimeType))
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
                    buildList {
                        urls.forEachIndexed { index, url ->
                            try {
                                add(dataSource.saveImage(url, index))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // Continue remaining items in batch; reported below.
                            }
                        }
                    }
                }
                savedResults.forEach { downloadedImages[it.url] = it }
                when {
                    savedResults.isEmpty() -> _events.tryEmit(ImageZoomEvent.Toast(FAILED_MESSAGE))
                    urls.size == 1 -> {
                        val only = savedResults[0]
                        _events.tryEmit(ImageZoomEvent.Toast(fileSavedPrefix + only.displayPath))
                        if (shareAfterDownload) {
                            _events.tryEmit(ImageZoomEvent.ShareImage(only.shareUri, only.mimeType))
                        }
                    }
                    savedResults.size == urls.size -> _events.tryEmit(ImageZoomEvent.Toast(ALL_SAVED_MESSAGE))
                    else -> _events.tryEmit(ImageZoomEvent.Toast("已保存 ${savedResults.size}/${urls.size} 张图片"))
                }
            } finally {
                _uiState.update { it.copy(isDownloading = false) }
            }
        }
    }

    companion object {
        const val BUSY_MESSAGE = "图片正在下载，防止风怒！！"
        const val ALL_SAVED_MESSAGE = "所有图片已保存"
        const val FAILED_MESSAGE = "下载失败"
    }
}
