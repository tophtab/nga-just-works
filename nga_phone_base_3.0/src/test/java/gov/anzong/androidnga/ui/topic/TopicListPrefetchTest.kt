package gov.anzong.androidnga.ui.topic

import gov.anzong.androidnga.ui.miuix.MiuixTopicRow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicListPrefetchTest {
    private fun tail() = MiuixTopicRow(Any(), "1:0:0", "主题", "作者", null, "3")

    @Test fun ignoresBusyAndRepeatedSignalsWithoutBlockingAReplacedList() {
        val gate = TopicPageGate()
        val last = tail()
        assertFalse(gate.tryRequest(null, true, 2))
        assertFalse(gate.tryRequest(last, false, 2))
        assertTrue(gate.tryRequest(last, true, 2))
        assertFalse(gate.tryRequest(last, false, 2))
        assertFalse(gate.tryRequest(last, true, 2))
        assertTrue(gate.tryRequest(tail(), true, 2))
    }

    @Test fun onlyOneDuplicateOnlyContinuationUntilTheViewportLeavesTheTail() {
        val gate = TopicPageGate()
        val last = tail()
        assertTrue(gate.tryRequest(last, true, 2))
        assertTrue(gate.tryRequest(last, true, 3))
        assertFalse(gate.tryRequest(last, true, 4))
        assertFalse(gate.tryRequest(null, true, 4))
        assertTrue(gate.tryRequest(last, true, 4))
    }
}
