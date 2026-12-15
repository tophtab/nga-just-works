package gov.anzong.androidnga.activity;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

/** All connections are explicit fixtures; none opens a socket or uploads an avatar. */
public class AvatarPostClientTest {
    static class FakeConnection extends HttpURLConnection {
        final ByteArrayOutputStream written = new ByteArrayOutputStream();
        int outputCalls;
        int disconnects;
        int code = 200;
        String response = "{\"data\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}}";
        FakeConnection(URL url) { super(url); }
        @Override public void connect() { connected = true; }
        @Override public void disconnect() { disconnects++; }
        @Override public boolean usingProxy() { return false; }
        @Override public OutputStream getOutputStream() { outputCalls++; return written; }
        @Override public int getResponseCode() { return code; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(response.getBytes(Charset.forName("GBK"))); }
        long fixedSize() { return fixedContentLengthLong >= 0 ? fixedContentLengthLong : fixedContentLength; }
    }

    @Test public void requestPinsSelectedHttpsOriginCookieAndGbkBody() throws Exception {
        URL selected = new URL("https://bbs.nga.cn/nuke.php?");
        FakeConnection fake = new FakeConnection(selected);
        AtomicInteger opens = new AtomicInteger();
        AvatarPostClient client = new AvatarPostClient(selected.toString(), "fixture-cookie-A", () -> true, url -> {
            assertEquals(selected, url); opens.incrementAndGet(); return fake;
        });
        String body = "lite=js&func=avatar&icon=头像";
        assertSame(fake, client.post_body(body));
        assertEquals(1, opens.get());
        assertEquals("POST", fake.getRequestMethod());
        assertEquals("fixture-cookie-A", fake.getRequestProperty("Cookie"));
        assertEquals("application/x-www-form-urlencoded", fake.getRequestProperty("Content-Type"));
        assertFalse(fake.getInstanceFollowRedirects());
        assertTrue(fake.getConnectTimeout() > 0 && fake.getReadTimeout() > 0);
        assertArrayEquals(body.getBytes(Charset.forName("GBK")), fake.written.toByteArray());
        assertEquals(fake.written.size(), fake.fixedSize());
        client.disconnect(); assertEquals(1, fake.disconnects);
    }

    @Test public void cancelledLeaseNeverAcquiresOrWritesConnection() throws Exception {
        AtomicInteger opens = new AtomicInteger();
        AvatarPostClient cancelled = new AvatarPostClient("https://bbs.nga.cn/nuke.php?", "fixture-cookie", () -> false,
                url -> { opens.incrementAndGet(); throw new AssertionError("Cancelled request opened a connection"); });
        assertNull(cancelled.post_body("body")); assertEquals(0, opens.get());
        AtomicBoolean allowed = new AtomicBoolean(true);
        FakeConnection fake = new FakeConnection(new URL("https://bbs.nga.cn/nuke.php?"));
        AvatarPostClient changedDuringOpen = new AvatarPostClient(fake.getURL().toString(), "fixture-cookie", allowed::get,
                url -> { allowed.set(false); return fake; });
        assertNull(changedDuringOpen.post_body("body"));
        assertEquals(0, fake.outputCalls); assertEquals(1, fake.disconnects);
    }

    @Test public void processWideCookieHandlersCannotAppendAnotherAccount() {
        java.net.CookieHandler previous = java.net.CookieHandler.getDefault();
        try {
            java.net.CookieHandler.setDefault(new java.net.CookieManager());
            AvatarPostClient client = new AvatarPostClient("https://bbs.nga.cn/nuke.php?", "fixture-cookie-A", () -> true,
                    url -> { throw new AssertionError("Global cookie jar acquired a connection"); });
            assertNull(client.post_body("body"));
        } finally {
            java.net.CookieHandler.setDefault(previous);
        }
    }

    @Test public void malformedOrPlaintextForumOriginCannotAcquireConnection() {
        for (String origin : new String[]{"http://bbs.nga.cn/nuke.php?", "https://nga.178.com\"/nuke.php?", "https://u:p@bbs.nga.cn/nuke.php?"}) {
            AvatarPostClient client = new AvatarPostClient(origin, "fixture-cookie", () -> true,
                    url -> { throw new AssertionError("Invalid origin opened a connection"); });
            assertNull(client.post_body("body"));
        }
    }
}
