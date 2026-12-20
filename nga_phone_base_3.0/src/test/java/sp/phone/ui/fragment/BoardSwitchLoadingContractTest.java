package sp.phone.ui.fragment;

import static org.junit.Assert.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

/** Wiring guards for atomic board-switch loading state in TopicListViewModel and Compose hosts. */
public class BoardSwitchLoadingContractTest {
    private static File root() {
        File p = new File(System.getProperty("user.dir"));
        while (p != null && !new File(p, "nga_phone_base_3.0/src/main").isDirectory()) p = p.getParentFile();
        if (p == null) throw new AssertionError("Repository missing");
        return p;
    }
    private static String source(String name) throws Exception {
        return new String(Files.readAllBytes(new File(root(), "nga_phone_base_3.0/src/main/java/" + name).toPath()), StandardCharsets.UTF_8);
    }
    private static String compact(String text) { return text.replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "").replaceAll("\\s+", ""); }

    @Test public void boardSwitchAtomicallyClearsOldItemsAndMarksInitialLoading() throws Exception {
        String fragment = compact(source("sp/phone/ui/fragment/TopicListFragment.kt"));
        String switchBody = fragment.substring(
                fragment.indexOf("privatefunselectBoardTab(key:String)"),
                fragment.indexOf("privatefunorderScope()"));
        int rebuild = switchBody.indexOf("rebuildBoardTabs()");
        int switchCall = switchBody.indexOf("viewModel.switchBoard(nextParam)");
        assertTrue("Fragment must route board switches through ViewModel.switchBoard after updating tabs",
                rebuild >= 0 && switchCall > rebuild);

        String vm = compact(source("gov/anzong/androidnga/ui/topic/TopicListViewModel.kt"));
        assertTrue("switchBoard must delegate to page 1 with isBoardSwitch = true",
                vm.contains("funswitchBoard(param:TopicListParam){loadPage(page=1,param=param,isBoardSwitch=true)}"));
        assertTrue("Board switch must clear old items and mark isInitialLoading atomically in one state update",
                vm.contains("valclearExisting=isBoardSwitch||sourceChanged")
                        && vm.contains("valeffectiveItems=if(clearExisting)emptyList()elsestate.items")
                        && vm.contains("valinitial=isBoardSwitch||effectiveItems.isEmpty()")
                        && vm.contains("items=effectiveItems,isInitialLoading=initial,isRefreshing=!initial,isAppending=false,failedPage=0"));
    }

    @Test public void sourceLoadNeverComposesPullRefreshOrEmptyRetry() throws Exception {
        String page = compact(source("gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"));
        String body = page.substring(page.indexOf("privatefunTopicListBody("), page.indexOf("privatefunTopicLazyList("));
        int gate = body.indexOf("if(state.initialLoading){MiuixLoading(Modifier.fillMaxSize().padding(page.padding).testTag(\"topic-source-loading\"))return}");
        assertTrue("Loading must show only a centered spinner before either content or refresh wrapper",
                gate >= 0 && gate < body.indexOf("valrows=state.rows") && gate < body.indexOf("MiuixPullToRefresh("));
    }

    @Test public void refreshingFalseCannotEndLoadingBeforeFirstDataOrFailure() throws Exception {
        String vm = compact(source("gov/anzong/androidnga/ui/topic/TopicListViewModel.kt"));
        assertTrue("First-page receipts must be fenced by request generation and account owner",
                vm.contains("if(!isRequestCurrent(generation,currentOwner))return@launch")
                        && vm.contains("isTopicRepoResult.Success->applyFirstPage(paramSnapshot,result.data)")
                        && vm.contains("isTopicRepoResult.Failure->applyFailure(page=1,rawMessage=result.message)"));

        String firstPage = vm.substring(vm.indexOf("privatefunapplyFirstPage("), vm.indexOf("privatefunapplyAppendedPage("));
        assertTrue("First-page data receipt clears initialLoading and refreshing",
                firstPage.contains("isInitialLoading=false") && firstPage.contains("isRefreshing=false"));

        String failure = vm.substring(vm.indexOf("privatefunapplyFailure("), vm.indexOf("privatefunhandleRemovalResult("));
        assertTrue("A terminal failure releases initialLoading and records failedPage",
                failure.contains("isInitialLoading=false") && failure.contains("failedPage=page"));

        String binder = compact(source("gov/anzong/androidnga/ui/topic/MiuixTopicListBinder.kt"));
        assertTrue("Binder applies initialLoading, refreshing, and failedPage atomically from TopicListUiState",
                binder.contains("Snapshot.withMutableSnapshot{")
                        && binder.contains("miuixState.initialLoading=uiState.isInitialLoading")
                        && binder.contains("miuixState.refreshing=uiState.isRefreshing")
                        && binder.contains("miuixState.failedPage=uiState.failedPage"));
        assertFalse("refreshing=false must never implicitly clear initialLoading in the binder",
                binder.contains("if(!refreshing") || binder.contains("if(!uiState.isRefreshing"));

        String page = compact(source("gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"));
        assertTrue("Pull-refresh indicator must remain inactive during initialLoading and appending",
                page.contains("isRefreshing=state.refreshing&&!state.initialLoading&&!state.appending"));
    }
}
