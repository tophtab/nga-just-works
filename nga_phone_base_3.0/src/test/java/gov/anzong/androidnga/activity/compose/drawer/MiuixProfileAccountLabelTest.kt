package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test
import sp.phone.common.User

/** Executes the relocated production label formatter; no account database or credentials. */
class MiuixProfileAccountLabelTest {
    @Test fun nicknameAndUidFallbackRemainStable() {
        assertEquals("Primary", accountLabel(User("10001", "Primary", "")))
        assertEquals("UID 10002", accountLabel(User("10002", "", "")))
    }

    @Test fun wideNamesAreBoundedWithoutHidingTheAccountSwitchAction() {
        val label = accountLabel(User("10003", "很长的测试用户名字以验证菜单中的文字宽度", ""))
        assertTrue(label.endsWith("…"))
        assertTrue(label.sumOf { if (it.code >= 0x2E80) 2 else 1 } <= 20)
        assertEquals("Short", ellipsizeColumns("Short", 20))
    }
}
