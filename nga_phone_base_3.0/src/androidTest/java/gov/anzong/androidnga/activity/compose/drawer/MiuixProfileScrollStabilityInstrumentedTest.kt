package gov.anzong.androidnga.activity.compose.drawer

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Info

/**
 * Controlled same-topology component fixture, NOT the complete Home or an authenticated account.
 * Real HorizontalPager -> remembered LazyColumn -> production action grid / BBCode signature.
 * Fixed local details and guarded local callbacks replace the profile loader/account actions;
 * no UserManager setup, settings writes, NGA requests or synthetic request-count assertions.
 * All movement is programmatic, including the zero-offset Pager scroll session: this does not
 * claim a touchscreen fling reproduction. Compilation/device execution belongs to the build owner.
 */
@RunWith(AndroidJUnit4::class)
class MiuixProfileScrollStabilityInstrumentedTest {
    @Test fun zeroOffsetPagerBusyPreservesGateListOwnerPositionAndNativeSignature() = withFixture { fixture ->
        scrollToSignatureAndBottom(fixture)
        lateinit var originalList: LazyListState
        lateinit var originalOwner: Any
        lateinit var originalView: WebView
        lateinit var originalHtml: String
        lateinit var originalPosition: Position
        var originalHeight = 0
        var busyJob: Job? = null
        onMain {
            originalList = fixture.listState
            originalOwner = requireNotNull(fixture.listOwner)
            originalView = webViews(fixture.root).single()
            originalHtml = html(originalView)
            originalPosition = fixture.position()
            originalHeight = originalView.height
            assertTrue("The programmatic list scroll really left the top", originalPosition.index > 0)
            assertTrue(fixture.gate.value)
            fixture.expectedPosition = originalPosition
            fixture.watchBusy = true
            // No scrollBy: this opens the real Pager ScrollableState session at zero offset.
            busyJob = fixture.scope.launch { fixture.pager.scroll { delay(150) } }
        }
        await("Positive control must observe actual Pager busy=true, not just eventual idle") {
            fixture.busyObservations > 0
        }
        await("The bounded zero-offset scroll session completes") { busyJob?.isCompleted == true }
        idle()
        onMain {
            assertTrue("Snapshot observer actually saw the busy interval", fixture.busyObservations > 0)
            assertEquals("Busy samples must have no horizontal drag or page displacement", 0, fixture.displacedBusyObservations)
            assertEquals("The SAME gate State consumed by the UI must never turn false", 0, fixture.inactiveDuringBusy)
            assertEquals("No inactive gate may be rendered during the watched interval", 0, fixture.renderedInactiveDuringBusy)
            assertEquals("No observed list position may jump, even transiently", 0, fixture.positionChangesDuringBusy)
            assertTrue(fixture.gate.value)
            assertFalse(fixture.dragged.value)
            assertFalse(fixture.pager.isScrollInProgress)
            assertEquals(2, fixture.pager.currentPage)
            assertEquals(2, fixture.pager.settledPage)
            assertEquals(0f, fixture.pager.currentPageOffsetFraction, 0f)
            assertSame("The remembered list owner survives", originalOwner, fixture.listOwner)
            assertSame("The actual LazyListState survives", originalList, fixture.listState)
            assertEquals("Keep both firstVisibleItemIndex and pixel offset", originalPosition, fixture.position())
            assertTrue("The footer remains visible at the bottom", fixture.atBottom())
            val current = webViews(fixture.root).single()
            assertSame("Do not release/recreate the native signature on generic busy", originalView, current)
            assertEquals(originalHtml, html(current))
            assertEquals(originalHeight, current.height)
            assertFalse(released(current))
            assertNotNull(heightCallback(current))
            assertEquals("The outer list, not the WebView, owns vertical movement", 0, current.scrollY)
            fixture.watchBusy = false
        }
    }

    @Test fun actualPageSwitchClosesActionsButRetainsTheSameOwnerHtmlNativeView() = withFixture { fixture ->
        scrollToSignatureAndBottom(fixture)
        lateinit var previous: WebView
        lateinit var retainedClick: () -> Boolean
        var inactiveBefore = 0
        onMain {
            previous = webViews(fixture.root).single()
            retainedClick = actionClick(fixture.root)
            assertTrue(retainedClick()) // Positive control for the real grid's semantic owner.
            assertEquals(1, fixture.deliveredActions)
            inactiveBefore = fixture.inactiveObservations
        }
        // Keep selectedId="profile" to isolate the real Pager page change as the rejection input.
        movePager(fixture, 1)
        await("Real page 1 deactivates actions without removing the cached signature") {
            !fixture.gate.value && fixture.pager.currentPage == 1 && fixture.pager.settledPage == 1 &&
                fixture.inactiveObservations > inactiveBefore && webViews(fixture.root).singleOrNull() === previous &&
                !released(previous) && nodes(fixture.root).none { it.tag() == ACTION_TAG }
        }
        idle()
        onMain {
            assertFalse(fixture.gate.value)
            assertFalse("Programmatic page switching is not a fabricated drag", fixture.dragged.value)
            assertNotNull(previous.parent)
            assertNotNull("The kept document retains its own live height sink", heightCallback(previous))
            assertTrue("The inactive document cannot navigate", previous.webViewClient.shouldOverrideUrlLoading(previous, "https://example.invalid/inactive"))
            assertTrue("Even a retained real semantic callback cannot dispatch while inactive", retainedClick())
            assertEquals("No local action is delivered off-page", 1, fixture.deliveredActions)
            assertEquals(1, fixture.blockedActions)
        }
        movePager(fixture, 2)
        await("The returned page is genuinely settled and active") {
            fixture.gate.value && fixture.pager.currentPage == 2 && fixture.pager.settledPage == 2
        }
        scrollToSignatureAndBottom(fixture)
        onMain {
            val current = webViews(fixture.root).single()
            assertSame("Re-entry reuses this owner's unchanged native document", previous, current)
            assertFalse(released(previous))
            assertFalse(released(current))
            assertTrue(html(current).contains(SIGNATURE_MARKER))
            assertNotNull(heightCallback(current))
            assertTrue(actionClick(fixture.root)())
            assertEquals("The returned real grid can dispatch its guarded local callback", 2, fixture.deliveredActions)
            assertEquals(1, fixture.blockedActions)
        }
    }

