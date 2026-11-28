package sp.phone.ui.adapter;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity;
import gov.anzong.androidnga.ui.miuix.MiuixReaderStyle;
import sp.phone.http.bean.ThreadData;
import sp.phone.http.bean.ThreadRowInfo;
import sp.phone.mvp.model.thread.ArticlePageBasis;
import sp.phone.mvp.model.thread.ArticlePagingInfo;
import sp.phone.mvp.model.thread.ArticleQuery;
import sp.phone.mvp.model.thread.ArticleSource;
import sp.phone.view.webview.LocalWebView;
import sp.phone.view.webview.WebViewClientEx;

import static org.junit.Assert.*;

/**
 * Real production adapter + LocalWebView, with explicitly synthetic offline image data.
 * This detects document/parent/size regressions, NOT transient compositor blank frames.
 * Optional runner arg ngaImageForceReload=true deliberately fails the document invariant.
 */
@RunWith(AndroidJUnit4.class)
public class ArticleImagesInstrumentedTest {
    private static final int IMAGE_COUNT = 8;
    private final Harness h = new Harness();

    @Test
    public void recycledHolderRebindKeepsExactlyOneOwnedBody() throws Exception {
        try (ActivityScenario<ReaderFixtureActivity> scenario = ActivityScenario.launch(ReaderFixtureActivity.class)) {
            scenario.onActivity(activity -> {
                android.widget.FrameLayout parent = new android.widget.FrameLayout(activity);
                activity.setContentView(parent);
                ArticleListAdapter adapter = new ArticleListAdapter(activity, activity.getSupportFragmentManager());
                ThreadRowInfo first = row(101, "<html><body>explicit first image holder fixture</body></html>");
                ThreadRowInfo second = row(102, "<html><body>explicit second image holder fixture</body></html>");
                ThreadData data = new ThreadData();
                data.setPagingInfo(new ArticlePagingInfo(new ArticleQuery(123, 0, 0, 0), ArticleSource.READ_PHP,
                        123, 1, 1, 20, 2, 2, ArticlePageBasis.REPORTED, false, false, null, "holder-fixture", 1));
                data.setRowList(Arrays.asList(first, second)); data.setRowNum(2); adapter.setData(data);
                ArticleListAdapter.ArticleViewHolder holder = adapter.onCreateViewHolder(parent, 0);
                try {
                    adapter.onBindViewHolder(holder, 0);
                    LocalWebView retained = holder.contentTV;
                    assertEquals(1, bodyCount(holder.contentContainer));
                    adapter.onViewRecycled(holder);
                    // Keeping one body attached to a detached holder is allowed; it is
                    // replacement binding, not recycle alone, that must avoid stacking.
                    assertEquals(1, bodyCount(holder.contentContainer));
                    adapter.onBindViewHolder(holder, 1);
                    assertEquals("Binding another floor must not stack retained bodies", 1, bodyCount(holder.contentContainer));
                    assertSame(holder.contentTV, bodyChild(holder.contentContainer));
                    assertNotSame(retained, holder.contentTV);
                    adapter.onViewRecycled(holder);
                    adapter.onBindViewHolder(holder, 0);
                    assertSame("Detaching must not destroy the row's document resource", retained, holder.contentTV);
                } finally { adapter.onViewRecycled(holder); adapter.releaseWebViews(); }
            });
        }
    }

