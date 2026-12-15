package gov.anzong.androidnga.core.decode;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Presentation of complete NGA metadata headers only; ordinary post text stays in the legacy decoder. */
public final class MiuixPostMetadata {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE;
    private static final String TARGET = "(?:\\[pid=\\d{1,50}(?:,\\d{1,50},\\d{1,50})?\\](?:Reply|回复)\\[/pid\\]"
            + "|\\[tid=\\d{1,50}\\](?:Topic|主题)\\[/tid\\]|\\[(?:Topic|Reply|主题|回复)\\])";
    private static final String TIMESTAMP = "\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?";
    // Complete UID names are opaque; outside them, quote/bold boundaries must not consume later prose.
    private static final String HEADER_TEXT = "(?:(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])"
            + "|(?!(?:\\[/?(?:quote|b)\\]|</?b>|\\[uid=-?\\d{1,50}\\]))[\\s\\S])*?\\(" + TIMESTAMP + "\\)\\s*[:：]?\\s*";
    // Only the contiguous bare-BR/HTML-whitespace prefix after accepted metadata is structural.
    // Attributed/malformed BRs, entities and the first body token stop this scanner permanently.
    private static final Pattern BARE_HEADER_BREAK = Pattern.compile("<br[\\t\\n\\r\\f ]*/?>", FLAGS);
    private static final Pattern QUOTE_END = Pattern.compile("\\[/quote\\]", FLAGS);
    private static final String METADATA_ONLY_QUOTE = "<div class='quote post-meta-only' >";
    private static final Pattern METADATA_HEADER = Pattern.compile(
            "(?:(\\[quote\\]\\s*)(?:(" + TARGET + ")\\s*)?\\[b\\](" + HEADER_TEXT + ")\\[/b\\]"
                    + "|\\[b\\]((?:Reply\\s+to|回复|回应)\\s*" + HEADER_TEXT + ")\\[/b\\])", FLAGS);
    private static final Pattern HTML_REPLY_HEADER = Pattern.compile(
            "(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])"
                    + "|<b>((?:Reply\\s+to|回复|回应)\\s*" + TARGET + "\\s*(?:" + HEADER_TEXT + "|[^<]*?))</b>", FLAGS);
    private static final Pattern HEADER = Pattern.compile(
            "\\A(?:(?:Reply\\s+to|回复|回应)\\s*(?<target>" + TARGET + ")\\s*)?"
                    + "(?<by>Post\\s*by|发表者|发布者|作者)\\s+(?<author>[\\s\\S]+?)\\s+\\((?<time>" + TIMESTAMP + ")\\)\\s*[:：]?\\s*\\z", FLAGS);
    private static final Pattern UID = Pattern.compile("\\A\\[uid=(-?\\d{1,50})\\]([\\s\\S]*?)\\[/uid\\]\\z", FLAGS);
    private static final Pattern AUTHOR_ENTITY = Pattern.compile("&(amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);");
    private static final Pattern PID = Pattern.compile("\\[pid=(\\d+)(?:,(\\d+),(\\d+))?\\].*", FLAGS);
    private static final Pattern TID = Pattern.compile("\\[tid=(\\d+)\\].*", FLAGS);
    // Link coordinates must finish at their own opening tag. Wildcards here can
    // cross a PID-only tag and hide every intervening body character in href.
    // UID nickname contents are opaque, just as they are in metadata headers.
    private static final Pattern POST_LINK = Pattern.compile(
            "(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])"
                    + "|\\[pid=(?<pid>\\d{1,50})(?:,(?<replyTid>\\d{1,50}),(?<page>\\d{1,50}))?\\]"
                    + "(?<replyText>[^\\[\\]]*)\\[/pid\\]"
                    + "|\\[tid=(?<tid>\\d{1,50})\\](?<topicText>[^\\[\\]]*)\\[/tid\\]", FLAGS);
    private static final Pattern COLLAPSE_TAG = Pattern.compile("\\[collapse(?:=([^\\]]*))?\\]|\\[/collapse\\]", FLAGS);

    private MiuixPostMetadata() { }

