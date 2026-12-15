package sp.phone.view.editor;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import android.text.style.ReplacementSpan;

/** Localized Miuix metadata chip drawn without replacing the editable/source characters. */
final class QuoteMetadataChipSpan extends ReplacementSpan {
    private final String label;
    private final int textColor;
    private final int backgroundColor;
    private final float horizontalPadding;
    private final float verticalPadding;
    private final float radius;
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);

    QuoteMetadataChipSpan(String label, int textColor, int backgroundColor,
                          float horizontalPadding, float verticalPadding, float radius) {
        this.label = label;
        this.textColor = textColor;
        this.backgroundColor = backgroundColor;
        this.horizontalPadding = horizontalPadding;
        this.verticalPadding = verticalPadding;
        this.radius = radius;
    }

    @Override public int getSize(Paint paint, CharSequence text, int start, int end,
                                 Paint.FontMetricsInt fm) {
        if (fm != null) {
            Paint.FontMetricsInt source = paint.getFontMetricsInt();
            fm.ascent = source.ascent - Math.round(verticalPadding * 2);
            fm.descent = source.descent;
            fm.top = source.top - Math.round(verticalPadding * 2);
            fm.bottom = source.bottom;
        }
        return Math.round(paint.measureText(label) + horizontalPadding * 2);
    }

    @Override public void draw(Canvas canvas, CharSequence text, int start, int end,
                               float x, int top, int y, int bottom, Paint paint) {
        float width = paint.measureText(label) + horizontalPadding * 2;
        float chipTop = y + paint.ascent() - verticalPadding;
        float chipBottom = y + paint.descent() + verticalPadding;
        background.setColor(backgroundColor);
        background.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(new RectF(x, chipTop, x + width, chipBottom), radius, radius, background);
        int oldColor = paint.getColor();
        Paint.Style oldStyle = paint.getStyle();
        paint.setColor(textColor);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawText(label, x + horizontalPadding, y, paint);
        paint.setColor(oldColor);
        paint.setStyle(oldStyle);
    }
}
