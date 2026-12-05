package gov.anzong.androidnga.core.corebuild;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import gov.anzong.androidnga.common.util.FileUtils;
import gov.anzong.androidnga.core.data.CommentData;
import gov.anzong.androidnga.core.data.HtmlData;
import gov.anzong.androidnga.core.decode.ForumDecoder;
import gov.anzong.androidnga.core.decode.MiuixPostMetadata;

/**
 * Created by Justwen on 2018/8/28.
 */
public class HtmlCommentBuilder implements IHtmlBuild {

    private volatile static String sFormattedHtml;
    private static final Pattern REPLY_HEADER = Pattern.compile(
            "\\A\\[b\\]Reply to \\[pid=\\d+,\\d+,\\d+\\]Reply\\[/pid\\][\\s\\S]*?\\[/b\\]",
            Pattern.CASE_INSENSITIVE);

    static String stripReplyHeader(String content) {
        if (content == null) return "";
        Matcher header = REPLY_HEADER.matcher(content);
        return header.find() ? content.substring(header.end()) : content;
    }

    private static String stripMiuixReplyHeader(String content) {
        return MiuixPostMetadata.stripLeadingCommentReplyHeader(content);
    }


    private static String getFormattedHtml() {
        if (sFormattedHtml == null) {
            sFormattedHtml = FileUtils.readAssetToString("html/html_comment_template.html");
        }
        return sFormattedHtml;
    }

    @Override
    public CharSequence build(HtmlData htmlData) {

        if (htmlData.getCommentList() == null || htmlData.getCommentList().isEmpty()) {
            return "";
        }
        if (htmlData.isMiuixStyle()) return buildMiuixComments(htmlData);
        StringBuilder ret = new StringBuilder();
        for (CommentData comment : htmlData.getCommentList()) {
            String author = comment.getAuthor();
            String avatarUrl = comment.getAvatarUrl(); //FunctionUtils.parseAvatarUrl(comment.getJs_escap_avatar());
            if (avatarUrl == null || avatarUrl.isEmpty()) {
                avatarUrl = "file:///android_asset/default_avatar.png";
            }
            String content = stripReplyHeader(comment.getContent());
            String time = '(' + comment.getPostTime() + ')';
            content = ForumDecoder.decode(content, htmlData, null);
            ret.append(String.format("<tr><td width='10%%'> <img class='circle' src='%s' />  <span style='font-weight:bold'>%s %s</span>%s</td></tr>",
                    avatarUrl, author, time, content));

        }

        String htmlText = getFormattedHtml();
        return String.format(htmlText, ret.toString());
    }

    private static String buildMiuixComments(HtmlData htmlData) {
        StringBuilder html = new StringBuilder("<div class='comment-list'><div class='comment-title'>贴条</div>");
        for (CommentData comment : htmlData.getCommentList()) {
            html.append("<div class='comment-card'><div class='comment-meta'><img class='circle comment-avatar' alt='' src='")
                    .append(MiuixPostMetadata.escapeText(safeAvatar(comment.getAvatarUrl())))
                    .append("'/><span class='post-meta-author'>")
                    .append(MiuixPostMetadata.escapeText(comment.getAuthor())).append("</span>");
            String time = comment.getPostTime();
            if (time != null && !time.isEmpty()) {
                html.append("<span class='post-meta-time'>(").append(MiuixPostMetadata.escapeText(time)).append(")</span>");
            }
            html.append("</div><div class='comment-content'>")
                    .append(ForumDecoder.decode(stripMiuixReplyHeader(comment.getContent()), htmlData, null))
                    .append("</div></div>");
        }
        return html.append("</div>").toString();
    }

    private static String safeAvatar(String source) {
        if (source != null) {
            try {
                URI uri = URI.create(source);
                if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                        && uri.getHost() != null && uri.getUserInfo() == null) return source;
            } catch (IllegalArgumentException ignored) { }
        }
        return "file:///android_asset/default_avatar.png";
    }
}
