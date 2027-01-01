package gov.anzong.androidnga.ui.profile

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Velocity
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.http.bean.ReputationData
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClassicProfileScreenTest {

    private class CountingObserver : ClassicProfileRecompositionObserver {
        var lazyColumnContent = 0
        var basicInfoCard = 0
        var signatureCard = 0
        var adminForumsCard = 0
        var reputationCard = 0
        var toolbarActions = 0

        override fun onLazyColumnContentComposed() { lazyColumnContent++ }
        override fun onBasicInfoCardComposed() { basicInfoCard++ }
        override fun onSignatureCardComposed() { signatureCard++ }
        override fun onAdminForumsCardComposed() { adminForumsCard++ }
        override fun onReputationCardComposed() { reputationCard++ }
        override fun onToolbarActionsComposed() { toolbarActions++ }
    }

    private fun sampleProfileData(): ProfileData = ProfileData().apply {
        uid = "42069"
        userName = "测试用户"
        emailAddress = "user@nga.cn"
        phoneNumber = "13800138000"
        memberGroup = "正式会员"
        postCount = "1234"
        money = "54321"
        isMuted = false
        isNuked = false
        registerDate = "2020-01-01"
        ipLoc = "上海"
        sign = "这是一条测试签名"
        frame = "125"
        adminForums = mutableListOf(
            AdminForumsData(fid = "7", forumName = "议事厅"),
            AdminForumsData(fid = "-7", forumName = "大漩涡"),
        )
        reputationEntryList = mutableListOf(
            ReputationData(name = "艾泽拉斯", data = "300"),
            ReputationData(name = "大漩涡", data = "150"),
            ReputationData(name = "水区", data = "80"),
        )
    }

    private fun sampleUiState(snapshot: ClassicProfileSnapshot = sampleProfileData().toClassicProfileSnapshot()): ClassicProfileUiState =
        ClassicProfileUiState(
            profile = snapshot,
            avatarUrl = null,
            isLoading = false,
            errorMessage = null,
            isLoaded = true,
            isSelf = true,
            canSendMessage = true,
            canModifyAvatar = true,
            canToggleBlacklist = false,
            isBlacklisted = false,
            contentVersion = 1L,
        )

    private fun sampleTopAppBarData(
        onBack: () -> Unit = {},
        onSendMessage: () -> Unit = {},
        onRefresh: () -> Unit = {},
    ): TopAppBarData = TopAppBarData(title = "测试用户").apply {
        navigationIconAction = onBack
        optionMenuData = listOf(
            OptionMenuData(
                title = "发送短消息",
                icon = R.drawable.btn_ic_mail,
                type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
                action = onSendMessage,
            ),
            OptionMenuData(
                title = "刷新",
                action = onRefresh,
            ),
        )
    }

    private fun MiuixComposeTestWindow.tap(point: Offset) {
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, point.x, point.y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        val up = MotionEvent.obtain(downTime, downTime + 20L, MotionEvent.ACTION_UP, point.x, point.y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        try {
            decor.dispatchTouchEvent(down)
            decor.dispatchTouchEvent(up)
        } finally {
            down.recycle()
            up.recycle()
        }
        drawFrames(4)
    }

    private fun withProfileWindow(
        expressive: Boolean,
        uiState: ClassicProfileUiState = sampleUiState(),
        topAppBarData: TopAppBarData = sampleTopAppBarData(),
        callbacks: ClassicProfileCallbacks = ClassicProfileCallbacks({}, {}, {}, {}, { true }),
        observer: ClassicProfileRecompositionObserver? = null,
        block: MiuixComposeTestWindow.(FragmentActivity, ClassicProfileCollapseState, Float) -> Unit,
    ) {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val activity = owner.get()
            val density = activity.resources.displayMetrics.density
            val maxCollapsePx = (EXPANDED_HEADER_HEIGHT.value - COLLAPSED_HEADER_HEIGHT.value) * density
            val collapseState = ClassicProfileCollapseState(0f)
            MiuixComposeTestWindow(activity).use { window ->
                window.setContent {
                    val content: @Composable () -> Unit = {
                        CompositionLocalProvider(LocalClassicProfileRecompositionObserver provides observer) {
                            ClassicProfileScreenContent(
                                uiState = uiState,
                                topAppBarData = topAppBarData,
                                callbacks = callbacks,
                                collapseState = collapseState,
                            )
                        }
                    }
                    if (expressive) {
                        ExpressiveTheme(darkTheme = false, content = content)
                    } else {
                        ClassicTheme(darkTheme = false, previewIndex = 2, content = content)
                    }
                }
                window.drawFrames(8)
                window.block(activity, collapseState, maxCollapsePx)
            }
        }
    }

    private fun assertZeroScrollRecompositions(expressive: Boolean) {
        val observer = CountingObserver()
        withProfileWindow(expressive = expressive, observer = observer) { _, collapseState, maxCollapsePx ->
            assertEquals("Initial lazyColumnContent composition", 1, observer.lazyColumnContent)
            assertEquals("Initial basicInfoCard composition", 1, observer.basicInfoCard)
            assertEquals("Initial signatureCard composition", 1, observer.signatureCard)
            assertEquals("Initial adminForumsCard composition", 1, observer.adminForumsCard)
            assertEquals("Initial reputationCard composition", 1, observer.reputationCard)
            assertEquals("Initial toolbarActions composition", 1, observer.toolbarActions)

            val steps = listOf(0.15f, 0.35f, 0.5f, 0.72f, 0.9f, 1f, 0.65f, 0.3f, 0f)
            for (fraction in steps) {
                collapseState.offsetPx = maxCollapsePx * fraction
                drawFrames(3)
            }

            assertEquals("LazyColumn content must not recompose during collapse scroll", 1, observer.lazyColumnContent)
            assertEquals("ProfileBasicInfoCard must not recompose during collapse scroll", 1, observer.basicInfoCard)
            assertEquals("ProfileSignatureCard must not recompose during collapse scroll", 1, observer.signatureCard)
            assertEquals("ProfileAdminForumsCard must not recompose during collapse scroll", 1, observer.adminForumsCard)
            assertEquals("ProfileReputationCard must not recompose during collapse scroll", 1, observer.reputationCard)
            assertEquals("ProfileToolbarActions must not recompose during collapse scroll", 1, observer.toolbarActions)
        }
    }

    @Test
    fun classicTheme_collapseScrollDoesNotRecomposeContentCardsOrToolbarActions() {
        assertZeroScrollRecompositions(expressive = false)
    }

    @Test
    fun expressiveTheme_collapseScrollDoesNotRecomposeContentCardsOrToolbarActions() {
        assertZeroScrollRecompositions(expressive = true)
    }

    private fun MiuixComposeTestWindow.findNodeWithText(text: String): SemanticsNode =
        semantics().first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }

    private fun MiuixComposeTestWindow.findClickableAvatarOrNull(title: String): SemanticsNode? =
        semantics().firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(title) == true
        }

    private fun maybeSaveScreenshot(window: MiuixComposeTestWindow, name: String) {
        if (System.getenv("CAPTURE_PROFILE_SCREENSHOTS") != "true") return
        val file = File("/tmp/$name.png")
        FileOutputStream(file).use { out ->
            window.capture().compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun assertLayoutAndInteractions(expressive: Boolean, themeTag: String) {
        var avatarClicks = 0
        var backClicks = 0
        var sendMsgClicks = 0
        val topAppBarData = sampleTopAppBarData(
            onBack = { backClicks++ },
            onSendMessage = { sendMsgClicks++ },
        )
        val callbacks = ClassicProfileCallbacks(
            onAvatarClick = { avatarClicks++ },
            onModifySignature = {},
            onOpenAdminForum = {},
            onRetry = {},
            canNavigateSignature = { true },
        )

        withProfileWindow(
            expressive = expressive,
            topAppBarData = topAppBarData,
            callbacks = callbacks,
        ) { _, collapseState, maxCollapsePx ->
            // 1. Expanded state
            val expandedBasicInfoTop = findNodeWithText(":: 基础信息 ::").boundsInWindow.top
            val expandedAvatar = findClickableAvatarOrNull("测试用户")
            assertTrue("Avatar should be clickable when expanded", expandedAvatar != null)
            val avatarCenter = expandedAvatar!!.boundsInWindow.center
            tap(avatarCenter)
            assertEquals("Expanded avatar click should invoke callback", 1, avatarClicks)
            maybeSaveScreenshot(this, "profile_${themeTag}_expanded")

            // 2. Half-collapsed state
            collapseState.offsetPx = maxCollapsePx * 0.5f
            drawFrames(4)
            val halfBasicInfoTop = findNodeWithText(":: 基础信息 ::").boundsInWindow.top
            assertTrue(
                "Content should shift up by ~half maxCollapsePx (delta=${expandedBasicInfoTop - halfBasicInfoTop}, expected=${maxCollapsePx * 0.5f})",
                abs((expandedBasicInfoTop - halfBasicInfoTop) - maxCollapsePx * 0.5f) <= 2f,
            )
            maybeSaveScreenshot(this, "profile_${themeTag}_half")

            // 3. Fully collapsed state
            collapseState.offsetPx = maxCollapsePx
            drawFrames(4)
            val collapsedBasicInfoTop = findNodeWithText(":: 基础信息 ::").boundsInWindow.top
            assertTrue(
                "Content should shift up by ~maxCollapsePx (delta=${expandedBasicInfoTop - collapsedBasicInfoTop}, expected=$maxCollapsePx)",
                abs((expandedBasicInfoTop - collapsedBasicInfoTop) - maxCollapsePx) <= 2f,
            )
            assertNull("Avatar must not expose click action when collapsed", findClickableAvatarOrNull("测试用户"))
            tap(avatarCenter)
            assertEquals("Tapping hidden avatar area when collapsed must not trigger avatar click", 1, avatarClicks)
            maybeSaveScreenshot(this, "profile_${themeTag}_collapsed")

            // Toolbar action still clickable when collapsed
            val sendMsgNode = semantics().first { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("发送短消息") == true
            }
            tap(sendMsgNode.boundsInWindow.center)
            assertEquals("Toolbar action should remain clickable when collapsed", 1, sendMsgClicks)

            // Back button remains clickable (top-left IconButton)
            val backButton = semantics().first { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.boundsInWindow.left < 60f &&
                    node.boundsInWindow.top < 120f
            }
            tap(backButton.boundsInWindow.center)
            assertEquals("Back button should invoke navigationIconAction", 1, backClicks)
        }
    }

    @Test
    fun classicTheme_expandedHalfCollapsedAndCollapsed_heightsAndInteractions() {
        assertLayoutAndInteractions(expressive = false, themeTag = "classic")
    }

    @Test
    fun expressiveTheme_expandedHalfCollapsedAndCollapsed_heightsAndInteractions() {
        assertLayoutAndInteractions(expressive = true, themeTag = "expressive")
    }

    @Test
    fun nestedScrollConnection_collapsesExpandsAndSnapsWithVelocityThreshold() = runBlocking {
        val fakeClock = object : MonotonicFrameClock {
            private var timeNanos = 0L
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                timeNanos += 16_000_000L
                return onFrame(timeNanos)
            }
        }
        val maxCollapsePx = 104f
        val state = ClassicProfileCollapseState(0f)
        val connection = createProfileNestedScrollConnection(state, maxCollapsePx)

        // Pre-scroll collapses up to maxCollapsePx
        val consumed1 = connection.onPreScroll(Offset(0f, -40f), NestedScrollSource.UserInput)
        assertEquals(Offset(0f, -40f), consumed1)
        assertEquals(40f, state.offsetPx, 0.01f)

        val consumed2 = connection.onPreScroll(Offset(0f, -200f), NestedScrollSource.UserInput)
        assertEquals(Offset(0f, -64f), consumed2)
        assertEquals(104f, state.offsetPx, 0.01f)

        // Post-scroll expands back down
        val expanded = connection.onPostScroll(Offset.Zero, Offset(0f, 80f), NestedScrollSource.UserInput)
        assertEquals(Offset(0f, 80f), expanded)
        assertEquals(24f, state.offsetPx, 0.01f)

        // Fling with velocity < -300f collapses even when offset < midpoint
        withContext(fakeClock) {
            connection.onPostFling(Velocity.Zero, Velocity(0f, -400f))
        }
        assertEquals(maxCollapsePx, state.offsetPx, 0.01f)

        // Fling with velocity > 300f expands even when offset > midpoint
        state.offsetPx = 80f
        withContext(fakeClock) {
            connection.onPostFling(Velocity.Zero, Velocity(0f, 400f))
        }
        assertEquals(0f, state.offsetPx, 0.01f)

        // Low velocity snaps to midpoint
        state.offsetPx = 60f
        withContext(fakeClock) {
            connection.onPostFling(Velocity.Zero, Velocity(0f, 0f))
        }
        assertEquals(maxCollapsePx, state.offsetPx, 0.01f)

        state.offsetPx = 40f
        withContext(fakeClock) {
            connection.onPostFling(Velocity.Zero, Velocity(0f, 0f))
        }
        assertEquals(0f, state.offsetPx, 0.01f)
    }

    @Test
    fun profileDataToSnapshot_mapsFieldsAndIsolatesMutations() {
        val raw = sampleProfileData().apply {
            adminForums!!.add(AdminForumsData(fid = null, forumName = "N/A"))
            reputationEntryList!!.add(ReputationData(name = "  ", data = null))
        }
        val snapshot = raw.toClassicProfileSnapshot()

        // Mutate raw ProfileData after snapshot creation
        raw.userName = "已修改"
        raw.adminForums!!.clear()
        raw.reputationEntryList!!.clear()

        assertEquals("42069", snapshot.uid)
        assertEquals("测试用户", snapshot.userName)
        assertEquals(3, snapshot.adminForums.size)
        assertEquals(ClassicProfileAdminForumItem(fid = "", forumName = "未命名板块"), snapshot.adminForums.last())
        assertEquals(4, snapshot.reputationEntries.size)
        assertEquals(ClassicProfileReputationItem(name = "声望", data = "0"), snapshot.reputationEntries.last())
        assertFalse(snapshot.isMuted)
        assertFalse(snapshot.isNuked)
    }
}
