package sp.phone.replycontext;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds missing-body direct replies only. It never rewrites source or scans a quote tree. */
public final class ReplyHeaderReference {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE;
    private static final String NUMBER = "(?:0|[1-9][0-9]{0,9})";
    private static final String ADDRESS = "(?:\\[pid=" + NUMBER + "(?:," + NUMBER + "," + NUMBER
            + ")?\\](?:Reply|回复)\\[/pid\\]|\\[tid=" + NUMBER + "\\](?:Topic|主题)\\[/tid\\])";
    private static final String UID = "\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\]";
    private static final Pattern HEADER = Pattern.compile("\\A(?:(?:Reply\\s+to|回复|回应)\\s*(" + ADDRESS
            + ")\\s*)?(?:Post\\s*by|发表者|发布者|作者)\\s+([\\s\\S]+?)\\s+\\("
            + "\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?\\)\\s*[:：]?\\s*\\z", FLAGS);
    private static final Pattern OPEN_BOLD = Pattern.compile("(?:\\[b\\]|<b>)", FLAGS);
    private static final Pattern UID_CLOSE = Pattern.compile("\\[/uid\\]", FLAGS);
    private static final Pattern HEADER_DELIMITER = Pattern.compile("(\\[uid=-?\\d{1,50}\\])|\\[/?(?:quote|b)\\]|</?b>", FLAGS);
    private static final Pattern UID_NAME = Pattern.compile(UID, FLAGS);
    private static final Pattern UNSAFE_AUTHOR = Pattern.compile("\\[/?(?:quote|b|uid)(?:=|\\])|</?b>", FLAGS);
    private static final int MAX_HEADER_CHARS = 8192;
    private static final Pattern TARGET = Pattern.compile(ADDRESS, FLAGS);
    private static final Pattern PID = Pattern.compile("\\[pid=(" + NUMBER + ")(?:,(" + NUMBER + "),(" + NUMBER + "))?\\].*", FLAGS);
    private static final Pattern TID = Pattern.compile("\\[tid=(" + NUMBER + ")\\].*", FLAGS);
    private static final Pattern BREAK = Pattern.compile("<br[\\t\\n\\r\\f ]*/?>", FLAGS);
    private static final Pattern EXISTING_QUOTE = Pattern.compile("\\[/?quote\\]|<blockquote\\b|<div\\b[^>]*\\bclass\\s*=\\s*['\"][^'\"]*\\bquote\\b", FLAGS);
    private static final int MAX_SOURCE_CHARS = 1024 * 1024;

    private ReplyHeaderReference() { }

    /** The page hint is cache-ordering evidence only, never a guessed parent floor/page request. */
    public static final class Target {
        public final int tid;
        public final int pid;
        public final int pageHint;
        public Target(int tid, int pid, int pageHint) {
            if (tid <= 0 || pid < 0 || pageHint <= 0) throw new IllegalArgumentException("Invalid reply target");
            this.tid = tid; this.pid = pid; this.pageHint = pageHint;
        }
        @Override public boolean equals(Object other) {
            return other instanceof Target && tid == ((Target) other).tid && pid == ((Target) other).pid;
        }
        @Override public int hashCode() { return Objects.hash(tid, pid); }
    }

    public static Target find(String source, int childTid, int childPid) {
        if (source == null || source.length() > MAX_SOURCE_CHARS || childTid <= 0 || childPid < 0) return null;
        int start = boundary(source, 0);
        boolean quoted = token(source, start, "[quote]");
        String outer = null;
        if (quoted) {
            start = boundary(source, start + "[quote]".length());
            Matcher address = TARGET.matcher(source).region(start, source.length());
            if (address.lookingAt()) { outer = address.group(); start = boundary(source, address.end()); }
        }
        BoldHeader bold = boldAt(source, start);
        if (bold == null) return null;
        Matcher header = HEADER.matcher(bold.text);
        if (!header.matches() || UNSAFE_AUTHOR.matcher(UID_NAME.matcher(header.group(2)).replaceAll("")).find()) return null;
        Target inner = address(header.group(1), childTid);
        Target target = outer == null ? inner : address(outer, childTid);
        if (target == null || inner != null && !target.equals(inner)
                || target.tid == childTid && target.pid == childPid) return null;
        int end = boundary(source, bold.end);
        if (quoted) {
            // Any token before the matching immediate end is already an actual quote body.
            if (!token(source, end, "[/quote]")) return null;
            end += "[/quote]".length();
        }
        // Conservative: don't repeat any explicit quote the server already supplied in this reply.
        if (EXISTING_QUOTE.matcher(source).region(end, source.length()).find()) return null;
        return target;
    }

    /** Flat bounded token scan: malformed long metadata cannot consume the Java regex stack. */
    private static BoldHeader boldAt(String source, int start) {
        int limit = Math.min(source.length(), start + MAX_HEADER_CHARS);
        Matcher opening = OPEN_BOLD.matcher(source).region(start, limit);
        if (!opening.lookingAt()) return null;
        int textStart = opening.end();
        String close = opening.group().charAt(0) == '[' ? "[/b]" : "</b>";
        Matcher tokens = HEADER_DELIMITER.matcher(source).region(textStart, limit);
        while (tokens.find()) {
            if (tokens.group(1) != null) {
                Matcher uidEnd = UID_CLOSE.matcher(source).region(tokens.end(), limit);
                if (!uidEnd.find()) return null;
                tokens.region(uidEnd.end(), limit);
            } else if (tokens.group().equalsIgnoreCase(close)) {
                return new BoldHeader(source.substring(textStart, tokens.start()), tokens.end());
            } else return null;
        }
        return null;
    }
    private static final class BoldHeader {
        final String text; final int end;
        BoldHeader(String text, int end) { this.text = text; this.end = end; }
    }

    private static Target address(String value, int childTid) {
        if (value == null) return null;
        Matcher pid = PID.matcher(value);
        Matcher tid = TID.matcher(value);
        try {
            if (pid.matches()) {
                int id = Integer.parseInt(pid.group(1));
                int topic = pid.group(2) == null ? childTid : Integer.parseInt(pid.group(2));
                int page = pid.group(3) == null ? 1 : Integer.parseInt(pid.group(3));
                return topic > 0 && page > 0 ? new Target(topic, id, page) : null;
            }
            if (tid.matches()) {
                int topic = Integer.parseInt(tid.group(1));
                return topic > 0 ? new Target(topic, 0, 1) : null;
            }
        } catch (NumberFormatException ignored) { /* Literal invalid values are not repaired. */ }
        return null;
    }

    private static int boundary(String source, int cursor) {
        while (cursor < source.length()) {
            if (Character.isWhitespace(source.charAt(cursor))) { cursor++; continue; }
            Matcher br = BREAK.matcher(source).region(cursor, source.length());
            if (!br.lookingAt()) break;
            cursor = br.end();
        }
        return cursor;
    }
    private static boolean token(String source, int offset, String token) {
        return source.regionMatches(true, offset, token, 0, token.length());
    }
}
