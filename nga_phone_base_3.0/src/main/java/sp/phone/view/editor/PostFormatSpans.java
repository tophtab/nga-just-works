package sp.phone.view.editor;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.QuoteSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.widget.EditText;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import gov.anzong.androidnga.R;
import sp.phone.view.toolbar.EditorFormatChoices;

/** Only own formatting spans: never replace text, selection, IME markers or loaded ImageSpans. */
public final class PostFormatSpans {
    private static final Pattern ATTRIBUTION = Pattern.compile(
            "(Post\\s*by|发表者|发布者|作者)\\s+([\\s\\S]*?)\\s*\\((\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?)\\)\\s*[:：]?\\s*\\z",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REPLY_PREFIX = Pattern.compile(
            "\\s*(?:(?:Reply(?:\\s+to)?|回复|回应)\\s*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern RAW_TARGET = Pattern.compile(
            "\\s*(?:(?:Reply\\s+to|回复|回应)\\s*)?(\\[(Reply|Topic|回复|主题)])\\s*", Pattern.CASE_INSENSITIVE);

    private final Map<PostBody.Mark, Object> spans = new IdentityHashMap<>();
    private final Map<String, Object> metadataSpans = new HashMap<>();
    private final boolean miuixQuoteCards;
    private Palette previousPalette;

    /** The classic visual editor retains its original QuoteSpan rendering. */
    public PostFormatSpans() { this(false); }

    public PostFormatSpans(boolean miuixQuoteCards) { this.miuixQuoteCards = miuixQuoteCards; }

    public void apply(EditText editor, PostBody body) {
        Editable text = editor.getText();
        List<PostBody.Mark> marks = body.marks();
        Set<PostBody.Mark> live = new HashSet<>(marks);
        Iterator<Map.Entry<PostBody.Mark, Object>> it = spans.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<PostBody.Mark, Object> entry = it.next();
            if (!live.contains(entry.getKey())) {
                text.removeSpan(entry.getValue());
                it.remove();
            }
        }

        Palette palette = miuixQuoteCards ? new Palette(editor) : null;
        if (palette != null && previousPalette != null && !palette.sameAs(previousPalette)) {
            for (Object span : metadataSpans.values()) text.removeSpan(span);
            metadataSpans.clear();
        }
        previousPalette = palette;
        Set<PostBody.Mark> metadataHeaders = new HashSet<>();
        Set<PostBody.Mark> standaloneHeaders = new HashSet<>();
        List<Decoration> decorations = new ArrayList<>();
        if (palette != null) collectQuoteMetadata(body, marks, palette, metadataHeaders, standaloneHeaders, decorations);
        syncMetadataSpans(text, decorations);

        for (PostBody.Mark mark : marks) {
            boolean card = miuixQuoteCards && (mark.kind.equals("quote") || standaloneHeaders.contains(mark));
            boolean suppressBold = metadataHeaders.contains(mark) && !standaloneHeaders.contains(mark);
            Object span = spans.get(mark);
            if (mark.start == mark.end || suppressBold || (span != null && (span instanceof QuoteCardSpan) != card)) {
                if (span != null) {
                    text.removeSpan(span);
                    spans.remove(mark);
                    span = null;
                }
                // A zero-width source atom has no drawable text. Do not attach an exclusive span.
                if (mark.start == mark.end || suppressBold) continue;
            }
            int depth = card && mark.kind.equals("quote") ? quoteDepth(mark, marks) : 1;
            if (span == null) {
                span = card ? new QuoteCardSpan(editor, palette.fill, palette.nested,
                        9f * palette.density, 10f * palette.density, 16f * palette.density,
                        mark.start, mark.end, depth) : makeSpan(mark, editor);
                if (span == null) continue;
                spans.put(mark, span);
            }
            int flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
            if (span instanceof QuoteCardSpan) {
                QuoteCardSpan quote = (QuoteCardSpan) span;
                quote.setRange(mark.start, mark.end, depth);
                quote.setColors(palette.fill, palette.nested);
                // Android returns high-priority spans first: parent fills precede nested fills.
                flags |= Math.max(1, 255 - depth) << Spanned.SPAN_PRIORITY_SHIFT;
            }
            if (text.getSpanStart(span) != mark.start || text.getSpanEnd(span) != mark.end
                    || text.getSpanFlags(span) != flags) {
                text.setSpan(span, mark.start, mark.end, flags);
            }
        }
        if (miuixQuoteCards) editor.invalidate();
    }

