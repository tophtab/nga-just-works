package sp.phone.ui.fragment;

import static org.junit.Assert.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

/** Wiring guards for the existing first-source loading state, not another request owner. */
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

    @Test public void sourceLoadingIsMarkedBeforePresenterCanClearOldRows() throws Exception {
        String page = compact(source("sp/phone/ui/fragment/TopicListFragment.java"));
        String switchBody = page.substring(page.indexOf("privatevoidselectBoardTab(Stringkey)"), page.indexOf("privateSubBoardOrderStore.ScopeorderScope()"));
        int begin = switchBody.indexOf("mMiuix.beginBoardSwitch()");
        assertTrue("Mark source loading before setRequestParam invalidates the old first-result snapshot", begin >= 0 && begin < switchBody.indexOf("mPresenter.setRequestParam(mRequestParam)"));
    }

    @Test public void sourceLoadNeverComposesPullRefreshOrEmptyRetry() throws Exception {
        String page = compact(source("gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt"));
        String body = page.substring(page.indexOf("privatefunTopicListBody("), page.indexOf("privatefunTopicLazyList("));
        int gate = body.indexOf("if(state.initialLoading){MiuixLoading(Modifier.fillMaxSize().padding(page.padding).testTag(\"topic-source-loading\"))return}");
        assertTrue("Loading must show only a centered spinner before either content or refresh wrapper", gate >= 0 && gate < body.indexOf("valrows=state.rows") && gate < body.indexOf("MiuixPullToRefresh("));
    }

    @Test public void refreshingFalseCannotEndLoadingBeforeFirstDataOrFailure() throws Exception {
        String bridge = compact(source("gov/anzong/androidnga/ui/miuix/MiuixTopicListBridge.kt"));
        String refresh = bridge.substring(bridge.indexOf("funsetRefreshing("), bridge.indexOf("funsetBoardTabs("));
        assertTrue("Only an explicit board replacement waits for a data receipt; other hosts keep their old contract",
                refresh.contains("if(!refreshing&&!awaitingBoardReceipt)state.initialLoading=false"));
        assertTrue(bridge.contains("funbeginBoardSwitch(){if(detached)returnawaitingBoardReceipt=truestate.initialLoading=true"));
        assertTrue(bridge.contains("funmarkLoaded(){if(detached)returnawaitingBoardReceipt=falsestate.initialLoading=false"));
        String fragment = compact(source("sp/phone/ui/fragment/TopicSearchFragment.java"));
        String first = fragment.substring(fragment.indexOf("mPresenter.getFirstTopicList().observe("),
                fragment.indexOf("mPresenter.getNextTopicList().observe("));
        int guard = first.indexOf("if(topicListInfo==null){mTopicListInfo=null;clearData();return;}");
        int publish = first.indexOf("setData(topicListInfo);");
        assertTrue("A null invalidation cannot publish rows or finish the new source",
                guard >= 0 && guard < publish && publish < first.indexOf("mMiuix.markLoaded()"));
        String error = fragment.substring(fragment.indexOf("mPresenter.getErrorMsg().observe("), fragment.indexOf("mPresenter.isRefreshing().observe("));
        assertTrue("Only a recorded failure reaches the loading renderer",
                error.contains("if(error!=null&&mPresenter.getFailedPage()>0)renderLoadingState();"));
        String render = fragment.substring(fragment.indexOf("privatevoidrenderLoadingState()"),
                fragment.indexOf("publicbooleanisMiuixRefreshEnabled()"));
        assertTrue(render.contains("intfailedPage=mPresenter.getFailedPage();"));
        assertTrue(render.contains("mMiuix.setLoadError(failedPage);"));
        String failure = bridge.substring(bridge.indexOf("funsetLoadError("), bridge.indexOf("funsetAppending("));
        assertTrue("A terminal failure must release the receipt wait and spinner",
                failure.contains("if(page>0){awaitingBoardReceipt=falsestate.initialLoading=false"));
    }
}
