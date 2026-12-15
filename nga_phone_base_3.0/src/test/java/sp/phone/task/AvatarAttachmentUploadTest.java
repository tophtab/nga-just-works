package sp.phone.task;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

/** In-memory transport. No account access, live pictures or sockets. */
public class AvatarAttachmentUploadTest {
    static final String ORIGIN = "https://bbs.nga.cn/";
    static final String PRE = "window.script_muti_get_var_store={\"data\":{\"auth\":\"fixture-allow\"}};";
    static final String OK = "{data:{url:\"mon_202612/ab/picture.png\",attachments:\"fixture\",attachments_check:\"fixture-check\"}}";
    static final byte[] IMAGE = {3, 7, 8, 19, 42};
    static final class MemoryConnection extends HttpURLConnection {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final String payload;
        boolean closed;
        MemoryConnection(URL url, String payload) { super(url); this.payload = payload; }
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() { }
        @Override public int getResponseCode() { return 200; }
        @Override public OutputStream getOutputStream() { return bytes; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(payload.getBytes(StandardCharsets.UTF_8)); }
        @Override public void disconnect() { closed = true; }
    }

    @Test public void onlyTheForumGetsTheAccountAndOnlyTheImageHostGetsThePng() {
        List<MemoryConnection> calls = new ArrayList<>();
        AvatarAttachmentUpload upload = new AvatarAttachmentUpload(ORIGIN, "synthetic-owner", "test-agent", () -> true, url -> {
            MemoryConnection connection = new MemoryConnection(url, calls.isEmpty() ? PRE : OK);
            calls.add(connection); return connection;
        });
        assertEquals("https://img.nga.cn/attachments/mon_202612/ab/picture.png", upload.send(IMAGE));
        assertEquals(2, calls.size());
        MemoryConnection forum = calls.get(0), image = calls.get(1);
        assertEquals("bbs.nga.cn", forum.getURL().getHost());
        assertEquals("/post.php", forum.getURL().getPath());
        assertEquals("synthetic-owner", forum.getRequestProperty("Cookie"));
        assertEquals(0, forum.bytes.size());
        assertEquals("https", image.getURL().getProtocol());
        assertEquals("img8.nga.cn", image.getURL().getHost());
        assertEquals("/attach.php", image.getURL().getPath());
        assertNull(image.getRequestProperty("Cookie"));
        String body = new String(image.bytes.toByteArray(), StandardCharsets.ISO_8859_1);
        assertTrue(body.contains("name=\"auth\"\r\n\r\nfixture-allow\r\n"));
        assertFalse(body.contains("synthetic-owner"));
        assertTrue(body.contains(new String(IMAGE, StandardCharsets.ISO_8859_1)));
        for (MemoryConnection c : calls) {
            assertEquals("POST", c.getRequestMethod()); assertTrue(c.closed);
            assertFalse(c.getInstanceFollowRedirects()); assertTrue(c.getReadTimeout() > 0);
        }
    }

    @Test public void rejectedPreflightCannotSendImage() {
        for (String failed : new String[]{"{}", "<html>", "{error:{},data:{auth:'unused'}}", "{data:{auth:'bad\\r\\nvalue'}}"}) {
            List<MemoryConnection> calls = new ArrayList<>();
            AvatarAttachmentUpload upload = new AvatarAttachmentUpload(ORIGIN,"synthetic-owner","test-agent", () -> true, url -> {
                MemoryConnection c = new MemoryConnection(url, failed); calls.add(c); return c;
            });
            assertNull(upload.send(IMAGE)); assertEquals(1, calls.size()); assertTrue(calls.get(0).closed);
        }
    }

    @Test public void revokedOwnerAfterPreflightPreventsUpload() {
        AtomicBoolean current = new AtomicBoolean(true);
        List<MemoryConnection> calls = new ArrayList<>();
        AvatarAttachmentUpload upload = new AvatarAttachmentUpload(ORIGIN, "synthetic-owner", "test-agent", current::get, url -> {
            MemoryConnection c = new MemoryConnection(url, PRE); calls.add(c); current.set(false); return c;
        });
        assertNull(upload.send(IMAGE)); assertEquals(1, calls.size()); assertEquals(0,calls.get(0).bytes.size());
        upload.cancel(); assertNull(upload.send(IMAGE)); assertEquals(1, calls.size());
    }

    @Test public void rejectsUntrustedDestinationsAndUnexpectedResponses() {
        for (String host : new String[]{"http://bbs.nga.cn/", "https://bbs.nga.cn.attacker.invalid/", "https://user@bbs.nga.cn/", "https://bbs.nga.cn:444/"}) {
            assertNull(new AvatarAttachmentUpload(host, "fixture", "ua", () -> true, url -> {throw new AssertionError();}).send(IMAGE));
        }
        for (String value : new String[]{"https://evil.invalid/avatar.png", "//evil.invalid/img", "../a.jpg", "mon_01/%2E%2E/a.jpg", "http://img.nga.cn/a.png", ""}) {
            assertNull(AvatarAttachmentUpload.pictureUrl("{data:{url:'" + value + "'}}"));
        }
        assertNull(AvatarAttachmentUpload.pictureUrl("{error_code:9,data:{url:'mon_01/a.png'}}"));
        assertNull(AvatarAttachmentUpload.pictureUrl("{error:'denied',data:{url:'mon_01/a.png'}}"));
        assertEquals("https://img.nga.cn/attachments/mon_01/ok.png",AvatarAttachmentUpload.pictureUrl("{data:{url:'./mon_01/ok.png'}}"));
    }
}
