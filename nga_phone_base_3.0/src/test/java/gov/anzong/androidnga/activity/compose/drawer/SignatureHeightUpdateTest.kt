package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SignatureHeightUpdateTest {
    @Test fun lateImagesPublishOnlyTheLatestHeightAndReuseTheSameTask() {
        val tasks = mutableListOf<Runnable>()
        val delivered = mutableListOf<Int>()
        val update = SignatureHeightUpdate(tasks::add) { delivered.add(it) }
        repeat(200) { update.offer(1 + it) }
        assertEquals(1, tasks.size)
        tasks.single().run()
        repeat(200) { update.offer(200) }
        assertEquals(1, tasks.size)
        update.offer(310)
        assertEquals(2, tasks.size)
        assertSame(tasks.first(), tasks.last())
        tasks.last().run()
        update.offer(500)
        update.offer(310)
        tasks.last().run()
        assertEquals(listOf(200, 310), delivered)
    }

    @Test fun rejectedPostCanRetryAndReleasedDocumentsIgnoreEvenAnAlreadyDequeuedCallback() {
        val delivered = mutableListOf<Int>()
        var attempts = 0
        val update = SignatureHeightUpdate({ ++attempts > 1 }) { delivered.add(it) }
        update.offer(80)
        update.offer(80)
        assertEquals(2, attempts)
        update.run()
        update.offer(400)
        update.cancel()
        update.run()
        update.offer(800)
        assertEquals(listOf(80), delivered)
        assertEquals(3, attempts)
    }
}