    @Test
    public void twoTallRowsKeepDocumentsAcrossRebindRecycleAndResize() throws Exception {
        // This is an opt-in renderer diagnostic, not a passing claim about the user's
        // live thread. The WSA renderer may stop servicing JS for a >16k-pixel body.
        org.junit.Assume.assumeTrue("Explicit tall-WebView renderer diagnostic only",
                "true".equals(InstrumentationRegistry.getArguments().getString("ngaTallImagesDiagnostic")));
        final boolean miuix = Boolean.parseBoolean(InstrumentationRegistry.getArguments()
                .getString("ngaImageMiuix", "true"));
        File output = new File(InstrumentationRegistry.getInstrumentation().getTargetContext()
                .getExternalFilesDir(null), "article-image-regression");
        assertTrue(output.isDirectory() || output.mkdirs());
        String dataUri = imageDataUri();
        try (ActivityScenario<ReaderFixtureActivity> scenario = ActivityScenario.launch(ReaderFixtureActivity.class)) {
            scenario.onActivity(activity -> {
                activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                activity.getSupportFragmentManager().executePendingTransactions();
                // A standalone adapter fixture must not retain Settings' asynchronous
                // chrome owner, which otherwise can replace this test's content root.
                androidx.fragment.app.FragmentTransaction removeHost = activity.getSupportFragmentManager().beginTransaction();
                for (androidx.fragment.app.Fragment fragment : activity.getSupportFragmentManager().getFragments()) removeHost.remove(fragment);
                removeHost.commitNow();
                h.list = new RecyclerView(activity);
                h.list.setBackgroundColor(Color.WHITE);
                h.layout = new LinearLayoutManager(activity);
                h.list.setLayoutManager(h.layout);
                // Test only: make the two-row fixture exercise real holder recycling promptly.
                h.list.setItemViewCacheSize(0);
                h.adapter = new ArticleListAdapter(activity, activity.getSupportFragmentManager());
                h.adapter.setMiuixStyle(miuix);
                if (miuix) MiuixReaderStyle.styleFloorList(h.list, null, null);
                h.rows = new ThreadRowInfo[]{row(101, html(dataUri, 0, 0)), row(102, html(dataUri, 1, 0))};
                h.data = new ThreadData();
                h.data.setPagingInfo(new ArticlePagingInfo(new ArticleQuery(123, 0, 0, 0),
                        ArticleSource.READ_PHP, 123, 1, 1, 20, 2, 2,
                        ArticlePageBasis.REPORTED, false, false, null, "offline-image-fixture", 1));
                h.data.setRowList(Arrays.asList(h.rows));
                h.data.setRowNum(2);
                h.adapter.setData(h.data);
                h.list.setAdapter(h.adapter);
                activity.setContentView(h.list);
            });
            try {
                // Install probes before a distinct, known HTML load. Counters are page callbacks,
                // never counts of the overridden loadDataWithBaseURL entry point.
                for (int row = 0; row < 2; row++) {
                    visit(row);
                    final int index = row;
                    main(() -> {
                        ArticleListAdapter.ArticleViewHolder holder = (ArticleListAdapter.ArticleViewHolder)
                                h.list.findViewHolderForAdapterPosition(index);
                        assertNotNull(holder);
                        LocalWebView web = holder.contentTV;
                        Probe probe = new Probe();
                        h.web[index] = web;
                        h.probes[index] = probe;
                        web.addOnAttachStateChangeListener(probe);
                        web.addOnLayoutChangeListener(probe);
                        web.setWebViewClient(probe);
                        h.rows[index].setFormattedHtmlData(html(dataUri, index, 1));
                        h.adapter.onBindViewHolder(holder, index);
                    });
                    JSONObject ready = awaitReady(row, 1);
                    h.documents[row] = ready.getString("documentId");
                    final int stableRow = row;
                    await(() -> {
                        final boolean[] measured = new boolean[1];
                        main(() -> measured[0] = h.web[stableRow].getHeight() > h.list.getHeight() * 2);
                        return measured[0];
                    }, "Android view has not measured the tall loaded DOM yet");
                    main(() -> {
                        h.starts[stableRow] = h.probes[stableRow].starts;
                        assertTrue("Known real document load must reach onPageStarted", h.starts[stableRow] > 0);
                        assertTrue("Fixture must exceed the viewport, not just use tiny offscreen views",
                                h.web[stableRow].getHeight() > h.list.getHeight() * 2);
                    });
                    record("initial-" + row, row, ready);
                }

                boolean forceReload = Boolean.parseBoolean(InstrumentationRegistry.getArguments()
                        .getString("ngaImageForceReload", "false"));
                for (int pass = 0; pass < 3; pass++) {
                    for (int row = 0; row < 2; row++) {
                        visit(row);
                        JSONObject before = awaitReady(row, 1);
                        final int index = row;
                        final int[] attaches = new int[1];
                        main(() -> {
                            assertSame("Body resource must survive holder recycling", h.web[index],
                                    ((ArticleListAdapter.ArticleViewHolder) h.list
                                            .findViewHolderForAdapterPosition(index)).contentTV);
                            ArticleListAdapter.ArticleViewHolder boundHolder =
                                    (ArticleListAdapter.ArticleViewHolder) h.list.findViewHolderForAdapterPosition(index);
                            assertEquals("A recycled holder must contain only its current body, never stacked retained WebViews",
                                    1, bodyCount(boundHolder.contentContainer));
                            assertSame(h.web[index], bodyChild(boundHolder.contentContainer));
                            attaches[0] = h.probes[index].attaches;
                            // Direct ordinary rebind, no animator: isolates same-parent attachment.
                            h.adapter.onBindViewHolder((ArticleListAdapter.ArticleViewHolder)
                                    h.list.findViewHolderForAdapterPosition(index), index);
                        });
                        JSONObject after = awaitReady(row, 1);
                        main(() -> assertEquals("Same-parent bind must not detach/reattach the WebView",
                                attaches[0], h.probes[index].attaches));
                        assertEquals("Stable-width rebind must not collapse the DOM", before.getInt("height"), after.getInt("height"));
                        if (forceReload && pass == 0 && row == 0) {
                            main(() -> h.web[index].reload());
                            awaitChangedDocument(row, h.documents[row]);
                            after = awaitReady(row, 1);
                        }
                        record("recycled-" + pass + "-" + row, row, after);
                        assertDocumentUnchanged(row, after);
                        saveVisibleScreenshot(output, "recycled-" + pass + "-" + row + ".png");
                    }
                }
                for (int row = 0; row < 2; row++) {
                    final int index = row;
                    main(() -> assertTrue("Fixture must actually detach a retained body", h.probes[index].detaches > 0));
                }

                // New response object, same accepted page/rows: actual documents must survive.
                main(() -> {
                    ThreadData refreshed = new ThreadData();
                    refreshed.setPagingInfo(h.data.getPagingInfo());
                    refreshed.setRowList(Arrays.asList(h.rows));
                    refreshed.setRowNum(2);
                    h.data = refreshed;
                    h.adapter.setData(refreshed);
                    h.adapter.notifyDataSetChanged();
                });
                for (int row = 0; row < 2; row++) {
                    visit(row);
                    JSONObject refreshed = awaitReady(row, 1);
                    assertDocumentUnchanged(row, refreshed);
                    record("fresh-response-" + row, row, refreshed);
                }

                visit(0);
                for (int step = 0; step < 5; step++) {
                    main(() -> h.list.scrollBy(0, h.list.getHeight() / 3));
                    JSONObject scrolled = awaitReady(0, 1);
                    assertDocumentUnchanged(0, scrolled);
                    record("within-tall-body-" + step, 0, scrolled);
                    saveVisibleScreenshot(output, "within-tall-body-" + step + ".png");
                }

                // Width changes are legitimate; the DOM should resize without navigation/recreation.
                visit(0);
                JSONObject wide = awaitReady(0, 1);
                final int[] width = new int[1];
                main(() -> {
                    width[0] = h.list.getWidth();
                    ViewGroup.LayoutParams lp = h.list.getLayoutParams();
                    lp.width = width[0] * 3 / 4;
                    h.list.setLayoutParams(lp);
                });
                await(() -> dom(0).optInt("width") < wide.optInt("width"), "DOM viewport did not resize");
                JSONObject narrow = awaitReady(0, 1);
                assertDocumentUnchanged(0, narrow);
                assertTrue("ResizeObserver must observe the real width change", narrow.getInt("resizes") > wide.getInt("resizes"));
                record("narrow", 0, narrow);
                main(() -> {
                    ViewGroup.LayoutParams lp = h.list.getLayoutParams();
                    lp.width = width[0];
                    h.list.setLayoutParams(lp);
                });
                await(() -> dom(0).optInt("width") == wide.optInt("width"), "Original DOM width not restored");
                assertDocumentUnchanged(0, awaitReady(0, 1));

                // Positive detector control: inherited reload() really replaces the document.
                int startsBefore = h.probes[0].starts;
                main(() -> h.web[0].reload());
                awaitChangedDocument(0, h.documents[0]);
                JSONObject replaced = awaitReady(0, 1);
                assertNotEquals(h.documents[0], replaced.getString("documentId"));
                assertTrue("Control reload must reach real onPageStarted", h.probes[0].starts > startsBefore);
                record("reload-detector-control", 0, replaced);
                h.completed = true;
            } finally {
                main(() -> { h.list.setAdapter(null); h.adapter.releaseWebViews(); });
                JSONObject result = new JSONObject().put("fixture", "offline-data-uri-8-images-per-row")
                        .put("pixelFlickerVerified", false).put("miuix", miuix)
                        .put("completed", h.completed).put("samples", h.samples);
                for (int row = 0; row < 2; row++) if (h.probes[row] != null) {
                    result.put("row" + row, h.probes[row].json());
                }
                try (FileOutputStream stream = new FileOutputStream(new File(output, "metrics.json"))) {
                    stream.write(result.toString(2).getBytes(StandardCharsets.UTF_8));
                }
                Bundle report = new Bundle();
                report.putString("article_image_metrics", result.toString());
                InstrumentationRegistry.getInstrumentation().sendStatus(0, report);
            }
        }
    }

