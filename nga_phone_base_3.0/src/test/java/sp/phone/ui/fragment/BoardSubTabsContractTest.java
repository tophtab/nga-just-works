package sp.phone.ui.fragment;

import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

/** Source/owner wiring checks only; real routing and request isolation have independent tests. */
public class BoardSubTabsContractTest {
    private static File root() {
        File current = new File(System.getProperty("user.dir"));
        while (current != null && !new File(current, "nga_phone_base_3.0/src/main").isDirectory()) current = current.getParentFile();
        if (current == null) throw new AssertionError("Repository unavailable");
        return current;
    }
    private static String source(String path) throws Exception {
        File file = new File(root(), "nga_phone_base_3.0/src/main/" + path);
        return file.isFile() ? new String(Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8) : "";
    }
    private static String compact(String source) { return source.replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "").replaceAll("\\s+", ""); }

    private static String repositorySource(String path) throws Exception {
        File file = new File(root(), path);
        return file.isFile() ? new String(Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8) : "";
    }

    /** Inspect the named function, not unrelated calls elsewhere in the same source file. */
    private static String kotlinBody(String source, String name) {
        String code = compact(source);
        int start = code.indexOf("fun" + name + "(");
        if (start < 0) start = code.indexOf("void" + name + "(");
        assertTrue("Missing production function: " + name, start >= 0);
        int cursor = code.indexOf('(', start), depth = 0;
        do {
            char next = code.charAt(cursor++);
            if (next == '(') depth++;
            if (next == ')') depth--;
        } while (cursor < code.length() && depth > 0);
        int body = code.indexOf('{', cursor);
        assertTrue("Expected a block body for " + name, body >= cursor);
        cursor = body;
        do {
            char next = code.charAt(cursor++);
            if (next == '{') depth++;
            if (next == '}') depth--;
        } while (cursor < code.length() && depth > 0);
        assertEquals("Unbalanced production function: " + name, 0, depth);
        return code.substring(body, cursor);
    }

    @Test public void classicAndMiuixHeadersForwardToOneBoardNavigationOwner() throws Exception {
        String layout = source("res/layout/fragment_topic_list_board.xml");
        assertTrue(layout.contains("androidx.compose.ui.platform.ComposeView"));
        assertTrue(layout.contains("@+id/board_sub_tabs"));
        String fragment = compact(source("java/sp/phone/ui/fragment/TopicListFragment.java"));
        assertTrue(fragment.contains("BoardSubTabsUi.renderClassic("));
        assertTrue(fragment.contains("mMiuix.setBoardTabs("));
        assertTrue(fragment.contains("onMiuixBoardTabSelected(StringownerToken,Stringkey)"));
        assertTrue(fragment.contains("selectBoardTab(key)"));
        String page = compact(source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"));
        assertTrue(page.contains("topBarExtra="));
        assertTrue(page.contains("BoardSubTabsBar("));
        assertTrue(page.contains("boardTabs"));
    }

    @Test public void subboardsUseTheSameSharedMiuixRowAndItemsAsAllBoards() throws Exception {
        String shared = repositorySource("lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/widget/MiuixTabColors.kt");
        String wrapper = kotlinBody(shared, "SharedMiuixTabRow");
        String declarations = compact(shared);
        assertFalse("The application module needs a public entry point", declarations.contains("internalfunSharedMiuixTabRow("));
        assertFalse(declarations.contains("privatefunSharedMiuixTabRow("));
        assertTrue("Delegate to the existing all-boards track", wrapper.contains("MiuixReorderableTabRow("));
        assertTrue("Delegate each item to the existing all-boards item", wrapper.contains("MiuixTab("));
        assertFalse("No replacement text styling", wrapper.contains("Text("));
        assertFalse("No extra outlined track", wrapper.contains(".border("));
        assertFalse("Keep shared sizing defaults", wrapper.contains(".height(48.dp)"));
        String bar = kotlinBody(source("java/gov/anzong/androidnga/ui/miuix/BoardSubTabsView.kt"), "BoardSubTabsBar");
        assertTrue(bar.contains("SharedMiuixTabRow("));
        assertFalse("Do not retain the other public Miuix TabRow", java.util.regex.Pattern.compile(
                "(?<![A-Za-z0-9_])MiuixTabRow\\(").matcher(bar).find());
        assertFalse("Do not duplicate public-row equal-width measurement", bar.contains("rememberTextMeasurer("));
        String homepage = compact(repositorySource("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer/MiuixHomeScreen.kt"));
        String allBoards = compact(repositorySource("lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/widget/TabLayoutWithPager.kt"));
        String categories = compact(repositorySource("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt"));
        assertTrue("Home category body must delegate to the board-owned blur host", homepage.contains("MiuixForumBoardCategories(viewModel,includeSystemBottomInset,contentBottomPadding)"));
        assertTrue("Keep category tabs on the existing shared pager", categories.contains("TabLayoutWithPager("));
        assertTrue(allBoards.contains("MiuixReorderableTabRow("));
        assertTrue(allBoards.contains("MiuixTab("));
        assertTrue("Board pages opt into a background-only sibling", categories.contains("BoardTabBlurSurface(boardSurface,renderTabs)"));
    }

    @Test public void homeOnlyIsRemovedBeforeEitherHeaderCanReserveHeight() throws Exception {
        String source = source("java/gov/anzong/androidnga/ui/miuix/BoardSubTabsView.kt");
        String classic = kotlinBody(source, "renderClassic");
        assertTrue("Classic ComposeView itself must be GONE, not merely its text", classic.contains(
                "view.visibility=if(snapshot.size<=1)View.GONEelseView.VISIBLE") || classic.contains(
                "view.visibility=if(snapshot.size>1)View.VISIBLEelseView.GONE"));
        String bar = kotlinBody(source, "BoardSubTabsBar");
        int earlyReturn = bar.indexOf("if(tabs.size<=1)return");
        assertTrue("Both appearances must return before building row layout", earlyReturn >= 0);
        assertTrue(earlyReturn < bar.indexOf("SharedMiuixTabRow("));
        assertTrue(earlyReturn < bar.indexOf("ScrollableTabRow("));
        String page = kotlinBody(source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"), "MiuixTopicListPage");
        assertTrue("The Miuix top-bar host must not retain a one-item header", page.contains("if(state.boardTabs.size>1)"));
    }

    @Test public void pagerPolicyAndOwnerTokenAreWiredIntoProductionRatherThanOnlyTestedInIsolation() throws Exception {
        String page = compact(source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"));
        String bar = compact(source("java/gov/anzong/androidnga/ui/miuix/BoardSubTabsView.kt"));
        assertTrue("The tested pure policy must drive the real board pager", (page + bar).contains("BoardSubTabsPagerState("));
        assertTrue("Use the native pager, not an ACTION_UP detector", (page + bar).contains("HorizontalPager("));
        String bridge = compact(source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicListBridge.kt"));
        assertTrue("Publish the immutable projection's owner", bridge.contains("state.boardOwnerToken=ownerToken"));
        assertTrue("Dispatch the captured owner, not a newly fetched account", bridge.contains("onMiuixBoardTabSelected(ownerToken,key)"));
    }

    @Test public void uncommittedBoardPagesShowProgressInsteadOfAnEmptyPlaceholder() throws Exception {
        String page = compact(source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"));
        assertTrue("A page waiting for the header route gate must show progress", page.contains(
                "else{MiuixLoading(Modifier.fillMaxSize().padding(top=page.padding.calculateTopPadding()))}"));
        assertFalse("Do not settle onto a completely blank adjacent board", page.contains("else{Box(Modifier.fillMaxSize())}"));
    }

    @Test public void boardSwitchesRetainTheRootAndUpdateTheActualActivityAndPresenterRoute() throws Exception {
        String fragment = compact(source("java/sp/phone/ui/fragment/TopicListFragment.java"));
        assertTrue(fragment.contains("BoardSubTabs.request("));
        assertTrue(fragment.contains("mPresenter.setRequestParam(mRequestParam)"));
        assertTrue(fragment.contains("getArguments().putParcelable(ParamKey.KEY_PARAM,mRequestParam)"));
        assertTrue(fragment.contains("setBoardRequest(mRequestParam)"));
        assertTrue(fragment.contains("clearData()"));
        assertTrue(fragment.contains("mPresenter.loadPage(1,mRequestParam)"));
        assertTrue(fragment.contains("mBoardHomeParam"));
        assertTrue(fragment.contains("mBoardHomeSubs"));
        assertTrue(fragment.contains("SubBoardSubscriptionOperations.projectConfirmed"));
        String navigate = compact(kotlinBody(source("java/sp/phone/ui/fragment/TopicListFragment.java"), "selectBoardTab"));
        assertFalse("Navigation must not write subscriptions; the explicit toolbar action has its own owner", navigate.contains("setSubscribed("));
    }

    @Test public void presenterReceiptsHaveAnOptInBoardRouteGenerationAndCurrentAccountFence() throws Exception {
        String presenter = compact(source("java/sp/phone/mvp/presenter/TopicListPresenter.java"));
        assertTrue(presenter.contains("setBoardSwitching(booleanenabled)"));
        assertTrue(presenter.contains("mBoardFence.guard("));
        assertTrue(presenter.contains("SubBoardSubscriptionOperations.session()"));
        assertTrue(presenter.contains("SubBoardSubscriptionOperations.isCurrent("));
        assertTrue(presenter.contains("mBoardFence.invalidate()"));
        assertTrue(presenter.contains("mFirstTopicList.setValue(null)"));
        assertTrue(presenter.contains("mNextTopicList.setValue(null)"));
    }
}
