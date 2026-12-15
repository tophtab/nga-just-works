package gov.anzong.androidnga.activity;

import org.junit.Test;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

/** Exercise the actual task/request with explicit in-memory connections, never real uploads. */
public class AvatarSetTaskTest {
    @Test public void server503AndRedirectAreNotAutomaticallyRetriedOrReportedAsSuccess() throws Exception {
        for (int status : new int[]{503, 302, 401}) {
            AvatarPostClientTest.FakeConnection fake = new AvatarPostClientTest.FakeConnection(new URL("https://bbs.nga.cn/nuke.php?"));
            fake.code = status;
            AtomicInteger attempts = new AtomicInteger();
            AvatarSetTask task = new AvatarSetTask(fake.getURL().toString(), "fixture-cookie-A", "https://images.example.test/avatar.png",
                    () -> true, success -> { throw new AssertionError("Background execution must not invoke UI callback"); },
                    url -> { attempts.incrementAndGet(); return fake; });
            assertFalse(task.doInBackground());
            assertEquals(1, attempts.get()); assertEquals(1, fake.outputCalls); assertEquals(1, fake.disconnects);
            String body = new String(fake.written.toByteArray(), Charset.forName("GBK"));
            assertTrue(body.startsWith("lite=js&noprefix&func=avatar&icon="));
            assertTrue(body.contains("https%3A%2F%2Fimages.example.test%2Favatar.png"));
            assertTrue(body.endsWith("&__ngaClientChecksum=null"));
        }
    }

    @Test public void cancelledTaskNeverAcquiresConnectionOrRunsCompletion() {
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger completions = new AtomicInteger();
        AvatarSetTask task = new AvatarSetTask("https://bbs.nga.cn/nuke.php?", "fixture-cookie", "https://images.example.test/avatar.png",
                () -> false, success -> completions.incrementAndGet(),
                url -> { attempts.incrementAndGet(); throw new AssertionError("Cancelled task acquired a connection"); });
        assertFalse(task.doInBackground());
        task.cancelPost();
        task.onPostExecute(true);
        assertEquals(0, attempts.get());
        assertEquals(0, completions.get());
    }

    @Test public void successRequiresServerDataAndUnchangedLease() throws Exception {
        AvatarPostClientTest.FakeConnection fake = new AvatarPostClientTest.FakeConnection(new URL("https://bbs.nga.cn/nuke.php?"));
        final AvatarPostClientTest.FakeConnection successful = fake;
        AvatarSetTask task = new AvatarSetTask(fake.getURL().toString(), "fixture-cookie", "https://images.example.test/avatar.png",
                () -> true, success -> {}, url -> successful);
        assertTrue(task.doInBackground());
        fake = new AvatarPostClientTest.FakeConnection(new URL("https://bbs.nga.cn/nuke.php?"));
        fake.response = "{\"error\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}}";
        AvatarPostClientTest.FakeConnection failed = fake;
        task = new AvatarSetTask(fake.getURL().toString(), "fixture-cookie", "https://images.example.test/avatar.png",
                () -> true, success -> {}, url -> failed);
        assertFalse(task.doInBackground());
    }
}
