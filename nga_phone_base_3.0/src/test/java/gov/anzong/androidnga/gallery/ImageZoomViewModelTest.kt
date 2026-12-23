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

class ImageZoomViewModelTest {

    private class FakeSource(
        private val handler: suspend (url: String, index: Int) -> SavedImageResult,
    ) : ImageDownloadDataSource {
        val requests = mutableListOf<Pair<String, Int>>()
        override suspend fun saveImage(url: String, index: Int): SavedImageResult {
            requests.add(url to index)
            return handler(url, index)
        }
    }

    private fun withVm(
        urls: List<String>,
        initialIndex: Int = 0,
        source: ImageDownloadDataSource = FakeSource { u, i -> SavedImageResult(u, "Pictures/$i.jpg", "content://img/$i", "image/jpeg") },
        block: (ImageZoomViewModel, MutableList<ImageZoomEvent>) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val events = mutableListOf<ImageZoomEvent>()
        try {
            val vm = ImageZoomViewModel(urls, initialIndex, "已保存：", source, Dispatchers.Unconfined, scope)
            val collector = scope.launch { vm.events.collect(events::add) }
            try {
                block(vm, events)
            } finally {
                collector.cancel()
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun resolveInitialStateAndExtension_coverFallbacks() {
        assertEquals(listOf("https://a/1.jpg", "https://a/2.png") to 1,
            resolveInitialGalleryState(arrayOf("https://a/1.jpg", "https://a/2.png"), "https://a/2.png"))
        assertEquals(listOf("https://a/only.jpg") to 0, resolveInitialGalleryState(null, "https://a/only.jpg"))
        assertEquals(listOf("https://a/1.jpg") to 0, resolveInitialGalleryState(arrayOf("https://a/1.jpg"), "https://a/missing"))
        assertEquals(emptyList<String>() to 0, resolveInitialGalleryState(null, null))

        assertEquals(".png", extractImageExtension("https://img.nga.178.com/a.png"))
        assertEquals(".webp", extractImageExtension("https://img.nga.178.com/a.webp?s=1#f"))
        assertEquals(".jpg", extractImageExtension("https://img.nga.178.com/no_ext"))
        assertEquals(".jpg", extractImageExtension("https://img.nga.178.com/a.toolongext"))
    }

    @Test
    fun pageNavigation_updatesTitleAndIgnoresOutOfBounds() {
        withVm(listOf("u1", "u2", "u3"), initialIndex = 1) { vm, _ ->
            assertEquals("2 / 3", vm.uiState.value.pageTitle)
            vm.onPageSelected(2)
            assertEquals("3 / 3", vm.uiState.value.pageTitle)
            assertEquals("u3", vm.uiState.value.currentUrl)
            vm.onPageSelected(99)
            assertEquals(2, vm.uiState.value.currentIndex)
        }
    }

    @Test
    fun shareCurrent_downloadsOnceAndReusesSavedResult() {
        val source = FakeSource { url, _ -> SavedImageResult(url, "Pictures/a.png", "content://img/a", "image/png") }
        withVm(listOf("https://img.test/a.png"), source = source) { vm, events ->
            vm.shareCurrent()
            assertEquals(1, source.requests.size)
            assertEquals(
                listOf(ImageZoomEvent.Toast("已保存：Pictures/a.png"), ImageZoomEvent.ShareImage("content://img/a", "image/png")),
                events,
            )

            events.clear()
            vm.shareCurrent()
            assertEquals(1, source.requests.size)
            assertEquals(listOf(ImageZoomEvent.ShareImage("content://img/a", "image/png")), events)
        }
    }

    @Test
    fun downloadAll_handlesSuccessPartialFailureAndBusyGuard() {
        val partialSource = FakeSource { url, idx ->
            if (idx == 1) error("timeout") else SavedImageResult(url, "Pictures/$idx.jpg", "content://img/$idx", "image/jpeg")
        }
        withVm(listOf("u1", "u2", "u3"), source = partialSource) { vm, events ->
            vm.requestDownloadAll()
            vm.dismissDownloadAll()
            assertTrue(partialSource.requests.isEmpty())

            vm.requestDownloadAll()
            vm.confirmDownloadAll()
            assertEquals(listOf("u1" to 0, "u2" to 1, "u3" to 2), partialSource.requests)
            assertEquals(listOf(ImageZoomEvent.Toast("已保存 2/3 张图片")), events)
        }

        val gate = CompletableDeferred<Unit>()
        val failingSource = FakeSource { _, _ -> gate.await(); error("disk full") }
        withVm(listOf("u1"), source = failingSource) { vm, events ->
            vm.downloadCurrent()
            assertTrue(vm.uiState.value.isDownloading)
            vm.downloadCurrent()
            gate.complete(Unit)
            assertFalse(vm.uiState.value.isDownloading)
            assertEquals(
                listOf(ImageZoomEvent.Toast(ImageZoomViewModel.BUSY_MESSAGE), ImageZoomEvent.Toast(ImageZoomViewModel.FAILED_MESSAGE)),
                events,
            )
        }
    }
}
