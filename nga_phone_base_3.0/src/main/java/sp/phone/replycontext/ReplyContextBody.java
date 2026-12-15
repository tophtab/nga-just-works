package sp.phone.replycontext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Display-only fragment and image-index copy; never assigned to a ThreadRowInfo or its cache. */
public final class ReplyContextBody {
    public final ReplyHeaderReference.Target target;
    private final String fragment;
    private final String fallbackLabel;
    private final List<String> images;
    private static final Pattern BODY = Pattern.compile("<body\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BODY_END = Pattern.compile("</body\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern DIV = Pattern.compile("</?div\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BREAK = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLASS = Pattern.compile("\\bclass\\s*=\\s*(['\"])(.*?)\\1", Pattern.CASE_INSENSITIVE);
    private static final String MARKER = "data-nga-reply-context";

    public ReplyContextBody(ReplyHeaderReference.Target target, String html, List<String> images, String label) {
        if (target == null || html == null || html.trim().isEmpty()) throw new IllegalArgumentException("Missing parent body");
        this.target = target;
        this.images = Collections.unmodifiableList(new ArrayList<>(images == null ? Collections.emptyList() : images));
        fallbackLabel = escape(label);
        fragment = "<div class='reply-context-body' " + MARKER + "='true'>" + html + "</div>";
    }

    /** Insert inside the decoded reply card. Leave the child prose and its links outside it. */
    public String attachTo(String original) {
        if (original == null || original.contains(MARKER)) return original;
        Matcher body = BODY.matcher(original);
        if (!body.find()) return original;
        Matcher end = BODY_END.matcher(original).region(body.end(), original.length());
        if (!end.find()) return original;
        int limit = end.start();
        int start = skipSpacing(original, body.end(), limit);
        Matcher tags = DIV.matcher(original).region(start, limit);
        if (tags.lookingAt() && hasClass(tags.group(), "title")) {
            if (!moveToClosingDiv(tags)) return original;
            start = skipSpacing(original, tags.end(), limit);
            tags.region(start, limit);
        }
        if (tags.lookingAt() && hasClass(tags.group(), "quote")) {
            // ReplyHeaderReference only admits empty quotes. Both appearances keep the
            // entire attribution here, including a possible link before the author.
            if (!moveToClosingDiv(tags)) return original;
            int insertion = tags.start();
            return original.substring(0, insertion) + fragment + original.substring(insertion);
        }
        // Classic renders a direct reply to the topic as a bold byline without an outer div.
        String header;
        int after = start;
        if (original.startsWith("<b>Reply to ", start)) {
            int close = original.indexOf("</b>", start);
            if (close < 0 || close >= limit) return original;
            after = close + 4;
            header = original.substring(start, after);
        } else {
            header = "<span class='reply-context-source'>" + fallbackLabel + "</span>";
        }
        return original.substring(0, start) + "<div class='quote'>" + header + fragment + "</div>"
                + original.substring(after);
    }

    public List<String> imageUrls(List<String> original) {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        if (original != null) values.addAll(original);
        values.addAll(images);
        values.remove(null);
        return Collections.unmodifiableList(new ArrayList<>(values));
    }


    private static int skipSpacing(String html, int cursor, int end) {
        Matcher lineBreak = BREAK.matcher(html);
        while (cursor < end) {
            if (Character.isWhitespace(html.charAt(cursor))) cursor++;
            else if (lineBreak.region(cursor, end).lookingAt()) cursor = lineBreak.end();
            else break;
        }
        return cursor;
    }

    private static boolean hasClass(String tag, String name) {
        Matcher classes = CLASS.matcher(tag);
        if (classes.find()) for (String value : classes.group(2).split("\\s+")) {
            if (value.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private static boolean moveToClosingDiv(Matcher tags) {
        int depth = 1;
        while (tags.find()) {
            if (tags.group().startsWith("</")) depth--; else depth++;
            if (depth == 0) return true;
        }
        return false;
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;");
    }
}
