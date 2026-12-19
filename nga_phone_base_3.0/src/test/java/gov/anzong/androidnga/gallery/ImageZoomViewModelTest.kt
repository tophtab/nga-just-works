package gov.anzong.androidnga.gallery

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ImageZoomViewModelTest {

    private class FakeImageDownloadDataSource(
        private val handler: suspend (url: String, index: Int) -> SavedImageResult,
    ) : ImageDownloadDataSource {
        val requests = mutableListOf<Pair<String, Int>>()

        override suspend fun saveImage(url: String, index: Int): SavedImageResult {
            requests.add(url to index)
            return handler(url, index)
        }
    }

    @Test
    fun resolveInitialGalleryState_handlesArraysFallbackAndMissingCurrent() {
        val (urls1, idx1) = resolveInitialGalleryState(
            rawUrls = arrayOf("https://a.test/1.jpg", "https://a.test/2.png"),
            currentUrl = "https://a.test/2.png",
        )
        assertEquals(listOf("https://a.test/1.jpg", "https://a.test/2.png"), urls1)
        assertEquals(1, idx1)

        val (urls2, idx2) = resolveInitialGalleryState(
            rawUrls = null,
            currentUrl = "https://a.test/only.jpg",
        )
        assertEquals(listOf("https://a.test/only.jpg"), urls2)
        assertEquals(0, idx2)

        val (urls3, idx3) = resolveInitialGalleryState(
            rawUrls = arrayOf("https://a.test/1.jpg"),
            currentUrl = "https://a.test/missing.jpg",
        )
        assertEquals(listOf("https://a.test/1.jpg"), urls3)
        assertEquals(0, idx3)

        val (urls4, idx4) = resolveInitialGalleryState(rawUrls = null, currentUrl = null)
        assertTrue(urls4.isEmpty())
        assertEquals(0, idx4)
    }

    @Test
    fun extractImageExtension_parsesExtensionsAndFallsBackSafely() {
        assertEquals(".png", extractImageExtension("https://img.nga.178.com/attachments/a.png"))
        assertEquals(".webp", extractImageExtension("https://img.nga.178.com/a.webp?size=large#frag"))
        assertEquals(".jpg", extractImageExtension("https://img.nga.178.com/no_extension"))
        assertEquals(".jpg", extractImageExtension("https://img.nga.178.com/a.toolongext"))
    }

    @Test
    fun pageNavigationAndSettling_updatesTitleAndLoadingState() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = ImageZoomViewModel(
                urls = listOf("u1", "u2", "u3"),
                initialIndex = 1,
                dataSource = FakeImageDownloadDataSource { u, _ -> SavedImageResult(u, File("/tmp/$u")) },
                workDispatcher = Dispatchers.Unconfined,
                scopeOverride = scope,
            )

            assertEquals("2 / 3", vm.uiState.value.pageTitle)
            assertTrue(vm.uiState.value.isLoading)

            vm.onImageSettled()
            assertFalse(vm.uiState.value.isLoading)

            vm.onPageSelected(2)
            assertEquals("3 / 3", vm.uiState.value.pageTitle)
            assertEquals("u3", vm.uiState.value.currentUrl)

            vm.onPageSelected(99)
            assertEquals(2, vm.uiState.value.currentIndex)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun shareCurrent_downloadsOnceAndReusesExistingCachedFile() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val tempFile = File.createTempFile("nga_zoom_test_", ".jpg").apply { deleteOnExit() }
        try {
            val source = FakeImageDownloadDataSource { url, _ -> SavedImageResult(url, tempFile) }
            val vm = ImageZoomViewModel(
                urls = listOf("https://img.test/a.jpg"),
                initialIndex = 0,
                fileSavedPrefix = "已保存：",
                dataSource = source,
                workDispatcher = Dispatchers.Unconfined,
                scopeOverride = scope,
            )
            val events = mutableListOf<ImageZoomEvent>()
            val collector = scope.launch { vm.events.collect { events.add(it) } }

            vm.shareCurrent()
            assertEquals(1, source.requests.size)
            assertEquals(
                listOf(
                    ImageZoomEvent.Toast("已保存：${tempFile.absolutePath}"),
                    ImageZoomEvent.ShareImage(tempFile),
                ),
                events,
            )

            events.clear()
            vm.shareCurrent()
            assertEquals(1, source.requests.size)
            assertEquals(listOf(ImageZoomEvent.ShareImage(tempFile)), events)
            collector.cancel()
        } finally {
            scope.cancel()
            tempFile.delete()
        }
    }

    @Test
    fun downloadAll_dialogConfirmDownloadsAllAndDismissSkips() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val source = FakeImageDownloadDataSource { url, idx -> SavedImageResult(url, File("/tmp/f$idx.jpg")) }
            val vm = ImageZoomViewModel(
                urls = listOf("u1", "u2"),
                initialIndex = 0,
                dataSource = source,
                workDispatcher = Dispatchers.Unconfined,
                scopeOverride = scope,
            )
            val events = mutableListOf<ImageZoomEvent>()
            val collector = scope.launch { vm.events.collect { events.add(it) } }

            vm.requestDownloadAll()
            assertTrue(vm.uiState.value.showDownloadAllDialog)
            vm.dismissDownloadAll()
            assertFalse(vm.uiState.value.showDownloadAllDialog)
            assertTrue(source.requests.isEmpty())

            vm.requestDownloadAll()
            vm.confirmDownloadAll()
            assertFalse(vm.uiState.value.showDownloadAllDialog)
            assertEquals(listOf("u1" to 0, "u2" to 1), source.requests)
            assertEquals(listOf(ImageZoomEvent.Toast(ImageZoomViewModel.ALL_SAVED_MESSAGE)), events)
            collector.cancel()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun concurrentDownload_rejectsWithBusyToastAndFailureResetsBusyFlag() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gate = CompletableDeferred<Unit>()
        try {
            val source = FakeImageDownloadDataSource { _, _ ->
                gate.await()
                error("disk full")
            }
            val vm = ImageZoomViewModel(
                urls = listOf("u1"),
                initialIndex = 0,
                dataSource = source,
                workDispatcher = Dispatchers.Unconfined,
                scopeOverride = scope,
            )
            val events = mutableListOf<ImageZoomEvent>()
            val collector = scope.launch { vm.events.collect { events.add(it) } }

            vm.downloadCurrent()
            assertTrue(vm.uiState.value.isDownloading)

            vm.downloadCurrent()
            assertEquals(listOf(ImageZoomEvent.Toast(ImageZoomViewModel.BUSY_MESSAGE)), events)

            gate.complete(Unit)
            assertFalse(vm.uiState.value.isDownloading)
            assertEquals(
                listOf(
                    ImageZoomEvent.Toast(ImageZoomViewModel.BUSY_MESSAGE),
                    ImageZoomEvent.Toast(ImageZoomViewModel.FAILED_MESSAGE),
                ),
                events,
            )
            collector.cancel()
        } finally {
            scope.cancel()
        }
    }
}
