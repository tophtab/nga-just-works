package sp.phone.ai.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.ai.AiConfig
import java.util.ArrayDeque

class SummaryControllerAsyncTest {

    @Test
    fun asyncConfigExecutorLoadsOffUiThreadAndDetectsConfigChange() {
        val uiQueue = ArrayDeque<Runnable>()
        val bgQueue = ArrayDeque<Runnable>()
        fun drainUi() { while (uiQueue.isNotEmpty()) uiQueue.remove().run() }
        fun runNextBg() { bgQueue.remove().run() }

        var storedConfig: AiConfig? = AiConfig("https://example.test/v1", "sk-1", "model-1")
        var configReads = 0
        var inputCalls = 0
        var modelCalls = 0
        var inputCb: SummaryController.Callback? = null
        val states = mutableListOf<SummaryController.State>()

        val controller = SummaryController(
            { configReads++; storedConfig },
            { _, _, _ -> modelCalls++; SummaryController.Cancelable.NONE },
            { uiQueue.add(it) },
            { "floor:1" },
            object : SummaryController.Listener {
                override fun onState(state: SummaryController.State) { states += state }
                override fun onConfigurationRequired() = throw AssertionError("Config present")
            },
            { bgQueue.add(it) },
        )

        // start() immediately publishes LOADING and schedules config read on bgQueue (zero UI reads).
        controller.start("floor:1") { _, cb ->
            inputCalls++
            inputCb = cb
            SummaryController.Cancelable.NONE
        }
        assertEquals(SummaryController.Status.LOADING, controller.state.status)
        assertEquals(0, configReads)
        assertEquals(0, inputCalls)
        assertEquals(1, bgQueue.size)

        // Execute first background config load and dispatch result back to UI.
        runNextBg()
        assertEquals(1, configReads)
        assertEquals(0, inputCalls)
        drainUi()
        assertEquals(1, inputCalls)

        // Mutate stored config before input finishes, then deliver input prompt.
        storedConfig = AiConfig("https://example.test/v1", "sk-2", "model-2")
        inputCb!!.onSuccess("prompt-text")
        drainUi()
        assertEquals(1, configReads)
        assertEquals(1, bgQueue.size)

        // Execute second background config load -> must detect change and fail without calling model.
        runNextBg()
        assertEquals(2, configReads)
        drainUi()
        assertEquals(0, modelCalls)
        assertEquals(SummaryController.Status.ERROR, controller.state.status)
        assertEquals("AI 配置已变化，请重新发起总结", controller.state.errorMessage)
    }

    @Test
    fun asyncConfigExecutorHandlesMissingConfigAndCancellationInFlight() {
        val uiQueue = ArrayDeque<Runnable>()
        val bgQueue = ArrayDeque<Runnable>()
        fun drainUi() { while (uiQueue.isNotEmpty()) uiQueue.remove().run() }
        fun drainBg() { while (bgQueue.isNotEmpty()) bgQueue.remove().run() }

        var storedConfig: AiConfig? = null
        var currentTarget: String? = "floor:1"
        var configRequired = 0
        var inputCalls = 0
        var modelCalls = 0

        val controller = SummaryController(
            { storedConfig },
            { _, _, _ -> modelCalls++; SummaryController.Cancelable.NONE },
            { uiQueue.add(it) },
            { currentTarget },
            object : SummaryController.Listener {
                override fun onState(state: SummaryController.State) {}
                override fun onConfigurationRequired() { configRequired++ }
            },
            { bgQueue.add(it) },
        )

        // Missing config enters LOADING first, then cancels and notifies listener after bg load.
        controller.start("floor:1") { _, _ -> inputCalls++; SummaryController.Cancelable.NONE }
        assertEquals(SummaryController.Status.LOADING, controller.state.status)
        drainBg()
        drainUi()
        assertEquals(1, configRequired)
        assertEquals(0, inputCalls)
        assertEquals(SummaryController.Status.IDLE, controller.state.status)

        // Cancel while background config read is in flight discards callback.
        storedConfig = AiConfig("https://example.test/v1", "sk-1", "model-1")
        controller.start("floor:1") { _, _ -> inputCalls++; SummaryController.Cancelable.NONE }
        assertEquals(1, bgQueue.size)
        controller.cancel()
        drainBg()
        drainUi()
        assertEquals(0, inputCalls)
        assertEquals(SummaryController.Status.IDLE, controller.state.status)

        // Target switch while background config read is in flight discards stale callback.
        controller.start("floor:1") { _, _ -> inputCalls++; SummaryController.Cancelable.NONE }
        currentTarget = "floor:2"
        drainBg()
        drainUi()
        assertEquals(0, inputCalls)
        assertEquals(0, modelCalls)
        assertTrue(controller.state.status == SummaryController.Status.IDLE)
    }

    @Test
    fun asyncConfigExecutorSurfacesReadFailureSafely() {
        val uiQueue = ArrayDeque<Runnable>()
        val bgQueue = ArrayDeque<Runnable>()
        fun drainUi() { while (uiQueue.isNotEmpty()) uiQueue.remove().run() }
        fun drainBg() { while (bgQueue.isNotEmpty()) bgQueue.remove().run() }

        val controller = SummaryController(
            { throw RuntimeException("keystore unavailable") },
            { _, _, _ -> SummaryController.Cancelable.NONE },
            { uiQueue.add(it) },
            { "floor:1" },
            object : SummaryController.Listener {
                override fun onState(state: SummaryController.State) {}
                override fun onConfigurationRequired() = throw AssertionError("Should fail, not request config")
            },
            { bgQueue.add(it) },
        )

        controller.start("floor:1") { _, _ -> SummaryController.Cancelable.NONE }
        drainBg()
        drainUi()
        assertEquals(SummaryController.Status.ERROR, controller.state.status)
        assertEquals("无法读取 AI 配置，请在 AI 设置中重新保存", controller.state.errorMessage)
    }
}
