package sp.phone.ai.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.ai.AiConfig
import sp.phone.ai.AiProfilePrompt
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.ui.fragment.dialog.MiuixAiSummarySurfaceState
import sp.phone.util.StringHelper
import java.util.ArrayDeque

class ProfileSummaryFlowTest {

    @Test
    fun floorAndProfileInputsSnapshotCleanAndBoundContent() {
        val row = ThreadRowInfo().apply {
            tid = 10; pid = 20; lou = 3; author = "Alice"
            content = "[quote]前文[/quote][img]https://img.example/a.png[/img]观点"
        }
        val floor = FloorSummaryInput.fromRow("标题", row)
        row.content = "mutated"
        assertTrue(floor.hasFloor())
        val floorPrompt = floor.toPrompt()
        assertTrue("楼层：3" in floorPrompt && "观点" in floorPrompt && "img.example" !in floorPrompt && "mutated" !in floorPrompt)

        val noFloor = FloorSummaryInput.fromRow("标题", ThreadRowInfo().apply { tid = 1; pid = 2; lou = -1; content = "hi" })
        assertFalse(noFloor.hasFloor())
        assertFalse("楼层：" in noFloor.toPrompt())

        // Profile input caps entries at 20 and reply body at 200 without splitting surrogate pairs.
        val longBody = "a".repeat(199) + "\uD83D\uDE00tail"
        val entries = (1..25).map { ProfileSummaryInput.Entry("T$it", "B", "2026-01-01", longBody) }
        val profile = ProfileSummaryInput("42", "Bob", entries, entries)
        assertFalse(profile.isEmpty())
        val customPrompt = AiProfilePrompt(AiProfilePrompt.Style.CUSTOM, "简短输出")
        val prompt = profile.toPrompt(customPrompt)
        assertTrue("样本数量：主题 20 条，回复 20 条" in prompt && "简短输出" in prompt)
        assertFalse(Character.isHighSurrogate(entries[0].body.last()))

        // Double-encoded NGA numeric entities and supplementary emoji decode in both unescapeHTML and SummaryText.
        assertEquals("就\uD83D\uDC8A了", SummaryText.plain("就&amp;#128138;了", 100))
        listOf(
            "红利&amp;#128138;和&#128138;与&amp;#x1f48a;" to "红利\uD83D\uDC8A和\uD83D\uDC8A与\uD83D\uDC8A",
            "&amp;#55357;&amp;#56389;与&#55357;&#56389;" to "\uD83D\uDC45与\uD83D\uDC45",
            "x&sup2;&frac12;&apos;&amp;lt;&amp;#60;" to "x²½'&lt;&#60;",
        ).forEach { (raw, expected) ->
            assertEquals(expected, StringHelper.unescapeHTML(raw))
        }
    }

    @Test
    fun profileSummaryLoaderRetriesEmptyPagesStopsOnErrorAndRespectsCancellation() {
        val calls = mutableListOf<Triple<String?, ProfileSummaryLoader.Kind?, ProfileSummaryLoader.PageCallback>>()
        val canceled = mutableListOf<Int>()
        val loader = ProfileSummaryLoader { uid, kind, cb ->
            val idx = calls.size
            calls += Triple(uid, kind, cb)
            SummaryController.Cancelable { canceled += idx }
        }

        // Topics empty after retries, replies succeed -> produces prompt.
        var success: String? = null
        var error: String? = null
        loader.load("42", "Alice", object : SummaryController.Callback {
            override fun onSuccess(text: String?) { success = text }
            override fun onError(safeMessage: String?) { error = safeMessage }
        })
        repeat(3) {
            val (u, k, cb) = calls.last()
            assertEquals(ProfileSummaryLoader.Kind.TOPICS, k)
            cb.onSuccess(ProfileSummaryLoader.Page(u, k, emptyList()))
        }
        val (ru, rk, rcb) = calls.last()
        assertEquals(ProfileSummaryLoader.Kind.REPLIES, rk)
        rcb.onSuccess(ProfileSummaryLoader.Page(ru, rk, listOf(ProfileSummaryInput.Entry("T", "B", "2026-01-01", "回复正文"))))
        assertTrue(error == null && success!!.contains("回复正文"))

        // Invalid UID never hits source.
        val before = calls.size
        var badErr: String? = null
        loader.load("bad", "Alice", object : SummaryController.Callback {
            override fun onSuccess(text: String?) {}
            override fun onError(safeMessage: String?) { badErr = safeMessage }
        })
        assertEquals(before, calls.size)
        assertTrue(!badErr.isNullOrEmpty())

        // Cancellation discards late callbacks.
        var lateResult: String? = null
        val handle = loader.load("42", "Alice", object : SummaryController.Callback {
            override fun onSuccess(text: String?) { lateResult = text }
            override fun onError(safeMessage: String?) { lateResult = safeMessage }
        })
        val pending = calls.last()
        handle.cancel()
        assertTrue(canceled.isNotEmpty())
        pending.third.onSuccess(ProfileSummaryLoader.Page("42", ProfileSummaryLoader.Kind.TOPICS, listOf(ProfileSummaryInput.Entry("X", "B", "D", ""))))
        assertNull(lateResult)
    }