    private static void collectQuoteMetadata(PostBody body, List<PostBody.Mark> marks, Palette palette,
                                             Set<PostBody.Mark> metadataHeaders,
                                             Set<PostBody.Mark> standaloneHeaders, List<Decoration> out) {
        String value = body.text();
        Set<PostBody.Mark> quotesWithHeader = new HashSet<>();
        for (PostBody.Mark bold : marks) {
            if (!bold.kind.equals("b") || bold.start == bold.end) continue;
            PostBody.Mark owner = nearestQuote(bold, marks);
            int begin = owner == null ? bold.start : owner.start;
            Matcher header = ATTRIBUTION.matcher(value).region(bold.start, bold.end);
            if (!header.find() || header.end() != bold.end) {
                Target bare = targetPrefix(value, begin, bold.end, owner, marks);
                if (bare != null && bare.backedByTarget) {
                    metadataHeaders.add(bold);
                    if (owner == null) standaloneHeaders.add(bold);
                    else quotesWithHeader.add(owner);
                    out.add(new Decoration("header-size", bold.start, bold.end, new RelativeSizeSpan(.85f)));
                    addTarget(out, bare, bold.start, palette);
                }
                continue;
            }
            Target target = targetPrefix(value, begin, header.start(1), owner, marks);
            if (target == null && !value.substring(begin, header.start(1)).trim().isEmpty()) continue;
            // Outside a quote, only a real reply header is metadata, not ordinary bold prose.
            if (owner == null && target == null) continue;
            metadataHeaders.add(bold);
            if (owner == null) standaloneHeaders.add(bold);
            else quotesWithHeader.add(owner);
            out.add(new Decoration("header-size", bold.start, bold.end, new RelativeSizeSpan(.85f)));
            // ReplacementSpan localizes only a chip. Original characters and source offsets remain
            // selectable/model-owned; no UI labels or fetched parent prose are ever written back.
            addChip(out, "header-label", "发表者", header.start(1), header.end(1), Color.BLACK, palette);
            int authorStart = header.start(2), authorEnd = header.end(2);
            if (authorEnd > authorStart) {
                boolean linked = true;
                for (PostBody.Mark uid : marks) {
                    if (!uid.kind.equals("uid") || uid.start != authorStart || uid.end != authorEnd) continue;
                    String id = argument(uid);
                    linked = !id.startsWith("-") && !id.matches("0+");
                    break;
                }
                out.add(new Decoration("author-" + linked, authorStart, authorEnd,
                        new ForegroundColorSpan(linked ? palette.link : palette.author)));
                out.add(new Decoration("author-bold", authorStart, authorEnd, new StyleSpan(Typeface.BOLD)));
            }
            int timeStart = header.start(3) - 1, timeEnd = header.end(3) + 1;
            out.add(new Decoration("post-meta-time", timeStart, timeEnd, new ForegroundColorSpan(palette.time)));
            out.add(new Decoration("time-size", timeStart, timeEnd, new RelativeSizeSpan(.9f)));
            if (target != null) addTarget(out, target, bold.start, palette);
        }
        // An empty/missing attribution must not expose raw labels or invent an author/time.
        for (PostBody.Mark quote : marks) {
            if (!quote.kind.equals("quote") || quotesWithHeader.contains(quote)) continue;
            for (PostBody.Mark candidate : marks) {
                if (!(candidate.kind.equals("pid") || candidate.kind.equals("tid"))
                        || !contains(quote, candidate) || nearestQuote(candidate, marks) != quote) continue;
                Target target = targetPrefix(value, quote.start, candidate.end, quote, marks);
                if (target != null && target.backedByTarget) {
                    addTarget(out, target, target.end, palette);
                    break;
                }
            }
        }
    }

