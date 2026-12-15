package sp.phone.view.editor;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.Layout;
import android.text.style.LeadingMarginSpan;
import android.text.style.LineBackgroundSpan;
import android.widget.EditText;

import java.lang.ref.WeakReference;

/** Rounded reader-style quote surface; each nested quote becomes a deeper inset layer. */
final class QuoteCardSpan implements LineBackgroundSpan, LeadingMarginSpan {
    private final WeakReference<EditText> editorRef;
    private int fillColor;
    private int nestedFillColor;
    private final float insetPx;
    private final float paddingPx;
    private final float radiusPx;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int start;
    private int end;
    private int depth;

    QuoteCardSpan(EditText editor, int fillColor, int nestedFillColor, float insetPx,
                  float paddingPx, float radiusPx, int start, int end, int depth) {
        editorRef = new WeakReference<>(editor);
        this.fillColor = fillColor;
        this.nestedFillColor = nestedFillColor;
        this.insetPx = insetPx;
        this.paddingPx = paddingPx;
        this.radiusPx = radiusPx;
        setRange(start, end, depth);
    }

    void setRange(int start, int end, int depth) {
        this.start = start;
        this.end = end;
        this.depth = depth;
    }

    void setColors(int fillColor, int nestedFillColor) {
        this.fillColor = fillColor;
        this.nestedFillColor = nestedFillColor;
    }

    @Override public int getLeadingMargin(boolean first) {
        if (depth <= 1) return Math.round(paddingPx);
        // TextView asks during onMeasure, before View.width exists. Keep layout and drawing
        // deterministic and cap deep nesting without collapsing the editable text width.
        return Math.round(inset(depth) - inset(depth - 1));
    }

    private float inset(int depth) {
        return Math.min(Math.max(0, depth - 1), 5) * insetPx;
    }

    @Override public void drawLeadingMargin(Canvas canvas, Paint paint, int x, int dir,
                                            int top, int baseline, int bottom, CharSequence text,
                                            int start, int end, boolean first, Layout layout) {
        // LineBackgroundSpan owns the complete fill; this margin only indents text.
    }

    @Override public void drawBackground(Canvas canvas, Paint linePaint, int left, int right,
                                         int top, int baseline, int bottom, CharSequence text,
                                         int lineStart, int lineEnd, int lineNumber) {
        EditText editor = editorRef.get();
        if (editor == null || bottom <= top || editor.getWidth() <= 0 || lineEnd <= start || lineStart >= end) return;
        float inset = inset(depth);
        float cardLeft = inset;
        float cardRight = editor.getWidth() - editor.getCompoundPaddingLeft()
                - editor.getCompoundPaddingRight();
        // LeadingMarginSpan reserves only the leading edge. A symmetric trailing inset
        // would leave the final glyphs of long wrapped lines outside the nested fill.
        if (cardRight <= cardLeft) return;
        boolean firstLine = lineStart <= start;
        boolean lastLine = lineEnd >= end;
        Layout layout = editor.getLayout();
        if (layout != null) {
            // Source quotes can share a line with a sibling or the user's own reply. Never
            // paint a full-width card over characters outside this particular quote range.
            if (firstLine && start > lineStart) cardLeft = Math.max(cardLeft, layout.getPrimaryHorizontal(start));
            if (lastLine && end < lineEnd && hasVisibleText(text, end, lineEnd)
                    && layout.getLineForOffset(end) == lineNumber) {
                cardRight = Math.min(cardRight, layout.getPrimaryHorizontal(end));
            }
        }
        if (cardRight <= cardLeft) return;
        float radius = Math.min(radiusPx, Math.min((cardRight - cardLeft) / 2f, (bottom - top) / 2f));
        float[] corners = {firstLine ? radius : 0f, firstLine ? radius : 0f,
                firstLine ? radius : 0f, firstLine ? radius : 0f,
                lastLine ? radius : 0f, lastLine ? radius : 0f,
                lastLine ? radius : 0f, lastLine ? radius : 0f};
        path.reset();
        path.addRoundRect(new RectF(cardLeft, top, cardRight, bottom), corners, Path.Direction.CW);
        paint.setColor(depth > 1 ? nestedFillColor : fillColor);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(path, paint);
    }

    private static boolean hasVisibleText(CharSequence text, int start, int end) {
        for (int i = start; i < end; i++) {
            if (!Character.isWhitespace(text.charAt(i)) && !Character.isSpaceChar(text.charAt(i))) return true;
        }
        return false;
    }
}
