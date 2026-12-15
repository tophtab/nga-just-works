package sp.phone.view.editor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Editable UTF-16 text plus ranges. Only matched forum tags are projected out of the text. */
public final class PostBody {
    private static final Pattern TOKEN = Pattern.compile(
            "\\[(/?)(b|i|u|del|quote|url|collapse|color|size|code|img|uid|pid|tid)(=[^\\[\\]\\r\\n]*)?]",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTRIBUTION = Pattern.compile(
            "\\s*(?:Post\\s+by|发表者|发布者|作者)\\s+[^\\r\\n]*?\\(\\d{4}-\\d{2}-\\d{2}[^)]*\\)\\s*[:：]?\\s*\\[/b]",
            Pattern.CASE_INSENSITIVE);
    private final StringBuilder text = new StringBuilder();
    private final List<Mark> marks = new ArrayList<>();

    public static final class Mark {
        public final String open, close, kind;
        public int start, end;
        // Source order keeps zero-width metadata lossless at shared display boundaries.
        private int sourceOpen = -1, sourceClose = -1;
        private boolean emptySource;

        Mark(String open, String close, int start, int end) {
            this.open = open;
            this.close = close;
            kind = close.substring(2, close.length() - 1).toLowerCase(Locale.ROOT);
            this.start = start;
            this.end = end;
        }
    }

    public static PostBody parse(String source) {
        return parse(source, false);
    }

    /** Hide matched empty metadata only for the Miuix projection; retain its source atoms. */
    public static PostBody parse(String source, boolean hideEmptyMetadata) {
        PostBody body = new PostBody();
        Matcher matcher = TOKEN.matcher(source);
        List<Mark> stack = new ArrayList<>();
        TreeMap<Integer, Mark> pairs = new TreeMap<>();
        while (matcher.find()) {
            String kind = matcher.group(2).toLowerCase(Locale.ROOT);
            boolean closing = !matcher.group(1).isEmpty();
            String arg = matcher.group(3);
            if (!closing) {
                // Opaque payloads may contain literal brackets. Keep image and code source
                // for the media decorator and never parse a nickname as nested markup.
                if (kind.equals("img") || kind.equals("code") || kind.equals("uid")
                        || kind.equals("pid") || kind.equals("tid")) {
                    int start = matcher.start(), inside = matcher.end();
                    String end = "[/" + kind + "]";
                    while (matcher.find()) {
                        if (!matcher.group().equalsIgnoreCase(end)) continue;
                        if (kind.equals("img") || kind.equals("code") || arg == null
                                || !arg.matches("=-?[0-9]{1,50}(?:,[0-9]{1,50},[0-9]{1,50})?")
                                || (matcher.start() == inside && !hideEmptyMetadata)) break;
                        // Only hide a repeated introduction immediately inside a reply header.
                        if (kind.equals("pid") && !stack.isEmpty()) {
                            Mark bold = stack.get(stack.size() - 1);
                            if (bold.kind.equals("b") && start - bold.end <= 20
                                    && source.substring(bold.end, start).matches("(?i)(?:回复|回应|Reply\\s+to)\\s*")
                                    && source.substring(inside, matcher.start()).matches("(?i)回复|Reply")
                                    && ATTRIBUTION.matcher(source).region(matcher.end(), source.length()).lookingAt()) {
                                start = bold.end;
                            }
                        }
                        Mark link = new Mark(source.substring(start, inside), matcher.group(), start, matcher.start());
                        pairs.put(start, link);
                        pairs.put(link.end, link);
                        break;
                    }
                    continue;
                }
                if (kind.equals("size")) {
                    if (arg == null || !arg.matches("=[1-9][0-9]{0,2}%?")) continue;
                } else if (kind.equals("color")) {
                    if (arg == null || !arg.matches("=(?:[a-zA-Z]+|#[0-9a-fA-F]{6})")) continue;
                } else if (arg != null && !kind.equals("url") && !kind.equals("collapse")) continue;
                stack.add(new Mark(matcher.group(), "[/" + kind + "]", matcher.start(), matcher.end()));
            } else if (arg == null && !stack.isEmpty()) {
                Mark top = stack.get(stack.size() - 1);
                if (!top.kind.equals(kind)) {
                    stack.clear(); // Keep malformed, crossed tags visible for source correction.
                    continue;
                }
                stack.remove(stack.size() - 1);
                if (top.end == matcher.start() && !hideEmptyMetadata) continue;
                Mark pair = new Mark(top.open, matcher.group(), top.start, matcher.start());
                pairs.put(pair.start, pair);
                pairs.put(pair.end, pair);
            }
        }
        int cursor = 0;
        for (int position : pairs.keySet()) {
            Mark pair = pairs.get(position);
            body.text.append(source, cursor, position);
            if (position == pair.end) {
                pair.end = body.text.length();
                pair.emptySource = pair.start == pair.end;
                cursor = position + pair.close.length();
            } else {
                pair.sourceOpen = pair.start;
                pair.sourceClose = pair.end;
                pair.start = body.text.length();
                body.marks.add(pair);
                cursor = position + pair.open.length();
            }
        }
        body.text.append(source, cursor, source.length());
        return body;
    }

    public String text() { return text.toString(); }

    public List<Mark> marks() { return marks; }

    // A collapsed selection affects future input only. Keep an explicit OFF choice too,
    // so the preceding run does not immediately re-apply a style the user just disabled.
    private final List<Mark> typing = new ArrayList<>();
    private int typingAt = -1;

    public void moveCursor(int anchor, int focus) {
        if (anchor != typingAt || anchor != focus) clearTyping();
    }

    private void clearTyping() {
        typing.clear();
        typingAt = -1;
    }

    private static boolean inherits(Mark m, int at) {
        return m.start < at && (m.end > at || (m.end == at && !m.kind.equals("quote")
                && !m.kind.equals("collapse") && !m.kind.equals("url")
                && !m.kind.equals("pid") && !m.kind.equals("tid") && !m.kind.equals("uid")));
    }

    public void replace(int start, int removed, String inserted) {
        int end = start + removed;
        int added = inserted.length();
        int delta = added - removed;
        boolean useTyping = typingAt == start && removed == 0;
        boolean composing = removed > 0 && added > 0 && typingAt == end
                && typing.stream().allMatch(m -> m.start <= start && m.end >= end);
        List<Mark> right = new ArrayList<>();
        for (Mark m : marks) {
            if (m.emptySource) {
                if (removed > 0 && m.start > start && m.start < end) {
                    m.emptySource = false;
                } else if (m.start > start && m.start >= end) {
                    m.start += delta;
                    m.end += delta;
                }
                continue;
            }
            boolean apply = removed == 0 ? (useTyping ? typing.contains(m) : inherits(m, start))
                    : m.start <= start && m.end >= end;
            if (apply) {
                m.end += delta;
            } else if (m.start >= end) {
                m.start += delta;
                m.end += delta;
            } else if (m.end > start) {
                if (m.end > end) right.add(new Mark(m.open, m.close, start + added, m.end + delta));
                m.end = start;
            }
        }
        marks.removeIf(m -> m.end < m.start || (m.end == m.start && !m.emptySource));
        marks.addAll(right);
        if (useTyping && added > 0) {
            for (Mark style : typing) {
                if (!marks.contains(style)) {
                    style.start = start;
                    style.end = start + added;
                    marks.add(style);
                }
            }
            typingAt = start + added;
        } else if (composing) {
            typingAt = start + added;
        } else clearTyping();
        text.replace(start, end, inserted);
    }

    public void format(int anchor, int focus, String open, String close) {
        int start = Math.min(anchor, focus), end = Math.max(anchor, focus);
        Mark style = new Mark(open, close, start, end);
        moveCursor(anchor, focus);
        if (start == end) {
            if (typingAt != start) {
                for (Mark m : marks) if (inherits(m, start)) typing.add(m);
                typingAt = start;
            }
            setStyle(typing, style, true);
            return;
        }
        setStyle(marks, style, false);
    }

    private static void setStyle(List<Mark> ranges, Mark style, boolean cursor) {
        boolean remove = false;
        List<Mark> outside = new ArrayList<>();
        for (int i = ranges.size() - 1; i >= 0; i--) {
            Mark old = ranges.get(i);
            if (old.emptySource) continue;
            if (!old.kind.equals(style.kind)) continue;
            if (!cursor && (old.start >= style.end || old.end <= style.start)) continue;
            if (old.open.equalsIgnoreCase(style.open)
                    && (cursor || (old.start <= style.start && old.end >= style.end))) remove = true;
            ranges.remove(i);
            if (!cursor) {
                if (old.start < style.start) outside.add(new Mark(old.open, old.close, old.start, style.start));
                if (old.end > style.end) outside.add(new Mark(old.open, old.close, style.end, old.end));
            }
        }
        ranges.addAll(outside);
        if (!remove) ranges.add(style);
    }

    /** A crossing selection closes the inner tag temporarily, then reopens it after the outer one. */
    private Encoded encode() {
        Encoded result = new Encoded();
        TreeMap<Integer, List<Mark>> events = new TreeMap<>();
        for (Mark m : marks) {
            if (m.end < m.start) continue;
            events.computeIfAbsent(m.start, ignored -> new ArrayList<>()).add(m);
            events.computeIfAbsent(m.end, ignored -> new ArrayList<>());
        }
        List<Mark> active = new ArrayList<>();
        int cursor = 0;
        for (int pos : events.keySet()) {
            result.source.append(text, cursor, pos);
            int before = result.source.length();
            List<Tag> tags = new ArrayList<>();
            List<Tag> emptyTags = new ArrayList<>();
            int stop = 0;
            while (stop < active.size() && active.get(stop).end > pos) stop++;
            for (int i = active.size() - 1; i >= stop; --i) {
                Mark mark = active.get(i);
                tags.add(new Tag(mark.close, mark.sourceClose));
            }
            active.removeIf(m -> m.end <= pos);
            for (int i = stop; i < active.size(); i++) {
                Mark mark = active.get(i);
                tags.add(new Tag(mark.open, mark.sourceOpen));
            }
            List<Mark> newMarks = events.get(pos);
            newMarks.sort(Comparator.comparingInt((Mark m) -> m.end).reversed());
            for (Mark m : newMarks) {
                if (m.start == m.end) {
                    emptyTags.add(new Tag(m.open, m.sourceOpen));
                    emptyTags.add(new Tag(m.close, m.sourceClose));
                    continue;
                }
                tags.add(new Tag(m.open, m.sourceOpen));
                active.add(m);
            }
            // Empty headers may precede a child's open or sit just before a parent's close.
            // They share one display offset, so merge their original source order explicitly.
            emptyTags.sort(Comparator.comparingInt(tag -> tag.order));
            int empty = 0;
            for (Tag tag : tags) {
                // A new format opens at the source-selection's right edge: existing empty
                // metadata precedes it. New closes stay before trailing empty source atoms.
                if (tag.order < 0 && !tag.text.startsWith("[/")) {
                    while (empty < emptyTags.size()) result.source.append(emptyTags.get(empty++).text);
                }
                while (empty < emptyTags.size() && tag.order >= 0
                        && emptyTags.get(empty).order < tag.order) {
                    result.source.append(emptyTags.get(empty++).text);
                }
                result.source.append(tag.text);
            }
            while (empty < emptyTags.size()) result.source.append(emptyTags.get(empty++).text);
            result.tags.add(new int[]{pos, result.source.length() - before});
            cursor = pos;
        }
        result.source.append(text, cursor, text.length());
        return result;
    }

    private static final class Encoded {
        final StringBuilder source = new StringBuilder();
        final List<int[]> tags = new ArrayList<>();
    }

    private static final class Tag {
        final String text;
        final int order;
        Tag(String text, int order) { this.text = text; this.order = order; }
    }

    public String source() { return encode().source.toString(); }

    public int toSource(int offset, boolean right) {
        int result = offset;
        for (int[] tag : encode().tags) {
            if (tag[0] > offset || (tag[0] == offset && !right)) break;
            result += tag[1];
        }
        return result;
    }

    public int toDisplay(int offset) {
        int result = offset;
        for (int[] tag : encode().tags) {
            if (tag[0] >= result) break;
            result = Math.max(tag[0], result - tag[1]);
        }
        return result;
    }
}