    private static void addTarget(List<Decoration> out, Target target, int headerStart, Palette palette) {
        addChip(out, "target-" + target.topic + "-" + target.linked,
                target.topic ? "主题" : "回复", target.start, target.end,
                target.linked ? palette.chipLink : Color.BLACK, palette);
        if (target.start < headerStart) {
            out.add(new Decoration("target-size", target.start, Math.min(target.end, headerStart),
                    new RelativeSizeSpan(.85f)));
        }
    }

    private static void addChip(List<Decoration> out, String key, String label, int start, int end,
                                int color, Palette palette) {
        if (end <= start) return;
        out.add(new Decoration(key, start, end, new QuoteMetadataChipSpan(label, color, Color.WHITE,
                6f * palette.density, palette.density, 6f * palette.density)));
    }

    private static Target targetPrefix(String value, int begin, int end,
                                       PostBody.Mark owner, List<PostBody.Mark> marks) {
        for (PostBody.Mark candidate : marks) {
            if (!(candidate.kind.equals("pid") || candidate.kind.equals("tid"))
                    || candidate.start < begin || candidate.end > end || candidate.start == candidate.end
                    || nearestQuote(candidate, marks) != owner) continue;
            String caption = value.substring(candidate.start, candidate.end).trim();
            boolean topic = candidate.kind.equals("tid");
            if (!(topic ? caption.equalsIgnoreCase("Topic") || caption.equals("主题")
                    : caption.equalsIgnoreCase("Reply") || caption.equals("回复"))) continue;
            if (!REPLY_PREFIX.matcher(value.substring(begin, candidate.start)).matches()
                    || !value.substring(candidate.end, end).trim().isEmpty()) continue;
            String id = argument(candidate);
            int start = firstNonSpace(value, begin, candidate.start);
            return new Target(start, candidate.end, topic, !id.startsWith("-") && !id.matches("0+(?:,.*)?"), true);
        }
        Matcher raw = RAW_TARGET.matcher(value).region(begin, end);
        if (raw.matches()) {
            String kind = raw.group(2);
            return new Target(firstNonSpace(value, begin, raw.start(1)), raw.end(1),
                    kind.equalsIgnoreCase("Topic") || kind.equals("主题"), false, true);
        }
        if (REPLY_PREFIX.matcher(value.substring(begin, end)).matches()) {
            int start = firstNonSpace(value, begin, end), finish = end;
            while (finish > start && Character.isWhitespace(value.charAt(finish - 1))) finish--;
            if (finish > start) return new Target(start, finish, false, false, false);
        }
        return null;
    }

    private static int firstNonSpace(String value, int start, int end) {
        while (start < end && Character.isWhitespace(value.charAt(start))) start++;
        return start;
    }

    private static PostBody.Mark nearestQuote(PostBody.Mark child, List<PostBody.Mark> marks) {
        PostBody.Mark nearest = null;
        for (PostBody.Mark quote : marks) {
            if (quote == child || !quote.kind.equals("quote") || !contains(quote, child)) continue;
            if (nearest == null || quote.end - quote.start <= nearest.end - nearest.start) nearest = quote;
        }
        return nearest;
    }

    private static boolean contains(PostBody.Mark parent, PostBody.Mark child) {
        return parent.start <= child.start && parent.end >= child.end;
    }

    private static int quoteDepth(PostBody.Mark quote, List<PostBody.Mark> marks) {
        int depth = 1;
        boolean before = true;
        for (PostBody.Mark candidate : marks) {
            if (candidate == quote) { before = false; continue; }
            if (!candidate.kind.equals("quote") || !contains(candidate, quote)) continue;
            if (candidate.start < quote.start || candidate.end > quote.end || before) depth++;
        }
        return depth;
    }

