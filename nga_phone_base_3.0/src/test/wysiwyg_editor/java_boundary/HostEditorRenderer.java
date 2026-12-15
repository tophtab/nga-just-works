package sp.phone.view.editor;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Editable;
import android.text.Layout;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.LineBackgroundSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.widget.EditText;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Host-only Android layout seam. The production span factories/drawing methods are NOT mocked. */
final class HostEditorRenderer {
    private static final class Unit {
        int start, end;
        float x, width;
        Paint paint;
        ReplacementSpan replacement;
        String text;
    }
    private static final class Line {
        int start, end, top, baseline, bottom;
        int margin;
        final List<Unit> units = new ArrayList<>();
    }
    static final class Result {
        final Canvas canvas;
        final int lines;
        final int height;
        Result(Canvas canvas, int lines, int height) {this.canvas=canvas;this.lines=lines;this.height=height;}
    }

    private static Paint paintAt(EditText editor, int start, int end) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(20);
        paint.setColor(editor.getResources().night ? 0xfff2f2f2 : 0xff000000);
        Editable value = editor.getText();
        for (Object span : value.getSpans(start, end, Object.class)) {
            if (span instanceof ForegroundColorSpan) paint.setColor(((ForegroundColorSpan)span).getForegroundColor());
            if (span instanceof RelativeSizeSpan) paint.setTextSize(paint.getTextSize()*((RelativeSizeSpan)span).getSizeChange());
            if (span instanceof StyleSpan) paint.typeface |= ((StyleSpan)span).getStyle();
        }
        return paint;
    }

    static Result render(EditText editor, Path path) throws Exception {
        Editable text = editor.getText();
        int width = editor.getWidth() - editor.getCompoundPaddingLeft() - editor.getCompoundPaddingRight();
        Layout layout = new Layout(text.length());
        editor.layout = layout;
        List<Line> lines = new ArrayList<>();
        int cursor = 0, top = 12;
        while (cursor < text.length() || lines.isEmpty()) {
            Line line = new Line();
            line.start = cursor;
            for (LeadingMarginSpan margin : text.getSpans(cursor, Math.min(text.length(), cursor+1), LeadingMarginSpan.class)) {
                line.margin += margin.getLeadingMargin(true);
            }
            float x = line.margin;
            int ascent = 20, descent = 7;
            while (cursor < text.length()) {
                if (text.charAt(cursor)=='\n') {cursor++;break;}
                Unit unit = new Unit();
                unit.start = cursor;
                unit.end = cursor + Character.charCount(Character.codePointAt(text, cursor));
                unit.paint = paintAt(editor, cursor, unit.end);
                for (ReplacementSpan replacement : text.getSpans(cursor, unit.end, ReplacementSpan.class)) {
                    if (text.getSpanStart(replacement)==cursor) {
                        unit.replacement = replacement;
                        unit.end = text.getSpanEnd(replacement);
                        break;
                    }
                }
                Paint.FontMetricsInt fm = unit.paint.getFontMetricsInt();
                if (unit.replacement!=null) unit.width = unit.replacement.getSize(unit.paint,text,unit.start,unit.end,fm);
                else {unit.text=text.subSequence(unit.start,unit.end).toString();unit.width=unit.paint.measureText(unit.text);}
                if (!line.units.isEmpty() && x+unit.width > width) break;
                unit.x=x;
                line.units.add(unit);
                x+=unit.width;
                cursor=unit.end;
                ascent=Math.max(ascent,-fm.ascent);
                descent=Math.max(descent,fm.descent);
            }
            line.end = cursor;
            line.top = top;
            line.baseline = top+ascent+3;
            line.bottom = line.baseline+descent+4;
            top=line.bottom;
            int number = lines.size();
            for (Unit unit : line.units) {
                for(int offset=unit.start;offset<unit.end;offset++){layout.x[offset]=unit.x;layout.line[offset]=number;}
                layout.x[unit.end]=unit.x+unit.width;layout.line[unit.end]=number;
            }
            if(line.units.isEmpty()){layout.x[line.start]=line.margin;layout.line[line.start]=number;}
            lines.add(line);
            if (cursor>=text.length()) break;
        }
        Canvas canvas = new Canvas(width, top+12, editor.getResources().night ? 0xff242424 : 0xffffffff);
        Paint base = new Paint();
        for (int number=0;number<lines.size();number++) {
            Line line=lines.get(number);
            for (LineBackgroundSpan span : text.getSpans(line.start,line.end,LineBackgroundSpan.class)) {
                span.drawBackground(canvas,base,0,width,line.top,line.baseline,line.bottom,text,line.start,line.end,number);
            }
            int marginX=0;
            for(LeadingMarginSpan span:text.getSpans(line.start,line.end,LeadingMarginSpan.class)) {
                span.drawLeadingMargin(canvas,base,marginX,1,line.top,line.baseline,line.bottom,text,line.start,line.end,true,layout);
                marginX+=span.getLeadingMargin(true);
            }
        }
        int selectionStart=Math.min(editor.getSelectionStart(),editor.getSelectionEnd());
        int selectionEnd=Math.max(editor.getSelectionStart(),editor.getSelectionEnd());
        for(Line line:lines){for(Unit unit:line.units){
            if(selectionStart<unit.end && selectionEnd>unit.start){Paint selection=new Paint();selection.setColor(0x663482ff);canvas.drawRect(unit.x,line.top,unit.x+unit.width,line.bottom,selection);}
            for(BackgroundColorSpan span:text.getSpans(unit.start,unit.end,BackgroundColorSpan.class)){Paint fill=new Paint();fill.setColor(span.getBackgroundColor());canvas.drawRect(unit.x,line.top,unit.x+unit.width,line.bottom,fill);}
            if(unit.replacement!=null) unit.replacement.draw(canvas,text,unit.start,unit.end,unit.x,line.top,line.baseline,line.bottom,unit.paint);
            else canvas.drawText(unit.text,unit.x,line.baseline,unit.paint);
        }}
        if(path!=null)canvas.savePng(path);
        return new Result(canvas,lines.size(),top+12);
    }
}
