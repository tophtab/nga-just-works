package sp.phone.view.editor;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class InlineMediaScanTest {
    private static final String PREFIX = "https://img.nga.cn/attachments";

    @Test public void sameLengthSourceReplacementUsesFullParser() {
        InlineMediaScan scan = new InlineMediaScan();
        CountingSource first = new CountingSource("A[s:ac:赞同]B");
        scan.scan(first, PREFIX);
        CountingSource restored = new CountingSource("A[s:ac:闪光]B");
        assertTokens(restored.value, scan.scan(restored, PREFIX), PREFIX);
        assertEquals("restoration is not an ordinary edit", 1, restored.snapshots);
    }

    private static void assertTokens(String source, List<InlineMediaSource.Token> actual, String prefix) {
        List<InlineMediaSource.Token> expected = InlineMediaSource.parse(source, prefix);
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            InlineMediaSource.Token a = actual.get(i), e = expected.get(i);
            assertEquals(e.start, a.start);
            assertEquals(e.end, a.end);
            assertEquals(e.source, a.source);
            assertEquals(e.resource, a.resource);
            assertEquals(e.image, a.image);
            assertEquals(a.source, source.substring(a.start, a.end));
        }
    }

    private static final class CountingSource implements CharSequence {
        String value;
        int snapshots;
        int copiedUnits;

        CountingSource(String value) { this.value = value; }
        @Override public int length() { return value.length(); }
        @Override public char charAt(int i) { return value.charAt(i); }
        @Override public CharSequence subSequence(int a, int b) { return value.substring(a, b); }
        @Override public String toString() { snapshots++; copiedUnits += value.length(); return value; }
    }
}