    private static int bodyCount(ViewGroup container) {
        int count = 0;
        for (int i = 0; i < container.getChildCount(); i++) if (container.getChildAt(i) instanceof LocalWebView) count++;
        return count;
    }

    private static LocalWebView bodyChild(ViewGroup container) {
        for (int i = 0; i < container.getChildCount(); i++) {
            if (container.getChildAt(i) instanceof LocalWebView) return (LocalWebView) container.getChildAt(i);
        }
        return null;
    }

    private void assertDocumentUnchanged(int row, JSONObject snapshot) throws Exception {
        assertEquals("Actual DOM identity changed: row " + row, h.documents[row], snapshot.getString("documentId"));
        main(() -> assertEquals("Actual onPageStarted count increased", h.starts[row], h.probes[row].starts));
    }

    private void visit(int row) throws Exception {
        main(() -> h.layout.scrollToPositionWithOffset(row, 0));
        await(() -> {
            final boolean[] attached = new boolean[1];
            main(() -> attached[0] = h.list.findViewHolderForAdapterPosition(row) != null);
            return attached[0];
        }, "RecyclerView did not attach row " + row);
    }

    private JSONObject awaitReady(int row, int revision) throws Exception {
        AtomicReference<JSONObject> last = new AtomicReference<>(new JSONObject());
        await(() -> {
            JSONObject value = dom(row);
            last.set(value);
            return value.optInt("revision", -1) == revision && value.optInt("images") == IMAGE_COUNT
                    && value.optInt("loaded") == IMAGE_COUNT && value.optInt("height") > 0;
        }, "Real DOM/images did not become ready for row " + row);
        // Wait for two matching DOM layout observations, not a fixed rendering delay.
        await(() -> {
            JSONObject value = dom(row);
            JSONObject previous = last.getAndSet(value);
            return value.optInt("height") == previous.optInt("height")
                    && value.optInt("width") == previous.optInt("width")
                    && value.optInt("resizes") == previous.optInt("resizes");
        }, "DOM dimensions did not stabilize");
        return last.get();
    }

