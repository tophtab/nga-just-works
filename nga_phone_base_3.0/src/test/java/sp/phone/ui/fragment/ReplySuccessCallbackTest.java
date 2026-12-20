package sp.phone.ui.fragment;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import sp.phone.param.PostParam;

/**
 * Verifies exact production reply/comment result callback contracts across
 * TopicPostViewModel, PostCommentDialogFragment, ArticleShareViewModel, and ArticleTabFragment.
 */
public class ReplySuccessCallbackTest {

    private static Path mainJava() {
        Path root = new File(System.getProperty("user.dir")).toPath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0"))) {
            root = root.getParent();
        }
        assertNotNull("Repository root not found", root);
        return root.resolve("nga_phone_base_3.0/src/main/java");
    }

    @Test
    public void onlyAcknowledgedReplyCarriesExactThreadIdentity() throws Exception {
        assertEquals("reply", PostParam.ACTION_REPLY);
        assertEquals("reply_refresh_tid", PostParam.EXTRA_REPLY_REFRESH_TID);

        Path main = mainJava();

        String postVmSource = Files.readString(main.resolve("gov/anzong/androidnga/ui/post/TopicPostViewModel.kt"));
        assertTrue(postVmSource.contains("val replyRefreshTid = computeReplyRefreshTid(param)"));
        assertTrue(postVmSource.contains("TopicPostEvent.PostSucceeded("));
        assertTrue(postVmSource.contains("replyRefreshTid = replyRefreshTid"));
        assertTrue(postVmSource.contains("internal fun computeReplyRefreshTid(param: PostParam): Int?"));
        assertTrue(postVmSource.contains("if (PostParam.ACTION_REPLY != param.postAction) return null"));
        assertTrue(postVmSource.contains("val parsed = param.postTid?.trim()?.toIntOrNull() ?: return null"));
        assertTrue(postVmSource.contains("return parsed.takeIf { it > 0 }"));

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
    }

    @Test
    public void commentDialogPublishesOnlyAcknowledgedSuccess() throws Exception {
        Path main = mainJava();
        String commentSource = Files.readString(main.resolve("sp/phone/ui/fragment/dialog/PostCommentDialogFragment.kt"));
        assertTrue(commentSource.contains("override fun OnPostCommentFinished(result: String?, success: Boolean)"));
        assertTrue(commentSource.contains("if (activity != null && success)"));
        assertTrue(commentSource.contains("val tid = arguments?.getInt(\"tid\", 0) ?: 0"));
        assertTrue(commentSource.contains("val key = arguments?.getString(RESULT_KEY_ARGUMENT)"));
        assertTrue(commentSource.contains("if (tid > 0 && key != null)"));
        assertTrue(commentSource.contains("replyResult.putInt(PostParam.EXTRA_REPLY_REFRESH_TID, tid)"));
        assertTrue(commentSource.contains("parentFragmentManager.setFragmentResult(key, replyResult)"));
        assertTrue(commentSource.contains("dismiss()"));
    }

    @Test
    public void failedReplyDoesNotPublishResult() throws Exception {
        Path main = mainJava();

        String postVmSource = Files.readString(main.resolve("gov/anzong/androidnga/ui/post/TopicPostViewModel.kt"));
        int submitStart = postVmSource.lastIndexOf("fun submitPost(");
        assertTrue("TopicPostViewModel must declare submitPost", submitStart >= 0);
        int failureStart = postVmSource.indexOf("}.onFailure {", submitStart);
        assertTrue("submitPost must handle failure branch", failureStart > submitStart);
        int clearedStart = postVmSource.indexOf("override fun onCleared()", failureStart);
        assertTrue("onCleared must follow submitPost", clearedStart > failureStart);
        String failureBranch = postVmSource.substring(failureStart, clearedStart);
        assertTrue(failureBranch.contains("isSending = false"));
        assertTrue(failureBranch.contains("_events.tryEmit(TopicPostEvent.ShowMessage(message, isError = true))"));
        assertFalse("Failed submit must never emit PostSucceeded", failureBranch.contains("TopicPostEvent.PostSucceeded"));

        String commentSource = Files.readString(main.resolve("sp/phone/ui/fragment/dialog/PostCommentDialogFragment.kt"));
        int callbackStart = commentSource.indexOf("override fun OnPostCommentFinished(");
        assertTrue(callbackStart >= 0);
        int successGuard = commentSource.indexOf("if (activity != null && success)", callbackStart);
        assertTrue(successGuard > callbackStart);
        int publishResult = commentSource.indexOf("parentFragmentManager.setFragmentResult(key, replyResult)", callbackStart);
        int dismissCall = commentSource.indexOf("dismiss()", callbackStart);
        assertTrue("Comment result publication must be guarded by success", publishResult > successGuard);
        assertTrue("Comment dialog dismissal must be guarded by success", dismissCall > successGuard);
    }
}
