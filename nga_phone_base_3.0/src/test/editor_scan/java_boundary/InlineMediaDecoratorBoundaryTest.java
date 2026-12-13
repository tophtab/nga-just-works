package sp.phone.view.editor;

import org.junit.Test;
import android.text.style.ImageSpan;
import gov.anzong.androidnga.common.util.NgaImageHost;
import java.util.List;

import static org.junit.Assert.*;

/** Runs the real decorator against explicit host-only Android/Glide seams. */
public class InlineMediaDecoratorBoundaryTest {
    @Test public void ordinaryInputDoesNotSnapshotWholeLongReply() {
        String original = "正文".repeat(15000);
        InlineMediaEditText editor = new InlineMediaEditText(original);
        InlineMediaDecorator decorator = new InlineMediaDecorator(editor);
        editor.drain();
        assertEquals(1, editor.text.snapshots);
        editor.text.snapshots = 0;
        editor.replace(15000, 15000, "中");
        editor.setSelection(15001, 14998);
        editor.drain();
        assertEquals("ordinary input must not copy/scan the entire reply", 0, editor.text.snapshots);
        assertEquals(original.substring(0, 15000) + "中" + original.substring(15000), editor.text.source());
        assertEquals(15001, editor.selectionStart);
        assertEquals(14998, editor.selectionEnd);
        decorator.close();
    }

    @Test public void ordinaryInputBetweenRepeatedMarkersKeepsOffsetsAndRejectsOldImages() {
        String original = "前[s:ac:赞同]中[s:ac:赞同]尾[img]./x.png[/img]后";
        InlineMediaEditText editor = new InlineMediaEditText(original);
        InlineMediaDecorator decorator = new InlineMediaDecorator(editor);
        editor.drain();
        assertEquals(2, editor.requests.issued.size());
        editor.text.snapshots = 0;
        int at = original.indexOf('中');
        editor.replace(at, at, "文");
        editor.setSelection(at + 1, at + 1);
        editor.requests.ready(editor.requests.issued.get(0)); // Before the posted rebuild.
        assertEquals(0, editor.text.getSpans(0, editor.text.length(), ImageSpan.class).length);
        editor.drain();
        assertEquals("mixed ordinary input must use the local scan cache", 0, editor.text.snapshots);
        assertEquals(4, editor.requests.issued.size());
        editor.requests.ready(editor.requests.issued.get(1)); // After the new queue owns both slots.
        editor.drain();
        assertEquals(4, editor.requests.issued.size());
        for (int i = 2; i < editor.requests.issued.size(); i++) {
            editor.requests.ready(editor.requests.issued.get(i));
            editor.drain();
        }
        String expected = original.substring(0, at) + "文" + original.substring(at);
        List<InlineMediaSource.Token> full = InlineMediaSource.parse(expected, NgaImageHost.attachmentsPrefix());
        assertEquals(3, full.size());
        for (InlineMediaSource.Token token : full) {
            ImageSpan[] spans = editor.text.getSpans(token.start, token.end, ImageSpan.class);
            assertEquals(1, spans.length);
            assertEquals(token.start, editor.text.getSpanStart(spans[0]));
            assertEquals(token.end, editor.text.getSpanEnd(spans[0]));
        }
        assertEquals(expected, editor.text.source());
        assertEquals(at + 1, editor.selectionStart);
        assertEquals(at + 1, editor.selectionEnd);
        decorator.close();
    }
}