    private void awaitChangedDocument(int row, String previous) throws Exception {
        await(() -> {
            String id = dom(row).optString("documentId", "");
            return !id.isEmpty() && !previous.equals(id);
        }, "Reload detector did not observe an actual new document");
    }

    private JSONObject dom(int row) throws Exception {
        if (h.web[row] == null) return new JSONObject();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> result = new AtomicReference<>("null");
        main(() -> h.web[row].evaluateJavascript("(function(){return window.__ngaDocumentId?{"
                + "documentId:window.__ngaDocumentId,revision:window.__ngaRevision,"
                + "width:innerWidth,height:document.documentElement.scrollHeight,resizes:window.__ngaResizes,"
                + "images:document.images.length,loaded:Array.from(document.images).filter(function(i){return i.complete&&i.naturalWidth>0}).length}:null})()",
                value -> { result.set(value); done.countDown(); }));
        assertTrue("evaluateJavascript timed out", done.await(5, TimeUnit.SECONDS));
        return "null".equals(result.get()) ? new JSONObject() : new JSONObject(result.get());
    }

    private void record(String phase, int row, JSONObject dom) throws Exception {
        JSONObject value = new JSONObject().put("phase", phase).put("row", row).put("dom", dom);
        main(() -> {
            try {
                value.put("measuredWidth", h.web[row].getWidth()).put("measuredHeight", h.web[row].getHeight())
                        .put("contentHeight", h.web[row].getContentHeight()).put("layerType", h.web[row].getLayerType())
                        .put("offscreenPreRaster", h.web[row].getSettings().getOffscreenPreRaster())
                        .put("hardwareAccelerated", h.web[row].isHardwareAccelerated()).put("probe", h.probes[row].json());
            } catch (Exception e) { throw new AssertionError(e); }
        });
        h.samples.put(value);
    }