    /** Normalize the bare HTML reply dialect only; UID nickname contents are opaque. */
    public static String normalizeReplyHeader(String source) {
        Matcher header = HTML_REPLY_HEADER.matcher(source);
        StringBuffer normalized = new StringBuffer();
        while (header.find()) {
            if (header.group(1) == null) continue; // Never reinterpret HTML-looking text inside a UID nickname.
            header.appendReplacement(normalized, Matcher.quoteReplacement("[b]" + header.group(1) + "[/b]"));
        }
        header.appendTail(normalized);
        return normalized.toString();
    }

    /** Protect the same complete attributions in classic without changing its quote layout or spacing. */
    static Prepared prepareClassic(String source, String host) {
        Prepared prepared = new Prepared(source);
        String safeHost = safeForumHost(host);
        Matcher candidate = METADATA_HEADER.matcher(source);
        StringBuffer result = new StringBuffer();
        while (candidate.find()) {
            boolean quoted = candidate.group(1) != null;
            String text = candidate.group(quoted ? 3 : 4);
            String outerTarget = quoted ? candidate.group(2) : null;
            Matcher header = recognizedHeader(text, outerTarget);
            if (header == null) continue;
            String target = outerTarget == null ? header.group("target") : outerTarget;
            String attribution = header.group("by") + " " + classicAuthor(header.group("author"), safeHost)
                    + escapeText(text.substring(header.end("author")));
            String reply = target == null ? "" : classicTarget(target, safeHost) + " ";
            String formatted = "<b>" + (isTopic(target) ? "Reply to " : "") + reply + attribution + "</b>";
            String html = quoted ? reply + "<b>" + attribution + "</b>"
                    : isTopic(target) ? formatted : "<div class='quote' >" + formatted + "</div>";
            String replacement = (quoted ? candidate.group(1) : "") + prepared.protect(html);
            candidate.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        candidate.appendTail(result);
        prepared.content = result.toString();
        return prepared;
    }

    private static String classicAuthor(String source, String host) {
        Matcher uid = UID.matcher(source);
        boolean hasUid = uid.matches();
        boolean bracketed = source.startsWith("[") && source.endsWith("]");
        String name = authorName(hasUid ? uid.group(2) : bracketed ? source.substring(1, source.length() - 1) : source);
        boolean anonymous = hasUid && (uid.group(1).startsWith("-") || uid.group(1).matches("0+"));
        if (host == null || anonymous || bracketed && !hasUid) return displayText(name);
        return classicLink(host + "nuke.php?func=ucp&username=" + encodeUsername(name), name);
    }

    private static String classicTarget(String source, String host) {
        Matcher pid = PID.matcher(source);
        Matcher tid = TID.matcher(source);
        String path = null;
        if (pid.matches()) path = pid.group(2) == null ? "read.php?pid=" + pid.group(1)
                : "read.php?searchpost=1&pid=" + pid.group(1) + "&tid=" + pid.group(2);
        else if (tid.matches()) path = "read.php?tid=" + tid.group(1);
        String label = isTopic(source) ? "Topic" : "Reply";
        return host == null || path == null ? "[" + label + "]" : classicLink(host + path, label);
    }

    private static String classicLink(String href, String text) {
        // Keep classic's raw query separators; quote delimiters and nickname BBCode are still escaped.
        return "<a href='" + href.replace("'", "&#39;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;")
                + "' style='font-weight: bold;color:#3181f4'>[" + displayText(text) + "]</a>";
    }

    /** Decode bare targets without borrowing coordinates/body from a later tag. */
    static String preparePostLinks(String source, Prepared prepared, String host) {
        String safeHost = safeForumHost(host);
        Matcher link = POST_LINK.matcher(source);
        StringBuffer result = new StringBuffer();
        while (link.find()) {
            String pid = link.group("pid");
            String tid = link.group("tid");
            if (pid == null && tid == null) continue; // An opaque UID nickname.
            String text = link.group(pid == null ? "topicText" : "replyText");
            if (text.isEmpty()) text = pid == null ? "Topic" : "Reply";
            String replyTid = link.group("replyTid");
            String path = pid == null ? "read.php?tid=" + tid
                    : replyTid == null ? "read.php?pid=" + pid
                    : "read.php?searchpost=1&pid=" + pid + "&tid=" + replyTid;
            // Labels are encoded source, unlike semantic row.author values.
            String name = authorName(text);
            String html = safeHost == null ? "[" + displayText(name) + "]" : classicLink(safeHost + path, name);
            link.appendReplacement(result, Matcher.quoteReplacement(prepared.protect(html)));
        }
        link.appendTail(result);
        return result.toString();
    }

    static Prepared prepare(String source, String host) {
        Prepared prepared = new Prepared(source);
        String safeHost = safeForumHost(host);
        // Recognize the containing header first, never a quoted/reply-like header inside its UID name.
        Matcher candidate = METADATA_HEADER.matcher(source);
        StringBuilder result = new StringBuilder(source.length());
        int cursor = 0;
        while (candidate.find()) {
            boolean quoted = candidate.group(1) != null;
            String header = renderHeader(candidate.group(quoted ? 3 : 4), quoted ? candidate.group(2) : null, safeHost);
            if (header != null) {
                HeaderBoundary boundary = scanStructuralHeaderBreaks(source, candidate.end());
                Matcher quoteEnd = quoted ? QUOTE_END.matcher(source).region(boundary.end, source.length()) : null;
                boolean metadataOnly = quoted && quoteEnd.lookingAt();
                String replacement;
                if (!quoted) {
                    replacement = prepared.protect(METADATA_ONLY_QUOTE + header + "</div>");
                } else if (metadataOnly) {
                    // Element-only-child also matches metadata followed by bare prose; only the
                    // renderer may mark a quote whose next token is its closing quote tag.
                    replacement = prepared.protect(METADATA_ONLY_QUOTE
                            + candidate.group(1).substring("[quote]".length()) + header);
                } else {
                    replacement = candidate.group(1) + prepared.protect(header);
                }
                replacement += boundary.whitespace;
                int end = boundary.end;
                if (metadataOnly && isLeadingContentBoundary(source, candidate.start())) {
                    // Only a leading attribution owns the outside separator. A nested quote
                    // after outer prose must not consume that prose's following paragraph BRs.
                    HeaderBoundary outside = scanStructuralHeaderBreaks(source, quoteEnd.end());
                    replacement += quoteEnd.group() + outside.whitespace;
                    end = outside.end;
                }
                result.append(source, cursor, candidate.start()).append(replacement);
                cursor = end;
            }
        }
        result.append(source, cursor, source.length());
        prepared.content = prepareCollapses(result.toString(), prepared);
        return prepared;
    }

    /** Call only at an accepted metadata boundary; leave all BRs after the first body token intact. */
    public static String consumeStructuralHeaderBreak(String source) {
        HeaderBoundary boundary = scanStructuralHeaderBreaks(source, 0);
        return boundary.whitespace + source.substring(boundary.end);
    }

    /** Miuix comment metadata replaces only a complete leading numeric-PID reply header. */
    public static String stripLeadingCommentReplyHeader(String source) {
        if (source == null) return "";
        Matcher candidate = METADATA_HEADER.matcher(source);
        if (!candidate.lookingAt() || candidate.group(1) != null) return source;
        Matcher header = recognizedHeader(candidate.group(4), null);
        if (header == null || header.group("target") == null) return source;
        Matcher pid = PID.matcher(header.group("target"));
        // Keep the legacy comment target scope (PID/TID/floor triplet), not topic headers.
        if (!pid.matches() || pid.group(2) == null) return source;
        return consumeStructuralHeaderBreak(source.substring(candidate.end()));
    }

    private static HeaderBoundary scanStructuralHeaderBreaks(String source, int start) {
        Matcher separator = BARE_HEADER_BREAK.matcher(source);
        StringBuilder whitespace = new StringBuilder();
        int cursor = start;
        while (cursor < source.length()) {
            char next = source.charAt(cursor);
            if (isHtmlWhitespace(next)) {
                whitespace.append(next);
                cursor++;
            } else if (separator.region(cursor, source.length()).lookingAt()) {
                cursor = separator.end();
            } else {
                break;
            }
        }
        return new HeaderBoundary(cursor, whitespace.toString());
    }

    private static boolean isHtmlWhitespace(char value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r' || value == '\f';
    }

    private static boolean isLeadingContentBoundary(String source, int end) {
        for (int i = 0; i < end; i++) if (!isHtmlWhitespace(source.charAt(i))) return false;
        return true;
    }

    private static final class HeaderBoundary {
        final int end;
        final String whitespace;

        HeaderBoundary(int end, String whitespace) {
            this.end = end;
            this.whitespace = whitespace;
        }
    }

    private static String prepareCollapses(String source, Prepared prepared) {
        // Pair only collapse tags, without parsing or changing their body. Unpaired tags retain the legacy fallback.
        Matcher tags = COLLAPSE_TAG.matcher(source);
        ArrayDeque<Integer> openings = new ArrayDeque<>();
        Set<Integer> paired = new HashSet<>();
        while (tags.find()) {
            if (!tags.group().equalsIgnoreCase("[/collapse]")) {
                openings.push(tags.start());
            } else if (!openings.isEmpty()) {
                paired.add(openings.pop());
                paired.add(tags.start());
            }
        }
        tags.reset();
        StringBuffer result = new StringBuffer();
        while (tags.find()) {
            if (!paired.contains(tags.start())) continue;
            String html;
            if (tags.group().equalsIgnoreCase("[/collapse]")) {
                html = "</div></div>";
            } else {
                String title = tags.group(1);
                html = "<div class='collapse-block'><button type='button' class='attach-show collapse-show' onclick='toggleCollapse(this)'>点击显示内容"
                        + (title == null || title.isEmpty() ? "" : " : " + escapeText(title))
                        + "</button><div name='collapse' class='collapse' style='display:none'>";
            }
            tags.appendReplacement(result, Matcher.quoteReplacement(prepared.protect(html)));
        }
        tags.appendTail(result);
        return result.toString();
    }

    private static Matcher recognizedHeader(String source, String outerTarget) {
        Matcher header = HEADER.matcher(source);
        if (!header.matches() || (outerTarget != null && header.group("target") != null)) return null;
        String author = header.group("author");
        if (author.regionMatches(true, 0, "[uid=", 0, 5) && !UID.matcher(author).matches()) return null;
        return header;
    }

    private static String renderHeader(String source, String outerTarget, String host) {
        Matcher header = recognizedHeader(source, outerTarget);
        if (header == null) return null;
        String author = header.group("author");
        StringBuilder html = new StringBuilder("<div class='post-meta'>");
        String replyTarget = header.group("target");
        // PID/Reply targets already supply the single reply chip; Topic still needs its verb.
        if (replyTarget != null && isTopic(replyTarget)) html.append(chip("回复", null));
        String target = outerTarget == null ? replyTarget : outerTarget;
        if (target != null) html.append(target(target, host));
        html.append(chip("发表者", null));
        html.append(author(author, host));
        html.append("<span class='post-meta-time'>(").append(escapeText(header.group("time"))).append(")</span></div>");
        return html.toString();
    }

    private static boolean isTopic(String source) {
        return source != null && (TID.matcher(source).matches() || source.equalsIgnoreCase("[Topic]") || source.equals("[主题]"));
    }

    private static String target(String source, String host) {
        Matcher pid = PID.matcher(source);
        Matcher tid = TID.matcher(source);
        if (pid.matches()) {
            String path = pid.group(2) == null ? "read.php?pid=" + pid.group(1)
                    : "read.php?searchpost=1&pid=" + pid.group(1) + "&tid=" + pid.group(2);
            return chip("回复", host == null ? null : host + path);
        }
        if (tid.matches()) return chip("主题", host == null ? null : host + "read.php?tid=" + tid.group(1));
        return chip(source.equalsIgnoreCase("[Topic]") || source.equals("[主题]") ? "主题" : "回复", null);
    }

    private static String author(String source, String host) {
        Matcher uid = UID.matcher(source);
        String name = authorName(source);
        String href = null;
        if (uid.matches()) {
            name = authorName(uid.group(2));
            String id = uid.group(1);
            if (host != null && !id.startsWith("-") && !id.matches("0+")) {
                href = host + "nuke.php?func=ucp&uid=" + id;
            }
        } else if (source.startsWith("[") && source.endsWith("]")) {
            name = authorName(source.substring(1, source.length() - 1));
        } else if (host != null) {
            // Charset overload is newer than the application's minimum Android API.
            href = host + "nuke.php?func=ucp&username=" + encodeUsername(name);
        }
        return element("post-meta-author", name, href);
    }

    /** Decode one entity layer in a recognized nickname, not in the post body or its identifiers. */
    private static String authorName(String source) {
        Matcher entities = AUTHOR_ENTITY.matcher(source);
        StringBuffer name = new StringBuffer();
        while (entities.find()) {
            String entity = entities.group(1);
            String value;
            switch (entity) {
                case "amp": value = "&"; break;
                case "lt": value = "<"; break;
                case "gt": value = ">"; break;
                case "quot": value = "\""; break;
                case "apos": value = "'"; break;
                default:
                    try {
                        int codePoint = entity.startsWith("#x")
                                ? Integer.parseInt(entity.substring(2), 16) : Integer.parseInt(entity.substring(1), 10);
                        value = Character.isValidCodePoint(codePoint) && codePoint != 0
                                && (codePoint < Character.MIN_SURROGATE || codePoint > Character.MAX_SURROGATE)
                                ? new String(Character.toChars(codePoint)) : entities.group();
                    } catch (NumberFormatException invalid) {
                        value = entities.group();
                    }
            }
            entities.appendReplacement(name, Matcher.quoteReplacement(value));
        }
        entities.appendTail(name);
        return name.toString();
    }

    private static String encodeUsername(String name) {
        try {
            return URLEncoder.encode(name, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String chip(String text, String href) {
        return element("post-meta-label", text, href);
    }

    private static String element(String cssClass, String text, String href) {
        // Later image/album/emoticon decoders must not interpret a username's literal BBCode as post media.
        // Text is semantic here: escape every ampersand so entity-looking literal text is not decoded again.
        String display = displayText(text);
        return href == null ? "<span class='" + cssClass + "'>" + display + "</span>"
                : "<a class='" + cssClass + "' href='" + escapeText(href) + "'>" + display + "</a>";
    }

    private static String displayText(String text) {
        return escapeText(text.replace("&", "&amp;")).replace("[", "&#91;").replace("]", "&#93;");
    }

    private static String safeForumHost(String host) {
        if (host == null) return null;
        try {
            URI uri = URI.create(host);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
            return host.endsWith("/") ? host : host + "/";
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** Escape text and quoted attributes once, including literal replacement metacharacters. */
    public static String escapeText(String text) {
        if (text == null) return "";
        return text.replaceAll("&(?!(?:amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);)", "&amp;")
                .replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;");
    }

    /** Generated HTML is opaque to all subsequent legacy BBCode and entity replacement passes. */
    static final class Prepared {
        String content;
        private final String prefix;
        private final List<String> fragments = new ArrayList<>();

        Prepared(String source) {
            String candidate = "\uE000miuix-metadata:";
            while (source.contains(candidate)) candidate += ":";
            prefix = candidate;
        }

        String protect(String html) {
            String token = prefix + fragments.size() + "\uE001";
            fragments.add(html);
            return token;
        }

        String restore(String html) {
            // Match only the original input. Inserted fragments may contain token-looking
            // nickname text and must never become input to another replacement pass.
            Matcher tokens = Pattern.compile(Pattern.quote(prefix) + "([0-9]+)\uE001").matcher(html);
            StringBuffer restored = new StringBuffer();
            while (tokens.find()) {
                String replacement = tokens.group();
                try {
                    int index = Integer.parseInt(tokens.group(1));
                    if (index < fragments.size()) replacement = fragments.get(index);
                } catch (NumberFormatException ignored) {
                    // Unknown/oversized literal tokens are text, not fragment references.
                }
                tokens.appendReplacement(restored, Matcher.quoteReplacement(replacement));
            }
            tokens.appendTail(restored);
            return restored.toString();
        }
    }
}
