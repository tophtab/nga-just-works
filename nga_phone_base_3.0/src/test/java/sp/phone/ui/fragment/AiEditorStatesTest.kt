package sp.phone.ui.fragment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.ai.AiProfilePrompt
import sp.phone.ai.AiProfilePrompt.Style
import sp.phone.ui.fragment.AiModelEditorState.LoadStatus

class AiEditorStatesTest {

    @Test
    fun modelEditorKeepsCustomAndInFlightSelectionAcrossRefresh() {
        // Matching discovery result does not switch away from custom input
        val custom = AiModelEditorState()
        val req = custom.open("existing-model")
        custom.selectCustom()
        custom.setCustomModel("provider-model")
        custom.modelsLoaded(req, listOf("provider-model"))
        assertTrue(custom.isCustom())
        assertEquals("provider-model", custom.getCustomModel())
        assertEquals("provider-model", custom.getModel())

        // Refresh pins an omitted selection only for the current editor session
        val pinned = cachedModels("old-a", "old-b")
        val refresh = pinned.open("old-a")
        pinned.selectModel("old-b")
        pinned.modelsLoaded(refresh, listOf("new-model"))
        assertFalse(pinned.isCustom())
        assertEquals("old-b", pinned.getModel())
        assertEquals(listOf("new-model", "old-b"), pinned.getModels())
        pinned.close()
        pinned.open("old-b")
        assertEquals(listOf("new-model"), pinned.getModels())
        assertEquals("old-b", pinned.getModel())

        // Custom text survives selecting a provider and switching back after refresh
        val roundTrip = cachedModels("provider-a")
        val r2 = roundTrip.open("initial-model")
        roundTrip.setCustomModel("custom draft")
        roundTrip.selectModel("provider-a")
        roundTrip.modelsLoaded(r2, listOf("provider-a", "provider-b"))
        roundTrip.selectCustom()
        assertEquals("custom draft", roundTrip.getModel())
    }

    @Test
    fun modelEditorFailedEmptyAndCancelledRetainSameServiceChoices() {
        val failed = cachedModels("model-a", "model-b")
        assertTrue(failed.loadFailed(failed.open("model-b")))
        assertEquals(LoadStatus.FAILED, failed.getLoadStatus())
        assertEquals(listOf("model-a", "model-b"), failed.getModels())
        assertEquals("model-b", failed.getModel())
        failed.selectCustom()
        failed.setCustomModel("manual-fallback")
        assertEquals("manual-fallback", failed.getModel())

        val empty = cachedModels("model-a")
        assertTrue(empty.modelsLoaded(empty.open("manual-model"), emptyList()))
        assertEquals(LoadStatus.EMPTY, empty.getLoadStatus())
        assertEquals(listOf("model-a"), empty.getModels())
        assertTrue(empty.isCustom())
        assertEquals("manual-model", empty.getModel())

        val cancelled = cachedModels("provider-model")
        cancelled.open("original-model")
        cancelled.setCustomModel("cancelled-edit")
        cancelled.close()
        assertEquals("", cancelled.getCustomModel())
        cancelled.open("original-model")
        assertEquals("original-model", cancelled.getModel())
        assertEquals(listOf("provider-model"), cancelled.getModels())
    }