    private class Fixture {
        lateinit var root: ComposeView
        lateinit var pager: PagerState
        lateinit var scope: CoroutineScope
        lateinit var gate: State<Boolean>
        lateinit var dragged: State<Boolean>
        lateinit var listState: LazyListState
        var listOwner: Any? = null
        var observerReady = false
        var watchBusy = false
        var expectedPosition: Position? = null
        var busyObservations = 0
        var displacedBusyObservations = 0
        var inactiveDuringBusy = 0
        var renderedInactiveDuringBusy = 0
        var positionChangesDuringBusy = 0
        var inactiveObservations = 0
        var deliveredActions = 0
        var blockedActions = 0
        private val localOwnerKey = Any()
        private val localDetails = MiuixMyProfileDetails(
            uid = "123", name = "本地滚动组件资料", avatarUrl = null, group = "本地用户组",
            postCount = "123", registeredAt = "2020-01-02", fame = "0", status = "本地状态",
            signature = "[b]$SIGNATURE_MARKER[/b]\n[i]Local BBCode only[/i]", ipLocation = null,
        )

        @Composable fun Content() {
            val pager = remember { PagerState(2, 0f) { 3 } }
            val dragged = pager.interactionSource.collectIsDraggedAsState()
            val gate = remember(pager, dragged) {
                derivedStateOf {
                    MiuixHomeNavigationPolicy.profileActive(
                        selectedId = "profile", navigationPending = false, horizontalDrag = dragged.value,
                        currentPage = pager.currentPage, settledPage = pager.settledPage,
                        pageOffsetFraction = pager.currentPageOffsetFraction,
                    )
                }
            }
            val active by gate
            val scope = rememberCoroutineScope()
            SideEffect {
                this.pager = pager
                this.scope = scope
                this.gate = gate
                this.dragged = dragged
                if (watchBusy && !active) renderedInactiveDuringBusy++
            }
            LaunchedEffect(pager, gate, dragged) {
                snapshotFlow {
                    Observation(pager.isScrollInProgress, dragged.value, gate.value,
                        pager.currentPage, pager.settledPage, pager.currentPageOffsetFraction,
                        if (::listState.isInitialized) position() else null)
                }.collect { sample ->
                    observerReady = true
                    if (!sample.active) inactiveObservations++
                    if (watchBusy) {
                        if (!sample.active) inactiveDuringBusy++
                        if (sample.position != expectedPosition) positionChangesDuringBusy++
                        if (sample.busy) {
                            busyObservations++
                            if (sample.dragged || sample.page != 2 || sample.settled != 2 || sample.offset != 0f) {
                                displacedBusyObservations++
                            }
                        }
                    }
                }
            }
            HorizontalPager(
                state = pager, modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1, overscrollEffect = null,
            ) { page ->
                if (page == 2) key(localOwnerKey) {
                    val list = rememberLazyListState()
                    val owner = remember { Any() }
                    val entries = remember(gate) {
                        listOf(MiuixDrawerEntry("本地资料操作", MiuixIcons.Info) {
                            if (gate.value) deliveredActions++ else blockedActions++
                        })
                    }
                    SideEffect { listState = list; listOwner = owner }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(), state = list,
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        items(FILLER_COUNT, key = { "local-filler-$it" }) { index ->
                            Text("本地资料占位 $index", Modifier.fillMaxWidth().height(48.dp))
                        }
                        if (active) item(key = "profile-actions") {
                            Card(Modifier.fillMaxWidth()) { MiuixMyProfileActionGrid(entries) }
                        }
                        item(key = "signature") {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    Text("签名")
                                    Spacer(Modifier.height(8.dp))
                                    MiuixMyProfileSignature(localDetails.signature) { gate.value }
                                }
                            }
                        }
                        item(key = FOOTER_KEY) {
                            Text(FOOTER_MARKER, Modifier.fillMaxWidth().height(48.dp).testTag(FOOTER_KEY))
                        }
                    }
                } else Box(Modifier.fillMaxSize()) { Text("本地目的地 $page") }
            }
        }

        fun position() = Position(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        fun ready() = ::pager.isInitialized && ::listState.isInitialized && ::gate.isInitialized &&
            observerReady && pager.layoutInfo.pageSize > 0 && gate.value &&
            listState.layoutInfo.visibleItemsInfo.isNotEmpty()
        fun atBottom() = listState.firstVisibleItemIndex > 0 && !listState.canScrollForward &&
            listState.layoutInfo.visibleItemsInfo.any { it.key == FOOTER_KEY && it.size > 0 }
    }

    private data class Position(val index: Int, val offset: Int)
    private data class Observation(
        val busy: Boolean, val dragged: Boolean, val active: Boolean,
        val page: Int, val settled: Int, val offset: Float, val position: Position?,
    )

    private fun withFixture(verify: (Fixture) -> Unit) {
        val fixture = Fixture()
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                fixture.root = ComposeView(activity).apply { setContent { NgaMiuixTheme { fixture.Content() } } }
                activity.setContentView(fixture.root)
            }
            await("Pager page 2 and its remembered list are attached and laid out") { fixture.ready() }
            idle()
            verify(fixture)
        }
    }

    private fun scrollToSignatureAndBottom(fixture: Fixture) {
        runScroll(fixture, "Programmatic scroll to the real signature item") {
            fixture.listState.scrollToItem(FILLER_COUNT + 1)
        }
        await("Local BBCode produces a laid-out native document") {
            webViews(fixture.root).singleOrNull()?.let {
                it.isLaidOut && it.width > 0 && it.height > 1 && it.progress == 100 &&
                    html(it).contains(SIGNATURE_MARKER) && !released(it)
            } == true
        }
        runScroll(fixture, "Programmatic scroll to the footer after native HTML layout") {
            fixture.listState.scrollToItem(FILLER_COUNT + 2)
        }
        var previous: Pair<Position, Int>? = null
        var stable = 0
        await("Native signature height, bottom marker and exact list position settle") {
            val view = webViews(fixture.root).singleOrNull()
            if (view == null || view.height <= 1 || !fixture.atBottom() ||
                nodes(fixture.root).none { it.tag() == ACTION_TAG }) {
                stable = 0
                false
            } else {
                val current = fixture.position() to view.height
                stable = if (current == previous) stable + 1 else 0
                previous = current
                stable >= 4
            }
        }
        idle()
    }

    private fun movePager(fixture: Fixture, page: Int) = runScroll(fixture, "Real Pager scrollToPage($page) completes") {
        fixture.pager.scrollToPage(page)
    }

    private fun runScroll(fixture: Fixture, message: String, block: suspend () -> Unit) {
        var job: Job? = null
        onMain { job = fixture.scope.launch { block() } }
        await(message) { job?.isCompleted == true }
        onMain { assertFalse("The programmatic scroll must not be cancelled", requireNotNull(job).isCancelled) }
        idle()
    }

    private fun actionClick(root: View): () -> Boolean {
        var node = nodes(root).single { it.tag() == ACTION_TAG }
        while (node.config.getOrNull(SemanticsActions.OnClick) == null && node.parent != null) node = requireNotNull(node.parent)
        return requireNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.action)
    }

    private fun SemanticsNode.tag(): String? = config.getOrNull(SemanticsProperties.TestTag)
    private fun descendants(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::descendants)
    private fun roots(view: View): List<ViewRootForTest> = buildList {
        if (view is ViewRootForTest) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(roots(view.getChildAt(index)))
    }
    private fun nodes(view: View): List<SemanticsNode> = roots(view).flatMap { descendants(it.semanticsOwner.unmergedRootSemanticsNode) }
    private fun webViews(view: View): List<WebView> = buildList {
        if (view is WebView) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(webViews(view.getChildAt(index)))
    }
    private fun html(view: WebView): String = view.javaClass.getDeclaredField("html").apply { isAccessible = true }.get(view) as String
    private fun released(view: WebView): Boolean = view.javaClass.getDeclaredField("released").apply { isAccessible = true }.getBoolean(view)
    @Suppress("UNCHECKED_CAST")
    private fun heightCallback(view: WebView): ((Int) -> Unit)? =
        view.javaClass.getDeclaredField("onHeight").apply { isAccessible = true }.get(view) as ((Int) -> Unit)?

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    private fun idle() = InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    private fun await(message: String, ready: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8_000
        do {
            var accepted = false
            onMain { accepted = ready() }
            if (accepted) return
            SystemClock.sleep(20)
        } while (SystemClock.uptimeMillis() < deadline)
        fail(message)
    }

    private companion object {
        const val FILLER_COUNT = 32
        const val SIGNATURE_MARKER = "profile-scroll-local-signature"
        const val FOOTER_MARKER = "profile-scroll-local-footer"
        const val FOOTER_KEY = "local-profile-footer"
        const val ACTION_TAG = "miuix_profile_action_0"
    }
}
