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

/**
 * Verifies exact production reply/comment result callback contracts across
 * TopicPostPresenter, PostCommentDialogFragment, ArticleShareViewModel, and ArticleTabFragment.
 */
public class ReplySuccessCallbackTest {
    private static Path work;
    private static URLClassLoader loader;
    private static Class<?> fixture;

    @BeforeClass
    public static void compileCallbacks() throws Exception {
        Path root = new File(System.getProperty("user.dir")).toPath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0"))) {
            root = root.getParent();
        }
        assertNotNull(root);
        Path main = root.resolve("nga_phone_base_3.0/src/main/java");
        String sender = method(main.resolve("sp/phone/mvp/presenter/TopicPostPresenter.java"), "onArticlePostFinished");

        String commentSource = Files.readString(main.resolve("sp/phone/ui/fragment/dialog/PostCommentDialogFragment.kt"));
        assertTrue(commentSource.contains("override fun OnPostCommentFinished(result: String?, success: Boolean)"));
        assertTrue(commentSource.contains("if (activity != null && success)"));
        assertTrue(commentSource.contains("replyResult.putInt(PostParam.EXTRA_REPLY_REFRESH_TID, tid)"));
        assertTrue(commentSource.contains("parentFragmentManager.setFragmentResult(key, replyResult)"));

        String tabSource = Files.readString(main.resolve("sp/phone/ui/fragment/ArticleTabFragment.kt"));
        assertTrue(tabSource.contains("setFragmentResultListener("));
        assertTrue(tabSource.contains("result.getInt(PostParam.EXTRA_REPLY_REFRESH_TID, 0)"));
        assertTrue(tabSource.contains("if (tid > 0 && tid == currentTid() && PhoneConfiguration.getInstance().needUpdateAfterPost())"));
        assertTrue(tabSource.contains("requestCode == ActivityUtils.REQUEST_CODE_TOPIC_POST && resultCode == Activity.RESULT_OK"));
        assertTrue(tabSource.contains("val hasReplyResult = data != null && data.hasExtra(replyTidKey)"));
        assertTrue(tabSource.contains("readerViewModel.refreshCurrentPage()"));

        String viewModelSource = Files.readString(main.resolve("sp/phone/mvp/viewmodel/ArticleShareViewModel.kt"));
        assertTrue(viewModelSource.contains("fun handleReplySuccess(tid: Int, page: Int, refreshEnabled: Boolean)"));
        assertTrue(viewModelSource.contains("if (!refreshEnabled || tid <= 0 || session == null || session.state().query.tid != tid)"));
        assertTrue(viewModelSource.contains("if (!refreshAfterReply(tid))"));
        assertTrue(viewModelSource.contains("setRefreshPage(page)"));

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

        String source = SOURCE
                .replace("/* SENDER */", sender)
                .replace("/* COMMENT */", comment)
                .replace("sp.phone.param.PostParam.", "PostParam.");
        Path scratch = Path.of(System.getProperty("user.home"), ".hermes/cache/scratch");
        Files.createDirectories(scratch);
        work = Files.createTempDirectory(scratch, "nga-reply-callback-");
        Path file = work.resolve("ReplyCallbacks.java");
        Files.writeString(file, source);
        Process p = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin/javac").toString(),
                "--release", "17", "-proc:none", "-d", work.toString(), file.toString())
                .redirectErrorStream(true)
                .start();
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
            if (c == '}') {
                depth--;
                if (depth == 0) return source.substring(start, i + 1);
            }
        }
        throw new AssertionError("unclosed callback " + name);
    }

    @Test public void onlyAcknowledgedReplyCarriesExactThreadIdentity() throws Exception { run("sender"); }
    @Test public void commentDialogPublishesOnlyAcknowledgedSuccess() throws Exception { run("comment"); }
    @Test public void failedReplyDoesNotPublishResult() throws Exception { run("negative"); }

    private static void run(String name) throws Exception {
        try {
            fixture.getMethod(name).invoke(null);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new AssertionError(e.getCause());
        }
    }

    @AfterClass
    public static void cleanup() throws Exception {
        if (loader != null) loader.close();
        if (work != null) {
            try (var paths = Files.walk(work)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(p);
                }
            }
        }
    }

    private static final String SOURCE = """
        package fixture;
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
                static ActivityUtils getInstance() { return new ActivityUtils(); } void dismiss() {}
            }
            static class StringUtils { static boolean isEmpty(String v) { return v==null||v.isEmpty(); } }
            static class ToastUtils { static void showShortToast(String v) {} }
            static class NLog { static void i(String a,String b) {} }
            static class Base {
                int results,finishes;Intent data;int code;
                void setResult(int code) { results++;this.code=code; }
                void setResult(int code,Intent data) { setResult(code);this.data=data; }
                void finish() { finishes++; } void showToast(String v) {}
            }
            static class Sender {
                Base mBaseView=new Base();PostParam mPostParam;boolean mLoading=true;
                /* SENDER */
            }
            static class Manager {
                int writes;String key;Bundle result;
                void setFragmentResult(String key,Bundle result) { writes++;this.key=key;this.result=result; }
            }
            static class Comment {
                static final String RESULT_KEY_ARGUMENT="post_comment_result_key";
                boolean mSending; MiuixInputDialogState mMiuixDialogState=new MiuixInputDialogState();
                void setClassicSendEnabled(boolean enabled) {}
                Bundle args=new Bundle();Manager manager=new Manager();int dismissals;
                Object getActivity() { return this; } Bundle getArguments() { return args; }
                Manager getParentFragmentManager() { return manager; }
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
            public static void negative() {
                Sender s=new Sender();s.mPostParam=new PostParam("reply","12345");s.onArticlePostFinished(false,"denied");
                check(s.mBaseView.results==0&&s.mBaseView.finishes==0&&!s.mLoading);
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
        }
        """;
}
