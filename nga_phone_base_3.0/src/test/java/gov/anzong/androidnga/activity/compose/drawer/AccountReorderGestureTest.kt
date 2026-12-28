package gov.anzong.androidnga.activity.compose.drawer

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import androidx.compose.runtime.mutableStateOf
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwent.androidnga.bu.UserManager
import com.justwent.androidnga.bu.user.UserManagerFragment
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccountReorderGestureTest {
    @Test fun allAppearancesDragWithoutSwitchingAndPublishOnlyOnRelease() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val prefs = PreferenceUtils.getDefaultPreferences()
        val key = "user_list_snapshot_v1"
        // Seed the real startup reader with the persisted v1 format in the isolated test application.
        val one = "1:1;3:One;-1;-1;"
        val two = "1:2;3:Two;-1;-1;"
        val three = "1:3;5:Three;-1;-1;"
        val extraIds = (4..24).map(Int::toString)
        val extra = extraIds.joinToString("") { uid ->
            val name = "User$uid"
            "${uid.length}:$uid;${name.length}:$name;-1;-1;"
        }
        val original = "v1:24;$one$two$three$extra"
        val moved = "v1:24;$two$three$one$extra"
        val movedToEnd = "v1:24;$two$three$extra$one"
        val styles = listOf("Classic", "Expressive", "Miuix")
        prefs.edit().putString(key, original).putInt(PreferenceKey.USER_ACTIVE_INDEX, 1).apply()
        assertEquals("2", UserManager.getActiveUser()?.userId)
        for (style in styles) {
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
                MiuixComposeTestWindow(controller.get()).use { window ->
                    window.showAccounts(style)
                    if (style == "Miuix") {
                        fun deleteButton(): Bitmap {
                            val center = window.semantics(unmerged = true).first {
                                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("删除账号") == true
                            }.boundsInWindow.center
                            return Bitmap.createBitmap(window.capture(), center.x.toInt() - 22, center.y.toInt() - 22, 44, 44)
                        }
                        val normal = deleteButton()
                        assertTrue("The sampled button must contain its icon", (0 until 44).any { x ->
                            normal.getPixel(x, 22) != normal.getPixel(0, 0)
                        })
                        glass.value = true
                        window.drawFrames(20)
                        assertTrue("Delete stays a stock icon on its white card", normal.sameAs(deleteButton()))
                        glass.value = false
                        window.drawFrames(20)
                    }
                    val start = UserManager.accountState.value.version
                    window.drag(style, 0, 2, cancel = false)
                    val snapshot = UserManager.accountState.value
                    assertEquals(start + 1, snapshot.version)
                    assertEquals("2", snapshot.activeUser?.userId)
                    assertEquals(0, prefs.getInt(PreferenceKey.USER_ACTIVE_INDEX, -1))
                    assertEquals(moved, prefs.getString(key, null))
                    assertEquals(
                        listOf("切换到 Two", "切换到 Three", "切换到 One") +
                            extraIds.map { "切换到 User$it" } + "Login",
                        accountMenuOptions(snapshot.users, "Login"),
                    )
                    assertEquals("3", snapshot.users[UserManager.getNextActiveIndex(true)].userId)
                    window.drag(style, 2, 0, cancel = true)
                    assertSame(snapshot, UserManager.accountState.value)
                    assertEquals(moved, prefs.getString(key, null))
                    window.drag(style, 2, 0, cancel = false)
                    assertEquals(start + 2, UserManager.accountState.value.version)
                    assertEquals(original, prefs.getString(key, null))
                    assertEquals(1, prefs.getInt(PreferenceKey.USER_ACTIVE_INDEX, -1))
                    assertEquals("2", UserManager.getActiveUser()?.userId)
                }
            }
        }

        for (style in styles) {
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
                MiuixComposeTestWindow(controller.get()).use { window ->
                    window.showAccounts(style)
                    val before = UserManager.accountState.value
                    window.dragPastViewport(style, "1", "24", down = true)
                    val atEnd = UserManager.accountState.value
                    assertEquals("$style commits the first account at the end", "1", atEnd.users.last().userId)
                    assertEquals(before.version + 1, atEnd.version)
                    assertEquals("2", atEnd.activeUser?.userId)
                    assertEquals(0, prefs.getInt(PreferenceKey.USER_ACTIVE_INDEX, -1))
                    assertTrue(prefs.getString(key, null) == movedToEnd)
                    window.dragPastViewport(style, "1", "2", down = false)
                    val atStart = UserManager.accountState.value
                    assertEquals("$style commits the last account at the start", "1", atStart.users.first().userId)
                    assertEquals(atEnd.version + 1, atStart.version)
                    assertEquals("2", atStart.activeUser?.userId)
                    assertEquals(1, prefs.getInt(PreferenceKey.USER_ACTIVE_INDEX, -1))
                    assertTrue(prefs.getString(key, null) == original)
                }
            }
        }

        // A re-login for the same UID must invalidate an in-flight reorder rather than
        // republish the older account objects (including the superseded session).
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.showAccounts("Classic")
                lateinit var refreshed: UserManager.AccountState
                var persisted = ""
                window.drag("Classic", 0, 2, cancel = false, beforeRelease = {
                    UserManager.addUserAndSelect("2", "fixture-session", "Updated Two")
                    refreshed = UserManager.accountState.value
                    persisted = prefs.getString(key, null).orEmpty()
                    window.drawFrames(6)
                })
                assertTrue("An in-flight drag must not publish after a same-UID login refresh",
                    UserManager.accountState.value === refreshed)
                assertTrue("The persisted account snapshot must still be the refreshed one",
                    prefs.getString(key, null) == persisted)
                assertEquals("Updated Two", UserManager.getActiveUser()?.nickName)
                // A background avatar update must not mutate the last published drag snapshot.
                val previousAvatar = refreshed.activeUser?.avatarUrl
                UserManager.setAvatarUrl("2", "fixture-avatar")
                val updated = UserManager.accountState.value
                assertEquals("Old snapshots must not be edited in place", previousAvatar, refreshed.activeUser?.avatarUrl)
                assertEquals("fixture-avatar", updated.activeUser?.avatarUrl)
                assertSame(updated.activeUser, UserManager.getActiveUser())
                assertEquals(refreshed.users.map { it.userId }, updated.users.map { it.userId })
                assertFalse(UserManager.commitUserOrder(refreshed.version, refreshed.users, refreshed.users.reversed()))
                assertFalse("A current version must not make stale objects valid",
                    UserManager.commitUserOrder(updated.version, updated.users, refreshed.users.reversed()))
                assertSame(updated, UserManager.accountState.value)
            }
        }
    }

    private val glass = mutableStateOf(false)

    private fun MiuixComposeTestWindow.showAccounts(style: String) {
        val fragment = UserManagerFragment()
        setContent {
            when (style) {
                "Classic" -> ClassicTheme {
                    assertFalse(isExpressiveComposition)
                    fragment.ContentView()
                }
                "Expressive" -> ExpressiveTheme {
                    assertTrue(isExpressiveComposition)
                    fragment.ContentView()
                }
                else -> NgaMiuixTheme(glassControls = glass.value) {
                    MiuixPage(title = "Accounts") { fragment.MiuixContentView(it) }
                }
            }
        }
        drawFrames(12)
    }

    private fun MiuixComposeTestWindow.handle(uid: String) = semantics(unmerged = true).firstOrNull {
        val tag = it.config.getOrNull(SemanticsProperties.TestTag)
        tag == "account_reorder_$uid" || tag == "miuix_account_reorder_$uid"
    }

    private fun MiuixComposeTestWindow.dragPastViewport(
        style: String,
        uid: String,
        offscreenUid: String,
        down: Boolean,
    ) {
        val direction = if (down) "down" else "up"
        assertFalse("$style opposite row starts outside the viewport ($direction)",
            (handle(offscreenUid)?.boundsInWindow?.height ?: 0f) > 0f)
        val initial = requireNotNull(handle(uid)).boundsInWindow
        assertTrue("$style source starts visible ($direction)", initial.height > 0f)
        val source = initial.center
        val edge = if (down) decor.height - 20f else 20f
        val startedAt = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) = touch(startedAt, action, source.x, y)
        val before = UserManager.accountState.value
        send(MotionEvent.ACTION_DOWN, source.y)
        drawFrames(ViewConfiguration.getLongPressTimeout() / 16 + 3)
        send(MotionEvent.ACTION_MOVE, edge)
        // Keep the pointer still: the visible edge must move the list on its own.
        drawFrames(240)
        try {
            assertTrue("$style edge should bring the offscreen row into view ($direction)",
                (handle(offscreenUid)?.boundsInWindow?.height ?: 0f) > 0f)
            assertSame(before, UserManager.accountState.value)
        } catch (failure: AssertionError) {
            send(MotionEvent.ACTION_CANCEL, edge)
            throw failure
        }
        send(MotionEvent.ACTION_UP, edge)
    }

    private fun MiuixComposeTestWindow.touch(startedAt: Long, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(startedAt, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try { decor.dispatchTouchEvent(event) } finally { event.recycle() }
        drawFrames(5)
    }

    private fun MiuixComposeTestWindow.drag(
        style: String,
        from: Int,
        to: Int,
        cancel: Boolean,
        beforeRelease: () -> Unit = {},
    ) {
        val before = UserManager.accountState.value
        val handles = before.users.take(3).map { user ->
            val bounds = requireNotNull(handle(user.userId)).boundsInWindow
            assertTrue("$style handle ${user.userId} is visible", bounds.height > 0f)
            bounds.center
        }
        if (style == "Miuix") {
            val nickname = semantics(unmerged = true).first {
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == before.users[from].mNickName } == true
            }.boundsInWindow
            assertTrue("The reorder handle precedes the nickname", handles[from].x < nickname.left)
        }
        val down = SystemClock.uptimeMillis()
        fun event(action: Int, index: Int) {
            val point = handles[index]
            touch(down, action, point.x, point.y)
        }
        event(MotionEvent.ACTION_DOWN, from)
        drawFrames(ViewConfiguration.getLongPressTimeout() / 16 + 2)
        if (style == "Miuix") {
            val point = handles[from]
            val y = point.y + (handles[1].y - point.y) / 4f
            touch(down, MotionEvent.ACTION_MOVE, point.x, y)
            assertEquals("The grabbed row follows the finger before a swap", y,
                requireNotNull(handle(before.users[from].userId)).boundsInWindow.center.y, 1f)
        }
        event(MotionEvent.ACTION_MOVE, 1)
        if (style == "Miuix") {
            val neighbor = before.users[1].userId
            val y = requireNotNull(handle(neighbor)).boundsInWindow.center.y
            val start = handles[1].y
            val end = handles[from].y
            assertTrue("The adjacent row must animate, not jump: $start -> $y -> $end",
                y > minOf(start, end) && y < maxOf(start, end))
            drawFrames(20)
            assertEquals(end, requireNotNull(handle(neighbor)).boundsInWindow.center.y, 1f)
        }
        event(MotionEvent.ACTION_MOVE, to)
        assertSame(before, UserManager.accountState.value)
        beforeRelease()
        event(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, to)
        if (style == "Miuix") drawFrames(20)
    }
}
