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

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import sp.phone.view.toolbar.EditorFormatChoices;

/** Keep the IME, selection markers and asynchronously loaded ImageSpans owned by their writers. */
public final class PostFormatSpans {
    private final Map<PostBody.Mark, Object> spans = new IdentityHashMap<>();

    public void apply(EditText editor, PostBody body) {
        Editable text = editor.getText();
        // The editable already moved unaffected spans. Only touch new, changed or retired ranges.
        Set<PostBody.Mark> live = new HashSet<>(body.marks());
        Iterator<Map.Entry<PostBody.Mark, Object>> it = spans.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<PostBody.Mark, Object> entry = it.next();
            if (!live.contains(entry.getKey())) {
                text.removeSpan(entry.getValue());
                it.remove();
            }
        }
        for (PostBody.Mark mark : body.marks()) {
            Object span = spans.get(mark);
            if (span == null) {
                span = makeSpan(mark, editor);
                if (span == null) continue;
                spans.put(mark, span);
            }
            if (text.getSpanStart(span) != mark.start || text.getSpanEnd(span) != mark.end) {
                text.setSpan(span, mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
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