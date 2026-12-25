package gov.anzong.androidnga.ui.post

import android.content.Context
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.param.PostParam

/** The Android menu test covers the click; here exercise the editor transition after it. */
class MiuixPostAccountWiringTest {
    @Test fun newPostKeepsEditsWhenPreparingTheNewAccount() = checkSwitch(TopicPostViewModel.ACTION_NEW)
    @Test fun replyKeepsEditsWhenPreparingTheNewAccount() = checkSwitch(PostParam.ACTION_REPLY)

    private fun checkSwitch(action: String) = runBlocking {
        var requests = 0
        val repository = object : TopicPostRepository {
            override suspend fun preparePost(param: PostParam): Result<PostParam> {
                requests++
                return Result.success(param)
            }
            override suspend fun submitPost(param: PostParam): Result<String> = error("Unexpected submission")
            override suspend fun uploadImage(context: Context, uri: Uri, param: PostParam): Result<PostAttachmentItem> =
                error("Unexpected upload")
        }
        val vm = TopicPostViewModel(repository, externalScope = this, ioDispatcher = Dispatchers.Unconfined)
        val accounts = listOf(PostAccountItem(0, "1", "甲"), PostAccountItem(1, "2", "乙"))
        val param = PostParam("15", null, null).apply { postAction = action; postFid = 7 }
        vm.initialize(param, accounts = accounts.take(1), selectedAccountIndex = 0, isMiuixStyle = true)
        // Wait for completion before replacing the account: preparePost cancels an older job.
        suspend fun awaitPrepared() = withTimeout(5_000) { vm.uiState.first { !it.isPreparing } }
        assertTrue(awaitPrepared().isPrepared)
        assertEquals(1, requests)
        val edited = TextFieldValue("编辑中的正文", TextRange(1, 3))
        vm.updateTitle("未发出的标题")
        vm.updateBody(edited)
        vm.updateAccounts(accounts, 1)
        vm.preparePost()
        val after = awaitPrepared()
        assertTrue(after.isPrepared)
        assertEquals(2, requests)
        assertEquals(action, after.action)
        assertEquals("2", after.accounts[after.selectedAccountIndex].userId)
        assertEquals("未发出的标题", after.title)
        assertEquals(edited, after.body)
    }
}
