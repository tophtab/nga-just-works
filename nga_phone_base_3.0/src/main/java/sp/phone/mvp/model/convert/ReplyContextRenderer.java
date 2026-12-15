package sp.phone.mvp.model.convert;

import com.alibaba.fastjson2.JSONObject;

import java.util.ArrayList;
import java.util.List;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.Utils;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.common.util.NgaImageHost;
import gov.anzong.androidnga.core.data.HtmlData;
import gov.anzong.androidnga.core.decode.ForumDecoder;
import sp.phone.common.PhoneConfiguration;
import sp.phone.common.UserManagerImpl;
import sp.phone.http.bean.ThreadData;
import sp.phone.http.bean.ThreadRowInfo;
import sp.phone.mvp.model.thread.ArticleErrors;
import sp.phone.mvp.model.thread.ArticleRowPresentation;
import sp.phone.mvp.model.thread.ArticleSourceText;
import sp.phone.replycontext.ReplyContextBody;
import sp.phone.replycontext.ReplyHeaderReference.Target;
import sp.phone.theme.ThemeManager;

/** Exact parent selection and the existing body decoder; no invented attribution/editable quote. */
public final class ReplyContextRenderer {
    private ReplyContextRenderer() { }

    public static boolean hasExactRow(ThreadData page, Target target) {
        if (!sameThread(page, target) || page.getRowList() == null) return false;
        for (ThreadRowInfo row : page.getRowList()) if (matches(page, row, target)) return true;
        return false;
    }

    public static ThreadRowInfo find(ThreadData page, Target target) {
        if (!sameThread(page, target) || page.getRowList() == null) return null;
        ThreadRowInfo found = null;
        int matches = 0;
        for (ThreadRowInfo row : page.getRowList()) if (matches(page, row, target)) { found = row; matches++; }
        if (matches != 1 || !ArticleRowPresentation.isPost(found)
                || target.pid == 0 && (!ArticleRowPresentation.hasFloor(found) || found.getLou() != 0)) return null;
        return found;
    }

    private static boolean sameThread(ThreadData page, Target target) {
        return page != null && target != null
                && (page.getPagingInfo() == null || page.getPagingInfo().resolvedTid == target.tid)
                && (page.getThreadInfo() == null || page.getThreadInfo().getTid() == target.tid);
    }
    private static boolean matches(ThreadData page, ThreadRowInfo row, Target target) {
        return row != null && (row.getTid() == target.tid && row.getPid() == target.pid
                || row.getTid() == 0 && row.getPid() == target.pid
                && (page.getPagingInfo() != null || page.getThreadInfo() != null));
    }

    public static ReplyContextBody render(ThreadData parentPage, ThreadRowInfo parent, Target target) {
        if (parent == null || find(parentPage, target) != parent || !ArticleRowPresentation.hasSource(parent)
                || parent.getContent().trim().isEmpty() || parent.get_isInBlackList()
                || parent.getPresentation() != null && !parent.getPresentation().supplementalContentAvailable
                || parent.getAuthorid() > 0 && UserManagerImpl.getInstance().checkBlackList(String.valueOf(parent.getAuthorid()))) return null;
        // A display-only HtmlData uses the parent's own identity/attachments and normal decoder options.
        // No title/signature/comments/vote are projected as if they were this child's quote text.
        HtmlData data = new HtmlData(ArticleSourceText.renderBody(parent));
        data.setAttachmentsPrefix(attachmentsPrefix(parentPage));
        data.setDarkMode(ThemeManager.getInstance().isNightMode());
        data.setMiuixStyle(ThemeManager.getInstance().isMiuixStyle());
        data.setTextSize(PhoneConfiguration.getInstance().getTopicContentSize());
        data.setEmotionSize(PhoneConfiguration.getInstance().getEmoticonSize());
        data.setShowImage(PhoneConfiguration.getInstance().isImageLoadEnabled());
        data.setNGAHost(Utils.getNGAHost());
        data.pid = String.valueOf(parent.getPid());
        data.tid = String.valueOf(target.tid); // Exact row TID or explicitly validated response TID.
        data.uid = String.valueOf(parent.getAuthorid());
        if (parent.getAttachs() != null) data.setAttachmentList(ArticleConvertFactory.buildAttachmentData(parent.getAttachs()));
        List<String> images = new ArrayList<>();
        String html = ForumDecoder.decode(data.getRawData(), data, images);
        if (html == null || html.trim().isEmpty()) return null;
        return new ReplyContextBody(target, html, images,
                ContextUtils.getContext().getString(target.pid == 0
                        ? R.string.reply_context_topic_source : R.string.reply_context_parent_source));
    }

    private static String attachmentsPrefix(ThreadData parentPage) {
        if (parentPage.getRawData() != null) {
            try {
                JSONObject root = ArticleErrors.json(parentPage.getRawData());
                JSONObject data = root.getJSONObject("data");
                return ArticleConvertFactory.resolveAttachmentsPrefix(data == null ? root : data);
            } catch (RuntimeException ignored) { /* No raw response/credential text in diagnostics. */ }
        }
        return NgaImageHost.attachmentsPrefix(null);
    }
}
