package gov.anzong.androidnga.ui.post

import android.content.Context
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.param.PostParam

class TopicPostViewModelTest {

    private suspend fun drain() {
        repeat(16) { yield() }
    }

    private fun runVmTest(block: suspend CoroutineScope.(CoroutineScope) -> Unit) = runBlocking {
        val vmScope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            block(vmScope)
        } finally {
            vmScope.cancel()
        }
    }

    private fun createParam(
        action: String? = "new",
        fid: Int = 7,
        tid: String? = null,
        pid: String? = null,
        subject: String? = null,
        content: String? = null,
    ): PostParam = PostParam(tid, subject, content).apply {
        postAction = action
        postFid = fid
        postPid = pid
    }

    @Test
    fun initializeSetsInitialStateInvokesPreparePostAndIsIdempotent() = runVmTest { vmScope ->
        var prepareCount = 0
        val repo = FakeTopicPostRepository(
            onPrepare = { param ->
                prepareCount++
                param.authCode = "auth_token_$prepareCount"
                Result.success(param)
            },
        )
        val vm = TopicPostViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val accounts = listOf(
            PostAccountItem(index = 0, userId = "1001", nickName = "主号"),
            PostAccountItem(index = 1, userId = "1002", nickName = "小号"),
        )
        val param = createParam(action = "new", fid = 7)

        vm.initialize(
            param = param,
            initialTitle = "初始标题",
            initialBody = "初始正文",
            accounts = accounts,
            selectedAccountIndex = 1,
            isMiuixStyle = true,
        )
        drain()

        val state = vm.uiState.value
        assertEquals("new", state.action)
        assertEquals("初始标题", state.title)
        assertEquals("初始正文", state.body.text)
        assertEquals(TextRange("初始正文".length), state.body.selection)
        assertEquals(accounts, state.accounts)
        assertEquals(1, state.selectedAccountIndex)
        assertTrue(state.showTitleField)
        assertTrue(state.isMiuixStyle)
        assertTrue(state.isPrepared)
        assertFalse(state.isPreparing)
        assertEquals("auth_token_1", state.param.authCode)
        assertEquals(1, prepareCount)

        // Calling initialize again with the same param is idempotent when force = false.
        vm.updateTitle("用户已修改标题")
        vm.initialize(
            param = createParam(action = "new", fid = 7),
            initialTitle = "不应覆盖",
            initialBody = "不应覆盖",
        )
        drain()

        assertEquals("用户已修改标题", vm.uiState.value.title)
        assertEquals(1, prepareCount)

        // force = true re-initializes and re-prepares.
        vm.initialize(
            param = createParam(action = PostParam.ACTION_REPLY, fid = 7, tid = "12345"),
            initialBody = "[quote]hi[/quote]",
            isMiuixStyle = true,
            force = true,
        )
        drain()

        assertEquals(PostParam.ACTION_REPLY, vm.uiState.value.action)
        assertFalse(vm.uiState.value.showTitleField)
        assertEquals("[quote]hi[/quote]", vm.uiState.value.body.text)
        assertEquals(2, prepareCount)
    }

    @Test
    fun wrapSelectionAndInsertSnippetUpdateBodyAndCursorAccurately() = runVmTest { vmScope ->
        val vm = TopicPostViewModel(
            repository = FakeTopicPostRepository(),
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
        )

        // Collapsed cursor: wrapSelection inserts tags and places cursor between them.
        vm.updateBody(TextFieldValue(text = "hello ", selection = TextRange(6)))
        vm.wrapSelection("[b]", "[/b]")
        assertEquals("hello [b][/b]", vm.uiState.value.body.text)
        assertEquals(TextRange(9), vm.uiState.value.body.selection)

        // insertSnippet at cursor between tags.
        vm.insertSnippet("NGA")
        assertEquals("hello [b]NGA[/b]", vm.uiState.value.body.text)
        assertEquals(TextRange(12), vm.uiState.value.body.selection)

        // Non-empty selection: wrapSelection wraps selection and keeps selected text highlighted inside.
        vm.updateBody(TextFieldValue(text = "hello world!", selection = TextRange(6, 11)))
        vm.wrapSelection("[i]", "[/i]")
        assertEquals("hello [i]world[/i]!", vm.uiState.value.body.text)
        assertEquals(TextRange(9, 14), vm.uiState.value.body.selection)

        // Reversed selection + insertSnippet replaces selected range and places cursor after snippet.
        vm.updateBody(TextFieldValue(text = "abc def ghi", selection = TextRange(7, 4)))
        vm.insertSnippet("[s:ac:赞同]")
        assertEquals("abc [s:ac:赞同] ghi", vm.uiState.value.body.text)
        assertEquals(TextRange(4 + "[s:ac:赞同]".length), vm.uiState.value.body.selection)

        // transformBody applies custom transformation atomically.
        vm.transformBody { current ->
            TextFieldValue(
                text = current.text.uppercase(),
                selection = TextRange(current.text.length),
            )
        }
        assertEquals("ABC [S:AC:赞同] GHI", vm.uiState.value.body.text)
    }

    @Test
    fun submitPostRejectsEmptyBodyAndEmptyTitleForNewPost() = runVmTest { vmScope ->
        var submitCount = 0
        val repo = FakeTopicPostRepository(
            onSubmit = {
                submitCount++
                Result.success("发贴完毕")
            },
        )
        val vm = TopicPostViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val events = mutableListOf<TopicPostEvent>()
        val collector = vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            vm.events.collect { events.add(it) }
        }

        // New post: blank title rejected.
        vm.initialize(createParam(action = "new", fid = 7))
        drain()
        vm.submitPost(commitTitle = "   ", commitBody = "正文内容")
        drain()

        assertEquals(0, submitCount)
        assertEquals(1, events.size)
        val titleError = events[0] as TopicPostEvent.ShowMessage
        assertTrue(titleError.isError)

        // New post: non-blank title with blank body rejected.
        vm.submitPost(commitTitle = "合法标题", commitBody = " \n\t ")
        drain()

        assertEquals(0, submitCount)
        assertEquals(2, events.size)
        val bodyError = events[1] as TopicPostEvent.ShowMessage
        assertTrue(bodyError.isError)

        // Reply post: empty title is allowed, blank body is still rejected.
        vm.initialize(createParam(action = PostParam.ACTION_REPLY, fid = 7, tid = "12345"), force = true)
        drain()
        vm.submitPost(commitTitle = "", commitBody = "")
        drain()

        assertEquals(0, submitCount)
        assertEquals(3, events.size)
        assertTrue((events[2] as TopicPostEvent.ShowMessage).isError)

        // Reply post: empty title + valid body succeeds.
        vm.submitPost(commitTitle = "", commitBody = "回复正文")
        drain()

        assertEquals(1, submitCount)
        assertTrue(events.last() is TopicPostEvent.PostSucceeded)
        collector.cancel()
    }

    @Test
    fun submitPostEmitsReplyRefreshTidOnlyForReplyWithPositiveNumericTid() = runVmTest { vmScope ->
        var capturedParam: PostParam? = null
        val repo = FakeTopicPostRepository(
            onSubmit = { param ->
                capturedParam = param
                Result.success("发贴完毕")
            },
        )
        val vm = TopicPostViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val events = mutableListOf<TopicPostEvent>()
        val collector = vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            vm.events.collect { events.add(it) }
        }

        // 1. action = "reply" with positive numeric tid -> replyRefreshTid = 12345.
        vm.initialize(createParam(action = PostParam.ACTION_REPLY, fid = 7, tid = "12345"), force = true)
        drain()
        vm.setAnonymous(true)
        vm.submitPost(commitTitle = "", commitBody = "回复内容")
        drain()

        val replyEvent = events.removeAt(events.lastIndex) as TopicPostEvent.PostSucceeded
        assertEquals("发贴完毕", replyEvent.message)
        assertEquals(12345, replyEvent.replyRefreshTid)
        assertEquals("回复内容", capturedParam?.postContent)
        assertTrue(capturedParam.toString().contains("&anony=1"))

        // 2. action = "new" with tid -> replyRefreshTid = null.
        vm.initialize(createParam(action = "new", fid = 7, tid = "12345"), force = true)
        drain()
        vm.submitPost(commitTitle = "新帖标题", commitBody = "新帖正文")
        drain()
        assertNull((events.removeAt(events.lastIndex) as TopicPostEvent.PostSucceeded).replyRefreshTid)

        // 3. action = "modify" with tid -> replyRefreshTid = null.
        vm.initialize(createParam(action = "modify", fid = 7, tid = "12345", pid = "99"), force = true)
        drain()
        vm.submitPost(commitTitle = "编辑标题", commitBody = "编辑正文")
        drain()
        assertNull((events.removeAt(events.lastIndex) as TopicPostEvent.PostSucceeded).replyRefreshTid)

        // 4. action = "quote" with tid -> replyRefreshTid = null.
        vm.initialize(createParam(action = "quote", fid = 7, tid = "12345", pid = "99"), force = true)
        drain()
        vm.submitPost(commitTitle = "", commitBody = "[quote]old[/quote]new")
        drain()
        assertNull((events.removeAt(events.lastIndex) as TopicPostEvent.PostSucceeded).replyRefreshTid)

        // 5. action = "reply" with invalid / non-positive tids -> replyRefreshTid = null.
        for (invalidTid in listOf("0", "-10", "abc", "", null)) {
            vm.initialize(
                createParam(action = PostParam.ACTION_REPLY, fid = 7, tid = invalidTid),
                force = true,
            )
            drain()
            vm.submitPost(commitTitle = "", commitBody = "测试内容")
            drain()
            val event = events.removeAt(events.lastIndex) as TopicPostEvent.PostSucceeded
            assertNull("Expected null replyRefreshTid for tid=$invalidTid", event.replyRefreshTid)
        }

        collector.cancel()
    }

    @Test
    fun submitPostFailureClearsIsSendingAndEmitsErrorMessage() = runVmTest { vmScope ->
        val pendingSubmit = CompletableDeferred<Result<String>>()
        val repo = FakeTopicPostRepository(
            onSubmit = { pendingSubmit.await() },
        )
        val vm = TopicPostViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val events = mutableListOf<TopicPostEvent>()
        val collector = vmScope.launch(start = CoroutineStart.UNDISPATCHED) {
            vm.events.collect { events.add(it) }
        }

        vm.initialize(createParam(action = PostParam.ACTION_REPLY, fid = 7, tid = "12345"))
        drain()

        vm.submitPost(commitTitle = "", commitBody = "测试发帖失败")
        assertTrue(vm.uiState.value.isSending)

        // Second submission while in-flight is rejected without crashing.
        vm.submitPost(commitTitle = "", commitBody = "重复提交")
        drain()
        assertEquals(1, events.size)
        assertTrue((events[0] as TopicPostEvent.ShowMessage).isError)

        pendingSubmit.complete(Result.failure(IllegalStateException("发帖间隔过短")))
        drain()

        assertFalse(vm.uiState.value.isSending)
        assertEquals("发帖间隔过短", vm.uiState.value.statusMessage)
        val failureEvent = events.last() as TopicPostEvent.ShowMessage
        assertEquals("发帖间隔过短", failureEvent.message)
        assertTrue(failureEvent.isError)
        collector.cancel()
    }

    @Test
    fun panelPreviewFlagsAndAccountSelectionUpdateStateCleanly() = runVmTest { vmScope ->
        val vm = TopicPostViewModel(
            repository = FakeTopicPostRepository(),
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val accounts = listOf(
            PostAccountItem(index = 0, userId = "1", nickName = "A"),
            PostAccountItem(index = 1, userId = "2", nickName = "B"),
        )
        vm.initialize(
            param = createParam(action = "new", fid = 7),
            accounts = accounts,
            selectedAccountIndex = 0,
        )
        drain()

        // Default is visual mode; non-format panels keep visual mode active.
        assertEquals(PostEditorPanel.None, vm.uiState.value.activePanel)
        assertTrue(vm.uiState.value.isWysiwyg)
        vm.togglePanel(PostEditorPanel.Emoticon)
        assertEquals(PostEditorPanel.Emoticon, vm.uiState.value.activePanel)
        assertTrue(vm.uiState.value.isWysiwyg)
        vm.togglePanel(PostEditorPanel.Category)
        assertEquals(PostEditorPanel.Category, vm.uiState.value.activePanel)
        assertTrue(vm.uiState.value.isWysiwyg)

        // Clicking Format switches to non-visual mode and persists across panel close/switch until next entry.
        vm.togglePanel(PostEditorPanel.Format)
        assertEquals(PostEditorPanel.Format, vm.uiState.value.activePanel)
        assertFalse(vm.uiState.value.isWysiwyg)
        vm.togglePanel(PostEditorPanel.Format)
        assertEquals(PostEditorPanel.None, vm.uiState.value.activePanel)
        assertFalse(vm.uiState.value.isWysiwyg)

        vm.togglePanel(PostEditorPanel.Attachment)
        assertEquals(PostEditorPanel.Attachment, vm.uiState.value.activePanel)
        vm.closePanel()
        assertEquals(PostEditorPanel.None, vm.uiState.value.activePanel)
        assertFalse(vm.uiState.value.isWysiwyg)

        // Re-entering a post/reply resets back to default visual mode.
        vm.initialize(
            param = createParam(action = PostParam.ACTION_REPLY, fid = 7, tid = "999"),
            accounts = accounts,
            selectedAccountIndex = 0,
        )
        drain()
        assertTrue(vm.uiState.value.isWysiwyg)

        // setAnonymous.
        vm.setAnonymous(true)
        assertTrue(vm.uiState.value.isAnonymous)
        vm.setAnonymous(false)
        assertFalse(vm.uiState.value.isAnonymous)

        // selectAccount updates valid index and ignores out-of-range indices.
        vm.selectAccount(1)
        assertEquals(1, vm.uiState.value.selectedAccountIndex)
        vm.selectAccount(-1)
        assertEquals(1, vm.uiState.value.selectedAccountIndex)
        vm.selectAccount(99)
        assertEquals(1, vm.uiState.value.selectedAccountIndex)
    }

    @Test
    fun categoryIsATitlePrefixAndPreservesTheDraftAndBoard() = runVmTest { vmScope ->
        val handle = SavedStateHandle()
        fun editor() = TopicPostViewModel(FakeTopicPostRepository(), vmScope, Dispatchers.Unconfined, handle)
        val param = createParam(fid = 7).apply { stid = "42" }
        val vm = editor()
        vm.initialize(param, initialTitle = "原标题", isMiuixStyle = true)
        drain()
        val body = TextFieldValue("保留选区", TextRange(3, 1))
        vm.updateBody(body)
        vm.setAnonymous(true)
        vm.togglePanel(PostEditorPanel.Category)
        vm.prependTitle("[讨论]")
        assertEquals(PostEditorPanel.Category, vm.uiState.value.activePanel)
        assertEquals(7, vm.uiState.value.param.postFid)
        assertEquals("42", vm.uiState.value.param.stid)

        val restored = editor()
        restored.initialize(param, isMiuixStyle = true)
        drain()
        assertEquals("[讨论]原标题", restored.uiState.value.title)
        assertEquals(body, restored.uiState.value.body)
        assertTrue(restored.uiState.value.isAnonymous)
    }

    @Test
    fun savedStateHandleRestoresDraftAcrossRecreation() = runVmTest { vmScope ->
        val handle = SavedStateHandle()
        val param = createParam(action = "new", fid = 7)
        val first = TopicPostViewModel(FakeTopicPostRepository(), vmScope, Dispatchers.Unconfined, handle)
        first.initialize(param, initialTitle = "旧标题", initialBody = "旧正文")
        drain()
        first.updateTitle("草稿标题")
        first.updateBody(TextFieldValue("草稿正文", TextRange(2, 4)))
        first.setAnonymous(true)
        first.togglePanel(PostEditorPanel.Format)

        val recreated = TopicPostViewModel(FakeTopicPostRepository(), vmScope, Dispatchers.Unconfined, handle)
        recreated.initialize(param, initialTitle = "旧标题", initialBody = "旧正文")
        drain()

        assertEquals("草稿标题", recreated.uiState.value.title)
        assertEquals("草稿正文", recreated.uiState.value.body.text)
        assertEquals(TextRange(2, 4), recreated.uiState.value.body.selection)
        assertTrue(recreated.uiState.value.isAnonymous)
        assertFalse(recreated.uiState.value.isWysiwyg)
    }

    @Test
    fun setWysiwygPersistsOnlyTheModeAndKeepsRawBodySelection() = runVmTest { vmScope ->
        val handle = SavedStateHandle()
        val param = createParam(action = "new", fid = 7)
        val body = TextFieldValue("[b]draft[/b] tail", TextRange(8, 3))
        val first = TopicPostViewModel(FakeTopicPostRepository(), vmScope, Dispatchers.Unconfined, handle)
        first.initialize(param)
        drain()
        first.updateBody(body)

        first.setWysiwyg(false)
        assertFalse(first.uiState.value.isWysiwyg)
        assertEquals(body, first.uiState.value.body)
        assertEquals(PostEditorPanel.None, first.uiState.value.activePanel)

        val restored = TopicPostViewModel(FakeTopicPostRepository(), vmScope, Dispatchers.Unconfined, handle)
        restored.initialize(param)
        drain()
        assertFalse(restored.uiState.value.isWysiwyg)
        assertEquals(body, restored.uiState.value.body)
        restored.setWysiwyg(true)
        assertTrue(restored.uiState.value.isWysiwyg)
        assertEquals(body, restored.uiState.value.body)

        // Fresh initialization honors persisted defaultWysiwyg preference.
        val sourceDefaultVm = TopicPostViewModel(FakeTopicPostRepository(), vmScope, Dispatchers.Unconfined)
        sourceDefaultVm.initialize(createParam(action = PostParam.ACTION_REPLY, fid = 7, tid = "888"), defaultWysiwyg = false)
        drain()
        assertFalse(sourceDefaultVm.uiState.value.isWysiwyg)
    }

    @Test
    fun formatImageTagMatchesNgaUploadConvention() {
        assertEquals(
            "[img]./mon_202612/20/pic.jpg[/img]\n",
            TopicPostViewModel.formatImageTag("mon_202612/20/pic.jpg"),
        )
        assertEquals(
            "[img]./mon_202612/20/pic.jpg[/img]\n",
            TopicPostViewModel.formatImageTag("./mon_202612/20/pic.jpg"),
        )
        assertEquals(
            "[img]https://img.nga.178.com/a.png[/img]\n",
            TopicPostViewModel.formatImageTag("https://img.nga.178.com/a.png"),
        )
    }

    @Test
    fun blocksSubmitAndDuplicateUploadWhileUploading() = runVmTest { vmScope ->
        val pendingUpload = CompletableDeferred<Result<PostAttachmentItem>>()
        var submitCalled = false
        val vm = TopicPostViewModel(
            repository = FakeTopicPostRepository(
                onSubmit = { submitCalled = true; Result.success("发贴完毕") },
                onUpload = { _, _, _ -> pendingUpload.await() },
            ),
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val events = mutableListOf<TopicPostEvent>()
        val collector = vmScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.events.collect { events += it } }
        vm.initialize(createParam(action = PostParam.ACTION_REPLY, fid = 7, tid = "123"))
        drain()

        vm.startImageUpload { pendingUpload.await() }
        assertTrue(vm.uiState.value.isUploading)

        vm.submitPost(commitTitle = "", commitBody = "hello")
        vm.startImageUpload { pendingUpload.await() }
        drain()
        assertFalse(submitCalled)
        assertEquals(2, events.filterIsInstance<TopicPostEvent.ShowMessage>().count { it.message == "正在上传图片，请稍候" })

        pendingUpload.complete(Result.failure(IllegalStateException("abort")))
        drain()
        assertFalse(vm.uiState.value.isUploading)
        collector.cancel()
    }

    @Test
    fun resolveInitialFocusTargetMatchesPostAndReplyModes() {
        listOf(
            Triple(TopicPostViewModel.ACTION_NEW, true, InitialFocusTarget.Title),
            Triple(TopicPostViewModel.ACTION_NEW, false, InitialFocusTarget.Body),
            Triple(PostParam.ACTION_REPLY, true, InitialFocusTarget.Body),
            Triple(PostParam.ACTION_REPLY, false, InitialFocusTarget.Body),
            Triple(TopicPostViewModel.ACTION_QUOTE, true, InitialFocusTarget.Body),
            Triple(TopicPostViewModel.ACTION_MODIFY, true, InitialFocusTarget.Body),
        ).forEach { (action, showTitle, expected) ->
            assertEquals(
                "action=$action showTitle=$showTitle",
                expected,
                resolveInitialFocusTarget(action, showTitle),
            )
        }
    }

    @Test
    fun bottomPanelHeightTracksKeyboardAndIgnoresClosingOrPanelFrames() {
        assertEquals(336.dp, resolveRecordedKeyboardHeight(260.dp, 336.dp, PostEditorPanel.None))
        assertEquals(336.dp, resolveRecordedKeyboardHeight(336.dp, 0.dp, PostEditorPanel.None))
        assertEquals(336.dp, resolveRecordedKeyboardHeight(336.dp, 120.dp, PostEditorPanel.None))
        assertEquals(336.dp, resolveRecordedKeyboardHeight(336.dp, 280.dp, PostEditorPanel.Emoticon))

        listOf(
            Triple(800.dp, 336.dp, 336.dp),
            Triple(800.dp, 360.dp, 360.dp),
            Triple(360.dp, 336.dp, 200.dp),
            Triple(300.dp, 336.dp, 180.dp),
        ).forEach { (available, keyboard, expected) ->
            assertEquals(expected, resolvePanelHeight(available, keyboard))
        }

        assertFalse(shouldReleaseImeHold(336.dp, liveImeExtra = 40.dp, targetImeExtra = 336.dp))
        assertTrue(shouldReleaseImeHold(336.dp, liveImeExtra = 336.dp, targetImeExtra = 336.dp))
        assertTrue(shouldReleaseImeHold(336.dp, liveImeExtra = 290.dp, targetImeExtra = 290.dp))
        assertFalse(shouldReleaseImeHold(0.dp, liveImeExtra = 336.dp, targetImeExtra = 336.dp))

        assertEquals(100.dp, resolveEmoticonCellHeight(300.dp))
        assertEquals(64.dp, resolveEmoticonCellHeight(150.dp))
    }

    @Test
    fun floatingSendButtonDefaultsToTrueAndCanBeUpdated() = runVmTest { vmScope ->
        val vm = TopicPostViewModel(
            repository = FakeTopicPostRepository(),
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertTrue(vm.uiState.value.isFloatingSendButton)

        vm.initialize(
            param = createParam(action = "new", fid = 7),
            isFloatingSendButton = false,
        )
        drain()
        assertFalse(vm.uiState.value.isFloatingSendButton)

        vm.setFloatingSendButton(true)
        assertTrue(vm.uiState.value.isFloatingSendButton)

        vm.setFloatingSendButton(false)
        assertFalse(vm.uiState.value.isFloatingSendButton)
    }

    private class FakeTopicPostRepository(
        private val onPrepare: suspend (PostParam) -> Result<PostParam> = { Result.success(it) },
        private val onSubmit: suspend (PostParam) -> Result<String> = { Result.success("发贴完毕") },
        private val onUpload: suspend (Context, Uri, PostParam) -> Result<PostAttachmentItem> = { _, _, _ ->
            Result.failure(UnsupportedOperationException("Not configured"))
        },
    ) : TopicPostRepository {
        override suspend fun preparePost(param: PostParam): Result<PostParam> = onPrepare(param)
        override suspend fun submitPost(param: PostParam): Result<String> = onSubmit(param)
        override suspend fun uploadImage(
            context: Context,
            uri: Uri,
            param: PostParam,
        ): Result<PostAttachmentItem> = onUpload(context, uri, param)
    }
}
