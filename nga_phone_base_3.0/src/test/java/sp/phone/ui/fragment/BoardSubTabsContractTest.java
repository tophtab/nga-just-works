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
        String fragment = compact(source("java/sp/phone/ui/fragment/TopicListFragment.kt"));
        assertTrue(fragment.contains("overridefunonBoardTabSelected(ownerToken:String,key:String)"));
        assertTrue(fragment.contains("selectBoardTab(key)"));
        assertTrue(fragment.contains("viewModel.updateSubBoardTabs(tabs,selectedKey,ownerToken)"));

        String searchFragment = compact(source("java/sp/phone/ui/fragment/TopicSearchFragment.kt"));
        assertTrue(searchFragment.contains("onBoardTabSelected=::onBoardTabSelected"));

        String classic = compact(source("java/gov/anzong/androidnga/ui/topic/ClassicTopicListScreen.kt"));
        assertTrue(classic.contains("PrimaryScrollableTabRow("));
        assertTrue(classic.contains("callbacks.onBoardTabSelected(state.boardOwnerToken,tab.key)"));
        assertTrue(classic.contains("currentOnBoardTabSelected(currentBoardOwnerToken,tabList[targetIdx].key)"));

        String binder = compact(source("java/gov/anzong/androidnga/ui/topic/MiuixTopicListBinder.kt"));
        assertTrue(binder.contains("miuixState.boardTabs=uiState.subBoardTabs"));
        assertTrue(binder.contains("miuixState.boardSelectedKey=uiState.selectedTabKey"));
        assertTrue(binder.contains("miuixState.boardOwnerToken=uiState.boardOwnerToken"));
        assertTrue(binder.contains("onBoardTabSelected=callbacks.onBoardTabSelected"));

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
        String classicRender = kotlinBody(source, "renderClassic");
        assertTrue("Classic ComposeView itself must be GONE, not merely its text", classicRender.contains(
                "view.visibility=if(snapshot.size<=1)View.GONEelseView.VISIBLE") || classicRender.contains(
                "view.visibility=if(snapshot.size>1)View.VISIBLEelseView.GONE"));
        String bar = kotlinBody(source, "BoardSubTabsBar");
        int earlyReturn = bar.indexOf("if(tabs.size<=1)return");
        assertTrue("Both appearances must return before building row layout", earlyReturn >= 0);
        assertTrue(earlyReturn < bar.indexOf("SharedMiuixTabRow("));
        assertTrue(earlyReturn < bar.indexOf("ScrollableTabRow("));
        String classicScreen = compact(source("java/gov/anzong/androidnga/ui/topic/ClassicTopicListScreen.kt"));
        assertTrue("The Classic Compose screen must not compose a one-item header",
                classicScreen.contains("if(state.subBoardTabs.size>1){"));
        String page = kotlinBody(source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"), "MiuixTopicListPage");
        assertTrue("The Miuix top-bar host must not retain a one-item header", page.contains("if(state.boardTabs.size>1)"));
    }

    @Test public void pagerPolicyAndOwnerTokenAreWiredIntoProductionRatherThanOnlyTestedInIsolation() throws Exception {
        String page = compact(source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"));
        String bar = compact(source("java/gov/anzong/androidnga/ui/miuix/BoardSubTabsView.kt"));
        assertTrue("The tested pure policy must drive the real board pager", (page + bar).contains("BoardSubTabsPagerState("));
        assertTrue("Use the native pager, not an ACTION_UP detector", (page + bar).contains("HorizontalPager("));
        assertTrue("Dispatch the captured owner token, not a newly fetched account",
                page.contains("currentBoardSelection?.invoke(selected.ownerToken,selected.key)"));

        String binder = compact(source("java/gov/anzong/androidnga/ui/topic/MiuixTopicListBinder.kt"));
        assertTrue("Publish the immutable projection's owner", binder.contains("miuixState.boardOwnerToken=uiState.boardOwnerToken"));
        assertTrue("Forward owner-scoped tab callbacks through the binder", binder.contains("onBoardTabSelected=callbacks.onBoardTabSelected"));

        String fragment = compact(source("java/sp/phone/ui/fragment/TopicListFragment.kt"));
        assertTrue("Verify ownerToken matches the current account session before switching",
                fragment.contains("!SubBoardSubscriptionOperations.isCurrent(session)")
                        && fragment.contains("session.resultToken()!=ownerToken"));
    }

    @Test public void uncommittedBoardPagesShowProgressInsteadOfAnEmptyPlaceholder() throws Exception {
        String page = compact(source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"));
        assertTrue("A page waiting for the header route gate must show progress", page.contains(
                "else{MiuixLoading(Modifier.fillMaxSize().padding(top=page.padding.calculateTopPadding()))}"));
        assertFalse("Do not settle onto a completely blank adjacent board", page.contains("else{Box(Modifier.fillMaxSize())}"));
    }

    @Test public void boardSwitchesRetainTheRootAndUpdateTheActualActivityAndViewModelRoute() throws Exception {
        String fragment = compact(source("java/sp/phone/ui/fragment/TopicListFragment.kt"));
        assertTrue(fragment.contains("BoardSubTabs.request("));
        assertTrue(fragment.contains("arguments?.putParcelable(ParamKey.KEY_PARAM,nextParam)"));
        assertTrue(fragment.contains("activity.setBoardRequest(nextParam)"));
        assertTrue(fragment.contains("viewModel.switchBoard(nextParam)"));
        assertTrue(fragment.contains("mBoardHomeParam"));
        assertTrue(fragment.contains("mBoardHomeSubs"));
        assertTrue(fragment.contains("SubBoardSubscriptionOperations.projectConfirmed"));

        String activity = compact(source("java/gov/anzong/androidnga/activity/TopicListActivity.kt"));
        assertTrue(activity.contains("funsetBoardRequest(param:TopicListParam?)"));
        assertTrue(activity.contains("intent.putExtra(ParamKey.KEY_PARAM,mRequestParam)"));

        String navigate = kotlinBody(source("java/sp/phone/ui/fragment/TopicListFragment.kt"), "selectBoardTab");
        assertFalse("Navigation must not write subscriptions; the explicit toolbar action has its own owner", navigate.contains("setSubscribed("));
    }

    @Test public void viewModelReceiptsHaveBoardRouteGenerationAndCurrentAccountFence() throws Exception {
        String viewModel = compact(source("java/gov/anzong/androidnga/ui/topic/TopicListViewModel.kt"));
        assertTrue(viewModel.contains("funswitchBoard(param:TopicListParam)"));
        assertTrue(viewModel.contains("funinvalidateBoardRequests()"));
        assertTrue(viewModel.contains("valgeneration=++requestGeneration"));
        assertTrue(viewModel.contains("if(!isRequestCurrent(generation,currentOwner))return@launch"));
        assertTrue(viewModel.contains("generation==requestGeneration&&Objects.equals(accountOwnerProvider(),expectedAccount)"));
        assertTrue(viewModel.contains("activeLoadJob?.cancel()"));

        String fragment = compact(source("java/sp/phone/ui/fragment/TopicListFragment.kt"));
        assertTrue(fragment.contains("SubBoardSubscriptionOperations.session()"));
        assertTrue(fragment.contains("SubBoardSubscriptionOperations.isCurrent("));
    }
}
