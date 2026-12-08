package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

class MiuixProfileFeedbackEventTest {
    @Test fun nullClearsAndBlankMessagesNeverShowToasts() {
        val messages = mutableListOf<String>()
        for (value in listOf(null, "", " ", "\n\t")) emitMiuixProfileFeedback(value, messages::add)
        assertTrue(messages.isEmpty())
    }

    @Test fun eachRealActionEventIsShownOnceWithoutRetainingOrDeduplicatingFutureActions() {
        val messages = mutableListOf<String>()
        emitMiuixProfileFeedback("已复制链接", messages::add)
        assertEquals(listOf("已复制链接"), messages)
        emitMiuixProfileFeedback(null, messages::add)
        assertEquals(listOf("已复制链接"), messages)
        // A later intentional repeat is a second action event, unlike a recomposition.
        emitMiuixProfileFeedback("已复制链接", messages::add)
        assertEquals(listOf("已复制链接", "已复制链接"), messages)
    }
}
