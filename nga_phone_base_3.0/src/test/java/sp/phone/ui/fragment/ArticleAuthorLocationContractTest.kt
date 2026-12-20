package sp.phone.ui.fragment

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Compose reader generation fencing and author-location account-invalidation contracts. */
class ArticleAuthorLocationContractTest {

    private val root = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) {
        it.parentFile
    }.first { File(it, "nga_phone_base_3.0").isDirectory }

    private fun source(path: String) = File(root, "nga_phone_base_3.0/src/main/$path").readText()

    @Test
    fun staleReaderDataCannotBeRetainedRenderedOrUsedForAuthorRequests() {
        val viewModel = source("java/gov/anzong/androidnga/ui/reader/ArticleReaderViewModel.kt")
        assertTrue(viewModel.contains("val nextGeneration = ++generation"))
        assertTrue(viewModel.contains("snapshot.readerGeneration = nextGeneration"))
        assertTrue(viewModel.contains("cancelAllPageJobs()"))
        assertTrue(viewModel.contains("if (expectedGeneration != generation) return@launch"))

        val cacheActivity = source("java/gov/anzong/androidnga/activity/ArticleCacheActivity.kt")
        assertTrue(cacheActivity.contains("ownerMatches()"))
        assertTrue(cacheActivity.contains("ArticleAccounts.currentOwner()"))
    }

    @Test
    fun accountSignalsInvalidateBeforeDeferredCaptureAndUseSettledListIndex() {
        val service = source("java/sp/phone/profile/AuthorLocationService.kt")
        assertTrue(service.contains("observeAccountChanges("))
        assertTrue(service.contains("onActiveIndexChanged"))
        assertTrue(service.contains("onUserListChanged"))
        assertFalse(service.contains("observeForever"))
        val signal = service.substringAfter("private fun invalidateAccountSignal()")
            .substringBefore("private fun captureSession()")
        assertTrue(signal.indexOf("repository.invalidateSession()") < signal.indexOf("main.post"))
        val capture = service.substringAfter("private fun captureSession()")
            .substringBefore("private fun whenSessionSettled")
        assertTrue(capture.contains("AccountUserManager.getUserList()"))
        assertTrue(capture.contains("AccountUserManager.getActiveIndex()"))
        assertTrue(capture.contains("val user = users[index]"))
        assertTrue(capture.contains("user.cid"))
        assertFalse(capture.contains("getActiveUser("))
        assertTrue(service.contains("page.controller.isCurrent(delivery)"))
        assertTrue(service.contains("service.whenSessionSettled("))
    }
}
