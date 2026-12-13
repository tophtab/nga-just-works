package gov.anzong.androidnga.ui.miuix;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

/** Source-wiring guards only; native rendering is covered by the page fixture. */
public class MiuixTopicListFeedbackContractTest {
    private static File root() {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, "nga_phone_base_3.0/src/main").isDirectory()) {
            dir = dir.getParentFile();
        }
        if (dir == null) throw new AssertionError("Repository missing");
        return dir;
    }

    private static String source(String name) throws Exception {
        File file = new File(root(), "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/ui/miuix/" + name);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "").replaceAll("\\s+", "");
    }

    @Test public void bottomPagingUsesTheCurrentFailureAndBusyStateAndADispatchLatch() throws Exception {
        String page = source("MiuixTopicList.kt");
        String bridge = source("MiuixTopicListBridge.kt");
        assertTrue("A failed/local/busy list cannot automatically fetch another page", page.contains("state.canLoadNextPage"));
        assertTrue("Layout changes while the same page is pending must not repeat its request", page.contains("pageGate.tryRequest("));
        assertTrue("A page can advance without a new row", page.contains("Triple(tail,state.canLoadNextPage,state.nextPage)"));
        assertTrue(page.contains("pageGate.tryRequest(tail,enabled,nextPage)"));
        assertFalse("Loading flags must not restart the bottom collector", page.contains("LaunchedEffect(listState,rows.size,state.hasNextPage)"));
        assertFalse("The bridge must also guard stale or local paging gestures", bridge.contains("onLoadNextPage=host::onMiuixLoadNextPage"));
    }

    @Test public void aFailedPageHasADedicatedRetryAndAnInlineError() throws Exception {
        String page = source("MiuixTopicList.kt");
        String bridge = source("MiuixTopicListBridge.kt");
        String host = source("MiuixTopicListHost.kt");
        assertTrue("The host must retry its recorded failed page, not refresh", host.contains("funonMiuixRetry()"));
        assertTrue("The bridge must pass the dedicated retry callback", bridge.contains("host.onMiuixRetry()"));
        assertTrue("The failed page must cross the existing bridge", bridge.contains("funsetLoadError(page:Int)"));
        assertTrue("Append status must not reuse the pull-refresh flag", bridge.contains("funsetAppending(appending:Boolean)"));
        assertTrue("The page must expose retry only for an actual failure", page.contains("state.canRetry"));
        assertTrue("A continuation failure needs an inline footer", page.contains("topic-append-error"));
        assertTrue("First-page failure must differ from empty success", page.contains("topic-first-error"));
    }

    @Test public void anEmptySuccessNeverTurnsRefreshIntoAnInertRetry() throws Exception {
        String page = source("MiuixTopicList.kt");
        String body = page.substring(page.indexOf("privatefunTopicListBody("), page.indexOf("privatefunTopicLazyList("));
        assertFalse("A successful empty list is not a failed request", body.contains("actionText=if(callbacks.onRefresh!=null)\"重试\""));
        assertFalse("Retry must not implicitly restart page one", body.contains("onAction=callbacks.onRefresh"));
        assertTrue("Local lists need an explicit refresh capability, not callback existence", body.contains("state.canRefresh"));
    }
}
