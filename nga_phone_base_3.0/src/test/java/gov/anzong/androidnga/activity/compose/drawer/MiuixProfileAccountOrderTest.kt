package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.assertEquals
import org.junit.Test
import sp.phone.common.User

class MiuixProfileAccountOrderTest {
    @Test fun switchingMenuUsesThePersistedSnapshotOrderBeforeLogin() {
        val reordered = listOf(
            User("20", "Second", "b"),
            User("30", "Third", "c"),
            User("10", "First", "a"),
        )

        assertEquals(
            listOf("切换到 Second", "切换到 Third", "切换到 First", "登录账号"),
            accountMenuOptions(reordered, "登录账号"),
        )
    }
}