    private static void saveVisibleScreenshot(File dir, String name) throws Exception {
        Bitmap screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        assertNotNull("No real display screenshot; pixel evidence unavailable", screenshot);
        try {
            int visible = 0;
            int samples = 0;
            for (int y = 0; y < screenshot.getHeight(); y += 16) for (int x = 0; x < screenshot.getWidth(); x += 16) {
                int pixel = screenshot.getPixel(x, y);
                if (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel) > 90) visible++;
                samples++;
            }
            assertTrue("Display capture is black/asleep; cannot count it as image evidence", visible > samples / 20);
            try (FileOutputStream stream = new FileOutputStream(new File(dir, name))) {
                assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream));
            }
        } finally { screenshot.recycle(); }
    }

    private static ThreadRowInfo row(int pid, String html) {
        ThreadRowInfo row = new ThreadRowInfo();
        row.setTid(123); row.setPid(pid); row.setLou(pid - 100);
        row.setAuthor("Offline fixture " + pid); row.setAuthorid(1);
        row.setContent("Explicit local test fixture, not a server response");
        row.setFormattedHtmlData(html);
        return row;
    }

    private static String html(String uri, int row, int revision) {
        StringBuilder html = new StringBuilder("<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>body{margin:0}img{display:block;width:100%;height:auto}</style></head><body>"
                + "<script>window.__ngaDocumentId=Date.now()+'-'+Math.random();window.__ngaRevision=" + revision + ";"
                + "window.__ngaResizes=0;new ResizeObserver(function(){window.__ngaResizes++}).observe(document.documentElement);</script>"
                + "<p>OFFLINE row " + row + " revision " + revision + "</p>");
        for (int image = 0; image < IMAGE_COUNT; image++) html.append("<img alt='offline-").append(row).append('-')
                .append(image).append("' width='360' height='600' src='").append(uri).append("'>");
        return html.append("</body></html>").toString();
    }

    private static String imageDataUri() {
        Bitmap bitmap = Bitmap.createBitmap(360, 600, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint();
        for (int stripe = 0; stripe < 12; stripe++) {
            paint.setColor(stripe % 2 == 0 ? Color.rgb(30, 140, 80) : Color.rgb(210, 80, 60));
            canvas.drawRect(0, stripe * 50, 360, (stripe + 1) * 50, paint);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes));
        bitmap.recycle();
        return "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
    }

    private static void main(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
    }

    private interface Condition { boolean ready() throws Exception; }
    private static void await(Condition condition, String message) throws Exception {
        long deadline = SystemClock.uptimeMillis() + 15000;
        do {
            if (condition.ready()) return;
            SystemClock.sleep(60);
        } while (SystemClock.uptimeMillis() < deadline);
        fail(message);
    }

    private static final class Harness {
        RecyclerView list;
        LinearLayoutManager layout;
        ArticleListAdapter adapter;
        ThreadRowInfo[] rows;
        ThreadData data;
        boolean completed;
        final LocalWebView[] web = new LocalWebView[2];
        final Probe[] probes = new Probe[2];
        final String[] documents = new String[2];
        final int[] starts = new int[2];
        final JSONArray samples = new JSONArray();
    }

    private static final class Probe extends WebViewClientEx implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener {
        volatile int starts;
        volatile int finishes;
        int attaches;
        int detaches;
        final JSONArray layouts = new JSONArray();
        @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
            starts++;
            super.onPageStarted(view, url, favicon);
        }
        @Override public void onPageFinished(WebView view, String url) {
            finishes++;
            super.onPageFinished(view, url);
        }
        @Override public void onViewAttachedToWindow(View view) { attaches++; }
        @Override public void onViewDetachedFromWindow(View view) { detaches++; }
        @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                             int oldLeft, int oldTop, int oldRight, int oldBottom) {
            int width = right - left;
            int height = bottom - top;
            if (width != oldRight - oldLeft || height != oldBottom - oldTop) {
                layouts.put(new JSONArray().put(width).put(height));
            }
        }
        JSONObject json() throws Exception {
            return new JSONObject().put("pageStarted", starts).put("pageFinished", finishes)
                    .put("attaches", attaches).put("detaches", detaches).put("sizes", new JSONArray(layouts.toString()));
        }
    }
}