    @Test
    fun summaryControllerCoalescesProgressGuardsConfigAndCancelsOnTargetChange() {
        val uiQueue = ArrayDeque<Runnable>()
        fun drain() { while (uiQueue.isNotEmpty()) uiQueue.remove().run() }

        var config: AiConfig? = null
        var currentTarget = "floor:1"
        val states = mutableListOf<SummaryController.State>()
        var configRequired = 0
        var modelCb: SummaryController.Callback? = null
        var modelCanceled = 0

        val controller = SummaryController(
            { config },
            { _, _, cb -> modelCb = cb; SummaryController.Cancelable { modelCanceled++ } },
            { uiQueue.add(it) },
            { currentTarget },
            object : SummaryController.Listener {
                override fun onState(state: SummaryController.State) { states += state }
                override fun onConfigurationRequired() { configRequired++ }
            },
        )

        // Missing config stops before input/model.
        var inputCalls = 0
        controller.start("floor:1") { _, _ -> inputCalls++; SummaryController.Cancelable.NONE }
        assertEquals(1, configRequired)
        assertEquals(0, inputCalls)

        // Streaming coalesces burst progress, keeps reasoning separate, copies only answer on terminal.
        config = AiConfig("https://example.com/v1/chat/completions", "sk-1", "gpt-4o")
        controller.start("floor:1") { _, cb -> cb.onSuccess("prompt-1"); SummaryController.Cancelable.NONE }
        drain()
        modelCb!!.onProgress("a1", "r1")
        modelCb!!.onProgress("a2", "r2")
        assertEquals(1, uiQueue.size)
        drain()
        assertEquals("a2" to "r2", controller.state.answer to controller.state.reasoning)
        assertEquals("", controller.state.copyText)

        // Target switch cancels old model and drops late callbacks.
        val staleCb = modelCb!!
        currentTarget = "floor:2"
        controller.start("floor:2") { _, cb -> cb.onSuccess("prompt-2"); SummaryController.Cancelable.NONE }
        drain()
        assertEquals(1, modelCanceled)
        staleCb.onSuccess("stale")
        drain()
        assertEquals(SummaryController.Status.LOADING, controller.state.status)

        modelCb!!.onProgress("final-a", "final-r")
        modelCb!!.onSuccess("final-a")
        drain()
        assertEquals(SummaryController.Status.SUCCESS, controller.state.status)
        assertEquals("final-a", controller.state.copyText)
        assertEquals("final-r", controller.state.reasoning)

        // Cancel clears active state.
        controller.cancel()
        assertEquals(SummaryController.Status.IDLE, controller.state.status)
    }

    @Test
    fun miuixSummarySurfaceStateGuardsCopyRetryAndSingleDismiss() {
        val surface = MiuixAiSummarySurfaceState()
        assertTrue(surface.markShown() && !surface.markShown())
        val loading = SummaryController.State(SummaryController.Status.LOADING, "part", "think", "")
        surface.update(loading)
        assertSame(loading, surface.result)
        assertTrue(surface.loading && !surface.canCopy && !surface.canRetry)

        val done = SummaryController.State(SummaryController.Status.SUCCESS, "ans", "think", "")
        surface.update(done)
        var copies = 0
        surface.copy { copies++; assertEquals("ans", surface.result!!.copyText) }
        assertEquals(1, copies)

        // Closing locks visible content, rejects late updates/actions, notifies dismiss once, clears on finish.
        var dismissals = 0
        var cleanups = 0
        surface.notifyDismissOnce { dismissals++ }
        surface.notifyDismissOnce { dismissals++ }
        assertFalse(surface.show)
        assertSame(done, surface.result)
        surface.update(loading)
        assertSame(done, surface.result)
        surface.finishDismiss { cleanups++ }
        surface.finishDismiss { cleanups++ }
        assertEquals(1 to 1, dismissals to cleanups)
        assertNull(surface.result)
    }
}
