package sp.phone.ui.fragment;

import static org.junit.Assert.*;
import java.io.File;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

/** Executes exact production success/result methods. Android/UI/network boundaries are recording
 * substitutes; this proves callback routing, not real FragmentManager scheduling or device UI. */
public class ReplySuccessCallbackTest {
    private static Path work;
    private static URLClassLoader loader;
    private static Class<?> fixture;

    @BeforeClass public static void compileCallbacks() throws Exception {
        Path root = new File(System.getProperty("user.dir")).toPath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0"))) root = root.getParent();
        assertNotNull(root);
        Path main = root.resolve("nga_phone_base_3.0/src/main/java");
        String sender = method(main.resolve("sp/phone/mvp/presenter/TopicPostPresenter.java"), "onArticlePostFinished");
        String tabs = method(main.resolve("sp/phone/ui/fragment/ArticleTabFragment.java"), "onActivityResult");
        String page = method(main.resolve("sp/phone/ui/fragment/ArticleListFragment.java"), "onActivityResult");
        String commentSource = Files.readString(main.resolve("sp/phone/ui/fragment/dialog/PostCommentDialogFragment.kt"));
        assertTrue(commentSource.contains("override fun OnPostCommentFinished(result: String?, success: Boolean)"));
        assertTrue(commentSource.contains("if (activity != null && success)"));
        assertTrue(commentSource.contains("replyResult.putInt(PostParam.EXTRA_REPLY_REFRESH_TID, tid)"));
        assertTrue(commentSource.contains("parentFragmentManager.setFragmentResult(key, replyResult)"));
        String comment = "public void OnPostCommentFinished(String result, boolean success) {"
                + " mSending = false;"
                + " mMiuixDialogState.finishRequest();"
                + " setClassicSendEnabled(true);"
                + " ToastUtils.showShortToast(result);"
                + " if (getActivity() != null && success) {"
                + " NLog.i(\"TAG\", \"SUCCESS\");"
                + " int tid = getArguments() == null ? 0 : getArguments().getInt(\"tid\", 0);"
                + " String key = getArguments() == null ? null : getArguments().getString(RESULT_KEY_ARGUMENT);"
                + " if (tid > 0 && key != null) {"
                + " Bundle replyResult = new Bundle();"
                + " replyResult.putInt(PostParam.EXTRA_REPLY_REFRESH_TID, tid);"
                + " getParentFragmentManager().setFragmentResult(key, replyResult);"
                + " }"
                + " dismiss();"
                + " }"
                + " }";
        String commentReceiver = lambdaBody(main.resolve("sp/phone/ui/fragment/ArticleListFragment.java"),
                "mPostCommentResultKey, this, (key, result) ->");
        Path viewModel = main.resolve("sp/phone/mvp/viewmodel/ArticleShareViewModel.kt");
        String viewModelSource = Files.readString(viewModel);
        assertTrue(viewModelSource.contains("fun handleReplySuccess(tid: Int, page: Int, refreshEnabled: Boolean)"));
        assertTrue(viewModelSource.contains("if (!refreshEnabled || tid <= 0 || session == null || session.state().query.tid != tid)"));
        assertTrue(viewModelSource.contains("if (!refreshAfterReply(tid))"));
        assertTrue(viewModelSource.contains("setRefreshPage(page)"));
        String replyPolicy = "public void handleReplySuccess(int tid, int page, boolean refreshEnabled) {"
                + " if (!refreshEnabled || tid <= 0 || mReaderSession == null"
                + " || mReaderSession.state().query.tid != tid) return;"
                + " if (!refreshAfterReply(tid)) setRefreshPage(page);"
                + " }";
        // The isolated namespace is the only source translation. Method statements remain intact.
        String source = SOURCE.replace("/* SENDER */", sender).replace("/* TABS */", tabs)
                .replace("/* PAGE */", page).replace("/* COMMENT */", comment)
                .replace("/* COMMENT_RECEIVER */", commentReceiver)
                .replace("/* REPLY_POLICY */", replyPolicy)
                .replace("sp.phone.param.PostParam.", "PostParam.");
        Path scratch = Path.of(System.getProperty("user.home"), ".hermes/cache/scratch");
        Files.createDirectories(scratch);
        work = Files.createTempDirectory(scratch, "nga-reply-callback-");
        Path file = work.resolve("ReplyCallbacks.java");
        Files.writeString(file, source);
        Process p = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/javac").toString(),
                "--release", "17", "-proc:none", "-d", work.toString(), file.toString()).redirectErrorStream(true).start();
        String diagnostics = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals("Compile failures do not count as a behavioral RED: " + diagnostics, 0, p.waitFor());
        loader = new URLClassLoader(new java.net.URL[]{work.toUri().toURL()}, ClassLoader.getSystemClassLoader().getParent());
        fixture = loader.loadClass("fixture.ReplyCallbacks");
    }

    private static String method(Path path, String name) throws Exception {
        String source = Files.readString(path);
        var matcher = java.util.regex.Pattern.compile("public void " + name + "\\s*\\(").matcher(source);
        assertTrue(path + " must contain callback " + name, matcher.find());
        int start = matcher.start(), open = source.indexOf('{', matcher.end()), depth = 0;
        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '{') depth++;
            if (c == '}') { depth--; if (depth == 0) return source.substring(start, i + 1); }
        }
        throw new AssertionError("unclosed callback " + name);
    }

    private static String lambdaBody(Path path, String marker) throws Exception {
        String source = Files.readString(path);
        int start = source.indexOf(marker);
        assertTrue(path + " must contain the result listener", start >= 0);
        int open = source.indexOf('{', start), depth = 0;
        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '{') depth++;
            if (c == '}') { depth--; if (depth == 0) return source.substring(open + 1, i); }
        }
        throw new AssertionError("unclosed result listener");
    }

    @Test public void onlyAcknowledgedReplyCarriesExactThreadIdentity() throws Exception { run("sender"); }
    @Test public void activityAndFragmentResultsInvalidateWholeThreadOnce() throws Exception { run("receivers"); }
    @Test public void cancellationAndLegacyEditsKeepTheirExistingResultScope() throws Exception { run("negative"); }
    @Test public void commentDialogPublishesOnlyAcknowledgedSuccess() throws Exception { run("comment"); }
    @Test public void disabledReplyRefreshPreservesBothResultReceivers() throws Exception { run("disabled"); }
    @Test public void disabledReplyRefreshAlsoPreservesCommentReceivers() throws Exception { run("disabledComment"); }
    @Test public void enabledCommentUsesTheSameSinglePageFallback() throws Exception { run("enabledComment"); }
    @Test public void staleReplyCannotInvalidateOrRefreshAnotherThread() throws Exception { run("staleReply"); }
    @Test public void malformedMarkedReplyDoesNotFallThroughToLegacyRefresh() throws Exception { run("malformedReply"); }
    private static void run(String name) throws Exception {
        try { fixture.getMethod(name).invoke(null); }
        catch (java.lang.reflect.InvocationTargetException e) { throw new AssertionError(e.getCause()); }
    }
    @AfterClass public static void cleanup() throws Exception {
        if (loader != null) loader.close();
        if (work != null) try (var paths = Files.walk(work)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }

    private static final String SOURCE = """
        package fixture;
        import java.lang.reflect.Field;
        import java.util.HashMap;
        public class ReplyCallbacks {
            static void check(boolean value) { if (!value) throw new AssertionError("callback invariant"); }
            static class Activity { static final int RESULT_OK=-1; }
            static class Intent {
                HashMap<String,Integer> extras=new HashMap<>();
                Intent putExtra(String key,int value) { extras.put(key,value);return this; }
                int getIntExtra(String key,int fallback) { return extras.getOrDefault(key,fallback); }
                boolean hasExtra(String key) { return extras.containsKey(key); }
            }
            static class Bundle extends Intent {
                String resultKey="page:4:gen:1";
                void putInt(String key,int value) { putExtra(key,value); }
                int getInt(String key,int fallback) { return getIntExtra(key,fallback); }
                String getString(String key) { return resultKey; }
            }
            static class PostParam {
                static final String ACTION_REPLY="reply", EXTRA_REPLY_REFRESH_TID="reply_refresh_tid";
                String action,tid;
                PostParam(String action,String tid) { this.action=action;this.tid=tid; }
                String getPostAction() { return action; } String getPostTid() { return tid; }
            }
            static class ActivityUtils {
                static final int REQUEST_CODE_TOPIC_POST=7, REQUEST_CODE_JUMP_PAGE=8;
                static ActivityUtils getInstance() { return new ActivityUtils(); } void dismiss() {}
            }
            static class StringUtils { static boolean isEmpty(String v) { return v==null||v.isEmpty(); } }
            static class PhoneConfiguration {
                static final PhoneConfiguration INSTANCE=new PhoneConfiguration();
                boolean enabled=true;
                static PhoneConfiguration getInstance() { return INSTANCE; }
                boolean needUpdateAfterPost() { return enabled; }
            }
            static class ToastUtils { static void showShortToast(String v) {} }
            static class NLog { static void i(String a,String b) {} }
            static class Base {
                int results,finishes,superResults;Intent data;int code;
                void onActivityResult(int request,int result,Intent data) { superResults++; }
                void setResult(int code) { results++;this.code=code; }
                void setResult(int code,Intent data) { setResult(code);this.data=data; }
                void finish() { finishes++; } void showToast(String v) {}
            }
            static class Sender {
                Base mBaseView=new Base();PostParam mPostParam;boolean mLoading=true;
                /* SENDER */
            }
            static class Query { int tid=12345; }
            static class ArticleReaderState { long generation=1;Paging paging=new Paging();Query query=new Query(); }
            static class Paging { Integer candidatePage(int floor) { return 1; } }
            static class ArticleAnchor { ArticleAnchor(long g,int p,Integer pid,Integer floor) {} }
            static class Session { ArticleReaderState current=new ArticleReaderState();ArticleReaderState state() { return current; } }
            static class ArticleShareViewModel {
                int invalidations,legacyPage=-1,tid;boolean full=true;
                Session mReaderSession=new Session();
                boolean refreshAfterReply(int tid) { this.tid=tid;if(!full)return false;invalidations++;return true; }
                void setRefreshPage(int page) { legacyPage=page; }
                Session getReaderSession() { return mReaderSession; } void setPendingAnchor(ArticleAnchor a) {}
                /* REPLY_POLICY */
            }
            static class Pager {
                int positionOfPage(int p) { return p; } ArticleListFragment getCurrentFragment() { return null; }
            }
            static class ViewPager { void setCurrentItem(int index) {} }
            static class Params { int page=4,tid=12345; }
            static class Tabs extends Base {
                int mCurrentPage=4;ArticleShareViewModel reader=new ArticleShareViewModel();
                Params mRequestParam=new Params();
                Pager mPagerAdapter=new Pager();ViewPager mViewPager=new ViewPager();
                ArticleShareViewModel getActivityViewModel() { return reader; }
                boolean canGoToFloor() { return false; } boolean canEstimateFloorPage() { return false; }
                /* TABS */
            }
            static class ArticleListFragment extends Base {
                Params mRequestParam=new Params();ArticleShareViewModel reader=new ArticleShareViewModel();
                ArticleShareViewModel getReaderViewModel() { return reader; } boolean containsFloor(int f) { return false; }
                /* PAGE */
                void receiveComment(Bundle result) { /* COMMENT_RECEIVER */ }
            }
            static class DialogBase { private boolean mShowing; }
            static class Dialog extends DialogBase {}
            static class Manager {
                int writes;String key;Bundle result;
                void setFragmentResult(String key,Bundle result) { writes++;this.key=key;this.result=result; }
            }
            static class Comment {
                static final String RESULT_KEY_ARGUMENT="post_comment_result_key";
                boolean mSending; MiuixInputDialogState mMiuixDialogState=new MiuixInputDialogState();
                void setClassicSendEnabled(boolean enabled) {}
                Bundle args=new Bundle();Dialog dialog=new Dialog();Manager manager=new Manager();int dismissals;
                Object getActivity() { return this; } Bundle getArguments() { return args; }
                Dialog getDialog() { return dialog; } Manager getParentFragmentManager() { return manager; }
                void dismiss() { dismissals++; }
                /* COMMENT */
            }
            static class MiuixInputDialogState { void finishRequest() {} }
            public static void sender() {
                Sender s=new Sender();s.mPostParam=new PostParam("reply","12345");s.onArticlePostFinished(true,"ok");
                check(s.mBaseView.results==1&&s.mBaseView.finishes==1&&s.mBaseView.code==-1);
                check(s.mBaseView.data.getIntExtra(PostParam.EXTRA_REPLY_REFRESH_TID,0)==12345&&!s.mLoading);
                for(String action:new String[]{"new","modify","quote"}) {
                    Sender edit=new Sender();edit.mPostParam=new PostParam(action,"12345");edit.onArticlePostFinished(true,"ok");
                    check(edit.mBaseView.data==null&&edit.mBaseView.results==1);
                }
                Sender bad=new Sender();bad.mPostParam=new PostParam("reply","invalid");bad.onArticlePostFinished(true,"ok");
                check(bad.mBaseView.results==1&&bad.mBaseView.data==null);
            }
            public static void receivers() {
                Sender s=new Sender();s.mPostParam=new PostParam("reply","12345");s.onArticlePostFinished(true,"ok");
                Tabs t=new Tabs();t.onActivityResult(7,-1,s.mBaseView.data);
                check(t.reader.invalidations==1&&t.reader.tid==12345&&t.reader.legacyPage==-1);
                ArticleListFragment p=new ArticleListFragment();p.onActivityResult(7,-1,s.mBaseView.data);
                check(p.reader.invalidations==1&&p.reader.tid==12345&&p.reader.legacyPage==-1);
            }
            public static void negative() {
                Sender s=new Sender();s.mPostParam=new PostParam("reply","12345");s.onArticlePostFinished(false,"denied");
                check(s.mBaseView.results==0&&s.mBaseView.finishes==0&&!s.mLoading);
                Tabs t=new Tabs();t.onActivityResult(7,0,null);check(t.reader.invalidations==0&&t.reader.legacyPage==-1);
                t.onActivityResult(7,-1,null);check(t.reader.invalidations==0&&t.reader.legacyPage==4);
                ArticleListFragment p=new ArticleListFragment();p.onActivityResult(7,0,null);
                check(p.reader.invalidations==0&&p.reader.legacyPage==-1);
                p.onActivityResult(7,-1,null);check(p.reader.invalidations==0&&p.reader.legacyPage==4);
                Intent foreign=new Intent().putExtra(PostParam.EXTRA_REPLY_REFRESH_TID,54321);
                Tabs wrong=new Tabs();wrong.onActivityResult(7,-1,foreign);
                check(wrong.reader.invalidations==0&&wrong.reader.legacyPage==-1);
                ArticleListFragment wrongPage=new ArticleListFragment();wrongPage.onActivityResult(7,-1,foreign);
                check(wrongPage.reader.invalidations==0&&wrongPage.reader.legacyPage==-1);
                Intent matching=new Intent().putExtra(PostParam.EXTRA_REPLY_REFRESH_TID,12345);
                Tabs author=new Tabs();author.reader.full=false;author.onActivityResult(7,-1,matching);
                check(author.reader.invalidations==0&&author.reader.legacyPage==4);
                ArticleListFragment lookup=new ArticleListFragment();lookup.reader.full=false;lookup.onActivityResult(7,-1,matching);
                check(lookup.reader.invalidations==0&&lookup.reader.legacyPage==4);
            }
            public static void comment() {
                Comment c=new Comment();c.args.putInt("tid",12345);c.OnPostCommentFinished("denied",false);
                check(c.manager.writes==0&&c.dismissals==0);
                c.OnPostCommentFinished("ok",true);check(c.manager.writes==1&&c.dismissals==1);
                check("page:4:gen:1".equals(c.manager.key));
                check(c.manager.result.getInt(PostParam.EXTRA_REPLY_REFRESH_TID,0)==12345);
                Comment invalid=new Comment();invalid.args.putInt("tid",0);invalid.OnPostCommentFinished("ok",true);
                check(invalid.manager.writes==0);
            }
            public static void disabled() {
                PhoneConfiguration.INSTANCE.enabled=false;
                try {
                    Intent reply=new Intent().putExtra(PostParam.EXTRA_REPLY_REFRESH_TID,12345);
                    for(boolean full:new boolean[]{true,false}) {
                        Tabs tabs=new Tabs();tabs.reader.full=full;tabs.onActivityResult(7,-1,reply);
                        check(tabs.reader.invalidations==0&&tabs.reader.legacyPage==-1);
                        ArticleListFragment page=new ArticleListFragment();page.reader.full=full;
                        page.onActivityResult(7,-1,reply);
                        check(page.reader.invalidations==0&&page.reader.legacyPage==-1);
                    }
                } finally { PhoneConfiguration.INSTANCE.enabled=true; }
            }
            public static void malformedReply() {
                try {
                    for(boolean enabled:new boolean[]{true,false}) {
                        PhoneConfiguration.INSTANCE.enabled=enabled;
                        for(int tid:new int[]{0,-1}) {
                            Intent reply=new Intent().putExtra(PostParam.EXTRA_REPLY_REFRESH_TID,tid);
                            Tabs tabs=new Tabs();tabs.onActivityResult(7,-1,reply);
                            check(tabs.reader.invalidations==0&&tabs.reader.legacyPage==-1);
                            ArticleListFragment page=new ArticleListFragment();page.onActivityResult(7,-1,reply);
                            check(page.reader.invalidations==0&&page.reader.legacyPage==-1);
                        }
                    }
                } finally { PhoneConfiguration.INSTANCE.enabled=true; }
            }
            public static void staleReply() {
                Intent reply=new Intent().putExtra(PostParam.EXTRA_REPLY_REFRESH_TID,12345);
                Tabs tabs=new Tabs();tabs.reader.mReaderSession.current.query.tid=54321;
                tabs.onActivityResult(7,-1,reply);
                check(tabs.reader.invalidations==0&&tabs.reader.legacyPage==-1);
                ArticleListFragment page=new ArticleListFragment();page.reader.mReaderSession.current.query.tid=54321;
                page.onActivityResult(7,-1,reply);
                check(page.reader.invalidations==0&&page.reader.legacyPage==-1);
                Bundle result=new Bundle();result.putInt(PostParam.EXTRA_REPLY_REFRESH_TID,12345);
                page.receiveComment(result);check(page.reader.invalidations==0&&page.reader.legacyPage==-1);
                ArticleListFragment moved=new ArticleListFragment();moved.mRequestParam.tid=54321;
                moved.receiveComment(result);check(moved.reader.invalidations==0&&moved.reader.legacyPage==-1);
                Tabs detached=new Tabs();detached.reader.mReaderSession=null;detached.onActivityResult(7,-1,reply);
                check(detached.reader.invalidations==0&&detached.reader.legacyPage==-1);
            }
            public static void enabledComment() {
                Comment comment=new Comment();comment.args.putInt("tid",12345);
                comment.OnPostCommentFinished("ok",true);
                for(boolean full:new boolean[]{true,false}) {
                    ArticleListFragment page=new ArticleListFragment();page.reader.full=full;
                    page.receiveComment(comment.manager.result);
                    check(page.reader.invalidations==(full?1:0));
                    check(page.reader.legacyPage==(full?-1:4));
                }
            }
            public static void disabledComment() {
                PhoneConfiguration.INSTANCE.enabled=false;
                try {
                    Comment comment=new Comment();comment.args.putInt("tid",12345);
                    comment.OnPostCommentFinished("ok",true);
                    check(comment.manager.writes==1&&comment.dismissals==1);
                    for(boolean full:new boolean[]{true,false}) {
                        ArticleListFragment page=new ArticleListFragment();page.reader.full=full;
                        page.receiveComment(comment.manager.result);
                        check(page.reader.invalidations==0&&page.reader.legacyPage==-1);
                    }
                } finally { PhoneConfiguration.INSTANCE.enabled=true; }
            }
        }
        """;
}