    @Test
    fun modelEditorRejectsStaleDuplicateAndClearedServiceCallbacks() {
        // Dismissal prevents late results from entering cache
        val dismissed = AiModelEditorState()
        val r0 = dismissed.open("draft-model")
        dismissed.close()
        assertFalse(dismissed.modelsLoaded(r0, listOf("stale-model")))
        assertFalse(dismissed.loadFailed(r0))
        dismissed.open("draft-model")
        assertTrue(dismissed.getModels().isEmpty())
        assertEquals(LoadStatus.LOADING, dismissed.getLoadStatus())

        // Reopening rejects previous editor callbacks; duplicate callbacks ignored
        val reopened = AiModelEditorState()
        val prev = reopened.open("same-model")
        val curr = reopened.open("same-model")
        reopened.setCustomModel("new draft")
        assertFalse(reopened.modelsLoaded(prev, listOf("stale-model")))
        assertFalse(reopened.loadFailed(prev))
        assertTrue(reopened.modelsLoaded(curr, listOf("current-model")))
        assertFalse(reopened.modelsLoaded(curr, listOf("second-model")))
        assertFalse(reopened.loadFailed(curr))
        assertEquals(LoadStatus.READY, reopened.getLoadStatus())
        assertEquals(listOf("current-model"), reopened.getModels())
        assertEquals("new draft", reopened.getModel())

        // Changing service drops cache and invalidates outstanding refresh
        val switched = cachedModels("old-service-model")
        val oldReq = switched.open("old-service-model")
        switched.clearModels()
        val newReq = switched.open("new-service-model")
        assertFalse(switched.modelsLoaded(oldReq, listOf("late-old-model")))
        switched.loadFailed(newReq)
        assertTrue(switched.getModels().isEmpty())
        assertEquals("new-service-model", switched.getModel())
    }

    @Test
    fun profilePromptEditorRetainsCustomTextRejectsInvalidAndIsolatesCancelledEdits() {
        // Switching presets and reopening preserves exact multiline custom text
        val state = AiProfilePromptEditorState()
        val text = "  First line\r\n\t第二行 😀\n"
        state.open()
        state.selectStyle(Style.CUSTOM)
        state.setCustomText(text)
        state.selectStyle(Style.DETAILED)
        state.selectStyle(Style.FORUM_ROAST)
        assertEquals(text, state.getCustomText())
        assertEquals(AiProfilePrompt.DEFAULT, state.getPrompt())
        val accepted = state.confirm()
        assertEquals(Style.FORUM_ROAST, accepted.style)
        assertEquals(text, accepted.customText)
        assertFalse(state.isEditing())
        state.open()
        state.selectStyle(Style.CUSTOM)
        assertEquals(text, state.confirm().instructions)

        // Cancel discards edits, ignores late events while closed, preserves accepted draft
        state.reset(AiProfilePrompt(Style.CUSTOM, "Saved custom\n"))
        state.open()
        state.selectStyle(Style.DETAILED)
        val draft = state.confirm()
        val cancelledGen = state.open()
        state.selectStyle(Style.CUSTOM)
        state.setCustomText("Cancelled replacement")
        state.close()
        assertSame(draft, state.getPrompt())
        assertEquals("", state.getCustomText())
        assertFalse(state.isActive(cancelledGen))
        state.setCustomText("Late dismissed-view event")
        val reopenedGen = state.open()
        assertTrue(state.isActive(reopenedGen))
        assertFalse(state.isActive(cancelledGen))
        assertEquals(Style.DETAILED, state.getSelectedStyle())
        assertEquals("Saved custom\n", state.getCustomText())

        // Invalid custom or oversized retained text cannot replace draft and can be corrected in place
        state.reset(AiProfilePrompt.DEFAULT)
        val gen = state.open()
        state.selectStyle(Style.CUSTOM)
        for (invalid in listOf("", "\n\u3000\u00a0", "x".repeat(8193))) {
            state.setCustomText(invalid)
            assertThrows(IllegalArgumentException::class.java) { state.confirm() }
            assertTrue(state.isActive(gen))
            assertEquals(invalid, state.getCustomText())
            assertEquals(AiProfilePrompt.DEFAULT, state.getPrompt())
        }
        state.selectStyle(Style.DETAILED)
        assertThrows(IllegalArgumentException::class.java) { state.confirm() }
        state.selectStyle(Style.CUSTOM)
        state.setCustomText("Corrected prompt")
        assertEquals("Corrected prompt", state.confirm().instructions)
        assertFalse(state.isActive(gen))
    }

    private fun cachedModels(vararg models: String) = AiModelEditorState().apply {
        modelsLoaded(open(""), models.toList())
        close()
    }
}
