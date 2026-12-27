package com.justwent.androidnga.bu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import sp.phone.common.User

class AccountOrderPolicyTest {
    @Test fun movingAnAccountKeepsTheActiveAccountAndChangesThePublishedMenuOrder() {
        val users = listOf(
            User("10", "First", "a"),
            User("20", "Active", "b"),
            User("30", "Last", "c"),
        )

        val moved = UserOrderPolicy.move(users, activeIndex = 1, from = 0, to = 2)

        assertEquals(listOf("20", "30", "10"), moved?.users?.map { it.userId })
        assertEquals("20", moved?.users?.getOrNull(moved.activeIndex)?.userId)
        assertEquals(0, moved?.activeIndex)
        val persistedOrder = UserSnapshotCodec.decode(UserSnapshotCodec.encode(moved!!.users))
        assertEquals(listOf("20", "30", "10"), persistedOrder?.map { it.userId })
    }

    @Test fun invalidAndSameIndexMovesDoNotChangeTheOrder() {
        val users = listOf(User("10", "First", "a"), User("20", "Second", "b"))

        assertNull(UserOrderPolicy.move(users, activeIndex = 0, from = -1, to = 1))
        assertNull(UserOrderPolicy.move(users, activeIndex = 0, from = 0, to = 2))
        assertNull(UserOrderPolicy.move(users, activeIndex = 0, from = 0, to = 0))
    }

    @Test fun draggingAcrossMultipleRowsKeepsOneSourceAndPreservesTheActiveAccountUntilRelease() {
        val users = listOf(
            User("10", "Dragged", "a"),
            User("20", "Active", "b"),
            User("30", "Middle", "c"),
            User("40", "Last", "d"),
        )
        var drag = UserOrderPolicy.beginDrag(users, activeIndex = 1, sourceUserId = "10")!!

        drag = UserOrderPolicy.moveDuringDrag(drag, targetUserId = "30")
        drag = UserOrderPolicy.moveDuringDrag(drag, targetUserId = "40")

        assertEquals(listOf("10", "20", "30", "40"), drag.originalUsers.map { it.userId })
        assertEquals(listOf("20", "30", "40", "10"), drag.users.map { it.userId })
        assertEquals("20", drag.users[drag.activeIndex].userId)
        assertEquals(listOf("20", "30", "40", "10"), UserOrderPolicy.finishDrag(drag)!!.users.map { it.userId })
    }

    @Test fun cancelingAStartedDragRestoresTheOriginalOrderAndActiveAccount() {
        val users = listOf(
            User("10", "First", "a"),
            User("20", "Active", "b"),
            User("30", "Last", "c"),
        )
        var drag = UserOrderPolicy.beginDrag(users, activeIndex = 1, sourceUserId = "10")!!
        drag = UserOrderPolicy.moveDuringDrag(drag, targetUserId = "30")

        val canceled = UserOrderPolicy.cancelDrag(drag)

        assertEquals(listOf("10", "20", "30"), canceled.users.map { it.userId })
        assertEquals("20", canceled.users[canceled.activeIndex].userId)
        assertEquals(listOf("10", "20", "30"), users.map { it.userId })
    }
}
