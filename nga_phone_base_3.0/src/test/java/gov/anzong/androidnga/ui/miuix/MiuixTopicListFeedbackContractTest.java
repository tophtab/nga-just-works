package gov.anzong.androidnga.ui.miuix;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

/** Source-wiring guards for Miuix & Classic Compose topic-list feedback and paging contracts. */
public class MiuixTopicListFeedbackContractTest {
    private static File root() {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, "nga_phone_base_3.0/src/main").isDirectory()) {
            dir = dir.getParentFile();
        }
        if (dir == null) throw new AssertionError("Repository missing");
        return dir;
    }

    private static String source(String relativeJavaPath) throws Exception {
        File file = new File(root(), "nga_phone_base_3.0/src/main/java/" + relativeJavaPath);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "").replaceAll("\\s+", "");
    }

    @Test public void bottomPagingUsesTheCurrentFailureAndBusyStateAndADispatchLatch() throws Exception {
        String page = source("gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt");
        String binder = source("gov/anzong/androidnga/ui/topic/MiuixTopicListBinder.kt");
        String classic = source("gov/anzong/androidnga/ui/topic/ClassicTopicListScreen.kt");
        String viewModel = source("gov/anzong/androidnga/ui/topic/TopicListViewModel.kt");

        assertTrue("A failed/local/busy list cannot automatically fetch another page", page.contains("state.canLoadNextPage"));
        assertTrue("Layout changes while the same page is pending must not repeat its request", page.contains("pageGate.tryRequest("));
        assertTrue("A page can advance without a new row", page.contains("Triple(tail,state.canLoadNextPage,state.nextPage)"));
        assertTrue(page.contains("pageGate.tryRequest(tail,enabled,nextPage)"));
        assertFalse("Loading flags must not restart the bottom collector", page.contains("LaunchedEffect(listState,rows.size,state.hasNextPage)"));

        assertTrue("The binder must also guard stale or local paging gestures",
                binder.contains("onLoadNextPage={if(miuixState.canLoadNextPage&&configFlow.value.refreshEnabled){callbacks.onLoadNextPage()}}"));
        assertFalse("Binder must not forward unguarded paging callbacks", binder.contains("onLoadNextPage=callbacks.onLoadNextPage"));

        assertTrue("Classic Compose screen must also gate bottom paging with TopicPageGate",
                classic.contains("TopicPageGate()") && classic.contains("pageGate.tryRequest(rows.lastOrNull(),currentCanAppend,currentNextPage)"));
        assertTrue("ViewModel must reject append when state cannot append or source is cache",
                viewModel.contains("funloadNextPage()") && viewModel.contains("if(!state.canAppend||param.loadCache)return"));
    }

    @Test public void aFailedPageHasADedicatedRetryAndAnInlineError() throws Exception {
        String page = source("gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt");
        String binder = source("gov/anzong/androidnga/ui/topic/MiuixTopicListBinder.kt");
        String classic = source("gov/anzong/androidnga/ui/topic/ClassicTopicListScreen.kt");
        String viewModel = source("gov/anzong/androidnga/ui/topic/TopicListViewModel.kt");
        String fragment = source("sp/phone/ui/fragment/TopicSearchFragment.kt");

        assertTrue("ViewModel must retry its recorded failed page, not refresh",
                viewModel.contains("funretryFailedPage()")
                        && viewModel.contains("valpageToRetry=state.failedPage")
                        && viewModel.contains("loadPage(page=pageToRetry,param=param,isBoardSwitch=false)"));
        assertTrue("Append status must not reuse the pull-refresh flag",
                viewModel.contains("isRefreshing=false,isAppending=true"));
        assertTrue("Fragment must wire dedicated retry callback to ViewModel.retryFailedPage",
                fragment.contains("onRetry=::onRetryRequested")
                        && fragment.contains("funonRetryRequested(){viewModel.retryFailedPage()}"));

        assertTrue("Binder must pass the dedicated retry callback gated by canRetry",
                binder.contains("onRetry={if(miuixState.canRetry&&configFlow.value.refreshEnabled){callbacks.onRetry()}}"));
        assertTrue("Failed page and append state must flow through the binder",
                binder.contains("miuixState.failedPage=uiState.failedPage")
                        && binder.contains("miuixState.appending=uiState.isAppending"));

        assertTrue("The Miuix page must expose retry only for an actual failure", page.contains("state.canRetry"));
        assertTrue("A continuation failure needs an inline footer", page.contains("topic-append-error"));
        assertTrue("First-page failure must differ from empty success", page.contains("topic-first-error"));

        assertTrue("Classic Compose screen must render dedicated first-load and append error states with retry",
                classic.contains("ClassicFirstLoadErrorState(")
                        && classic.contains("ClassicAppendFooter(")
                        && classic.contains("onRetry=callbacks.onRetry"));
    }

    @Test public void anEmptySuccessNeverTurnsRefreshIntoAnInertRetry() throws Exception {
        String page = source("gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt");
        String body = page.substring(page.indexOf("privatefunTopicListBody("), page.indexOf("privatefunTopicLazyList("));
        assertFalse("A successful empty list is not a failed request", body.contains("actionText=if(callbacks.onRefresh!=null)\"重试\""));
        assertFalse("Retry must not implicitly restart page one", body.contains("onAction=callbacks.onRefresh"));
        assertTrue("Local lists need an explicit refresh capability, not callback existence", body.contains("state.canRefresh"));

        String classic = source("gov/anzong/androidnga/ui/topic/ClassicTopicListScreen.kt");
        assertTrue("Classic empty state must be separated from first-page error state",
                classic.contains("rows.isEmpty()&&state.failedPage>0&&!state.isPageLoading")
                        && classic.contains("ClassicEmptyState("));
        assertTrue("Classic pull-to-refresh must be gated by refreshEnabled",
                classic.contains("if(config.refreshEnabled){PullToRefreshBox("));
    }
}
