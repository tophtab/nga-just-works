package gov.anzong.androidnga.activity;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class AvatarImagePolicyTest {
    @Test public void rejectsUnsafeSchemesAndNonRasterMime() {
        for (String scheme : new String[]{null, "file", "http", "https", "data"})
            assertFalse(AvatarImagePolicy.isAllowed(scheme, "image/png", 1, 20, 20));
        for (String mime : new String[]{null, "text/html", "image/svg+xml", "image/*"})
            assertFalse(AvatarImagePolicy.isAllowed("content", mime, 1, 20, 20));
        assertTrue(AvatarImagePolicy.isAllowed("content", "image/png", 1, 20, 20));
        assertTrue(AvatarImagePolicy.isAllowed("content", "image/jpeg", 1, 20, 20));
    }

    @Test public void byteAndDimensionLimitsAreInclusiveAndOverflowSafe() {
        assertTrue(AvatarImagePolicy.isAllowed("content", "image/png", AvatarImagePolicy.MAX_BYTES, 512, 512));
        assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", AvatarImagePolicy.MAX_BYTES + 1, 20, 20));
        assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", 0, 20, 20));
        assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", -1, 20, 20));
        assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", 1, 0, 20));
        assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", 1, 8193, 1));
        assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", 1, 8192, 8192));
        assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", 1, Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertTrue(AvatarImagePolicy.isAllowed("content", "image/png", 1, 6000, 4000));
        assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", 1, 6001, 4000));
    }

    @Test public void unknownLengthStreamsAreCountedInsteadOfTrustingProviderMetadata() throws Exception {
        assertArrayEquals(new byte[]{1,2,3}, AvatarImagePolicy.readBounded(new ByteArrayInputStream(new byte[]{1,2,3}), 3, () -> true));
        assertThrows(IOException.class, () -> AvatarImagePolicy.readBounded(new ByteArrayInputStream(new byte[]{1,2,3,4}), 3, () -> true));
        assertThrows(IOException.class, () -> AvatarImagePolicy.readBounded(new ByteArrayInputStream(new byte[0]), 3, () -> true));
    }

    @Test public void cancelledAndBrokenProvidersFailClosed() {
        assertThrows(IOException.class, () -> AvatarImagePolicy.readBounded(new ByteArrayInputStream(new byte[]{1}), 3, () -> false));
        InputStream denied = new InputStream() { @Override public int read() throws IOException { throw new IOException("fixture"); } };
        assertThrows(IOException.class, () -> AvatarImagePolicy.readBounded(denied, 3, () -> true));
    }

    @Test public void streamReturningZeroCannotSpinForever() throws Exception {
        InputStream provider = new InputStream() {
            int next;
            @Override public int read(byte[] bytes, int off, int len) { return next == 0 ? 0 : -1; }
            @Override public int read() { return next++ == 0 ? 7 : -1; }
        };
        assertArrayEquals(new byte[]{7}, AvatarImagePolicy.readBounded(provider, 3, () -> true));
    }

    @Test public void samplingAndResizeKeepExtremeAspectRatiosNonZero() {
        for (int[] size : new int[][]{{1,8192}, {8192,1}, {200,200}, {180,255}, {1,1}}) {
            int[] target = AvatarImagePolicy.uploadDimensions(size[0], size[1]);
            assertTrue(target[0] >= 1 && target[0] <= 180);
            assertTrue(target[1] >= 1 && target[1] <= 255);
            assertTrue(target[0] <= size[0] && target[1] <= size[1]);
            int sample = AvatarImagePolicy.sampleSize(size[0], size[1]);
            assertTrue(sample >= 1 && (sample & (sample - 1)) == 0);
        }
    }

    @Test public void uploadUrlsNeverAcceptLocalScriptsCredentialsOrMalformedResults() {
        for (String url : new String[]{null, "", "file:///private/a", "javascript:alert(1)", "https://u:p@example.test/a", "https:///a", "http://example.test/a\nX"})
            assertFalse(url, AvatarImagePolicy.isSafeUploadedUrl(url));
        assertTrue(AvatarImagePolicy.isSafeUploadedUrl("https://example.test/avatar.png"));
        assertTrue(AvatarImagePolicy.isSafeUploadedUrl("http://example.test/合成.png?x=1"));
    }
}
