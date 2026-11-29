package sp.phone.ui.adapter;

import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import gov.anzong.androidnga.activity.ArticleListActivity;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import sp.phone.view.webview.LocalWebView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Opt-in, read-only inspection of the exact user-reported thread; never sends a forum write. */
@RunWith(AndroidJUnit4.class)
public class ReportedThreadImageProbe {
    @Test public void inspectOnlyImageReadinessAndVisibleViewport() throws Exception {
        Assume.assumeTrue("Explicit reported-thread probe only", "true".equals(InstrumentationRegistry.getArguments().getString("ngaReportedThreadProbe")));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://bbs.nga.cn/read.php?page=1&tid=47996442"),
                instrumentation.getTargetContext(), ArticleListActivity.class);
        try (ActivityScenario<ArticleListActivity> scenario = ActivityScenario.launch(intent)) {
            List<LocalWebView> bodies = new ArrayList<>();
            long deadline = SystemClock.uptimeMillis() + 30_000;
            while (bodies.isEmpty() && SystemClock.uptimeMillis() < deadline) {
                scenario.onActivity(activity -> {
                    activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    bodies.clear(); collect(activity.getWindow().getDecorView(), bodies);
                });
                if (bodies.isEmpty()) SystemClock.sleep(150);
            }
            assertFalse("No actual inline WebView body attached for the reported thread", bodies.isEmpty());
            LocalWebView first = bodies.get(0);
            AtomicReference<String> result = new AtomicReference<>();
            long renderDeadline = SystemClock.uptimeMillis() + 20_000;
            do {
                CountDownLatch done = new CountDownLatch(1);
                instrumentation.runOnMainSync(() -> first.evaluateJavascript("JSON.stringify({images:document.images.length,loaded:Array.from(document.images).filter(function(i){return i.complete&&i.naturalWidth>0}).length,height:document.documentElement.scrollHeight,width:innerWidth})", value -> { result.set(value); done.countDown(); }));
                assertTrue("The actual thread renderer did not answer an image-readiness query", done.await(8, TimeUnit.SECONDS));
                if (result.get() != null && !"null".equals(result.get())) break;
                SystemClock.sleep(100);
            } while (SystemClock.uptimeMillis() < renderDeadline);
            assertNotNull(result.get());
            assertNotEquals("A null script result is not successful image inspection", "null", result.get());
            System.out.println("NGA_REPORTED_THREAD_IMAGE_COUNTS=" + result.get());
            android.graphics.Bitmap screenshot = instrumentation.getUiAutomation().takeScreenshot();
            assertNotNull(screenshot);
            java.io.File file = new java.io.File(instrumentation.getTargetContext().getExternalFilesDir(null), "reported-thread-image-probe.png");
            try (java.io.FileOutputStream output = new java.io.FileOutputStream(file)) { assertTrue(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)); }
            screenshot.recycle();
            // A readiness probe is not a claim that rolling blank-frame flicker has been fixed.
        }
    }
    private static void collect(View view, List<LocalWebView> result) {
        if (view instanceof LocalWebView && view.isAttachedToWindow() && view.isShown()) result.add((LocalWebView) view);
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) collect(((ViewGroup) view).getChildAt(i), result);
    }
}