    private void syncMetadataSpans(Editable text, List<Decoration> decorations) {
        Map<String, Decoration> live = new HashMap<>();
        for (Decoration decoration : decorations) {
            if (decoration.end <= decoration.start) continue;
            live.put(decoration.key + ":" + decoration.start + ":" + decoration.end, decoration);
        }
        Iterator<Map.Entry<String, Object>> it = metadataSpans.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Object> entry = it.next();
            if (!live.containsKey(entry.getKey())) { text.removeSpan(entry.getValue()); it.remove(); }
        }
        for (Map.Entry<String, Decoration> entry : live.entrySet()) {
            Decoration decoration = entry.getValue();
            Object span = metadataSpans.get(entry.getKey());
            if (span == null) { span = decoration.span; metadataSpans.put(entry.getKey(), span); }
            if (text.getSpanStart(span) != decoration.start || text.getSpanEnd(span) != decoration.end) {
                text.setSpan(span, decoration.start, decoration.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    private static final class Target {
        final int start, end;
        final boolean topic, linked, backedByTarget;
        Target(int start, int end, boolean topic, boolean linked, boolean backedByTarget) {
            this.start = start; this.end = end; this.topic = topic; this.linked = linked;
            this.backedByTarget = backedByTarget;
        }
    }

    private static final class Decoration {
        final String key;
        final int start, end;
        final Object span;
        Decoration(String key, int start, int end, Object span) {
            this.key = key; this.start = start; this.end = end; this.span = span;
        }
    }

    private static final class Palette {
        final int fill, nested, author, link, chipLink, time;
        final float density;
        Palette(EditText editor) {
            fill = ContextCompat.getColor(editor.getContext(), R.color.miuix_quote);
            nested = ContextCompat.getColor(editor.getContext(), R.color.miuix_quote_nested);
            author = ContextCompat.getColor(editor.getContext(), R.color.miuix_quote_author);
            link = ContextCompat.getColor(editor.getContext(), R.color.miuix_quote_link);
            chipLink = ContextCompat.getColor(editor.getContext(), R.color.miuix_quote_chip_link);
            time = ContextCompat.getColor(editor.getContext(), R.color.miuix_quote_meta);
            density = editor.getResources().getDisplayMetrics().density;
        }
        boolean sameAs(Palette other) {
            return fill == other.fill && nested == other.nested && author == other.author
                    && link == other.link && chipLink == other.chipLink && time == other.time && density == other.density;
        }
    }

    private static Object makeSpan(PostBody.Mark mark, EditText editor) {
        int accent = editor.getLinkTextColors().getDefaultColor();
        switch (mark.kind) {
            case "b": return new StyleSpan(Typeface.BOLD);
            case "i": return new StyleSpan(Typeface.ITALIC);
            case "u": return new UnderlineSpan();
            case "del": return new StrikethroughSpan();
            case "quote": return new QuoteSpan(accent);
            case "collapse": return new BackgroundColorSpan((accent & 0x00ffffff) | 0x22000000);
            case "url": return new UnderlineSpan();
            case "size":
                String size = argument(mark).replace("%", "");
                return new RelativeSizeSpan(Math.max(.5f, Math.min(5f, Integer.parseInt(size) / 100f)));
            case "color":
                String value = argument(mark);
                Integer rgb = EditorFormatChoices.colorArgb(value);
                if (rgb != null) return new ForegroundColorSpan(rgb);
                try {
                    return new ForegroundColorSpan(Color.parseColor(value));
                } catch (IllegalArgumentException ignored) {
                    return null; // The original tag is still saved unchanged.
                }
            default: return null;
        }
    }

    private static String argument(PostBody.Mark mark) {
        return mark.open.substring(mark.open.indexOf('=') + 1, mark.open.length() - 1);
    }
}
