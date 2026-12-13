package sp.phone.view.editor;

import android.graphics.Typeface;
import android.text.Editable;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.ContextThemeWrapper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PostFormatSpansInstrumentedTest {
    @Test public void togglingBoldAndChangingColorKeepsSelectionAndComposition() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            ContextThemeWrapper context = new ContextThemeWrapper(instrumentation.getTargetContext(),
                    androidx.appcompat.R.style.Theme_AppCompat);
            InlineMediaEditText field = new InlineMediaEditText(context, null);
            PostBody body = PostBody.parse("甲中文🙂乙");
            field.setText(body.text());
            field.setSelection(5, 1);
            Editable text = field.getText();
            Object composing = new Object();
            text.setSpan(composing, 1, 3, Spanned.SPAN_COMPOSING | Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            PostFormatSpans renderer = new PostFormatSpans();
            body.format(5, 1, "[b]", "[/b]");
            renderer.apply(field, body);
            StyleSpan[] bold = text.getSpans(0, text.length(), StyleSpan.class);
            assertEquals(1, bold.length);
            assertEquals(Typeface.BOLD, bold[0].getStyle());
            assertEquals(1, text.getSpanStart(bold[0]));
            assertEquals(5, text.getSpanEnd(bold[0]));
            body.format(5, 1, "[b]", "[/b]");
            renderer.apply(field, body);
            assertEquals(0, text.getSpans(0, text.length(), StyleSpan.class).length);
            for (String color : new String[]{"red", "royalblue"}) {
                body.format(1, 5, "[color=" + color + "]", "[/color]");
                renderer.apply(field, body);
            }
            ForegroundColorSpan[] colors = text.getSpans(0, text.length(), ForegroundColorSpan.class);
            assertEquals(1, colors.length);
            assertEquals(0xff4169e1, colors[0].getForegroundColor());
            assertEquals(1, text.getSpanStart(composing));
            assertEquals(3, text.getSpanEnd(composing));
            assertEquals(5, field.getSelectionStart());
            assertEquals(1, field.getSelectionEnd());
            assertEquals("甲[color=royalblue]中文🙂[/color]乙", body.source());
        });
    }
}
