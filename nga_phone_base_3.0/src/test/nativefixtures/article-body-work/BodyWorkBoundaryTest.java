package sp.phone.ui.adapter;

import static org.junit.Assert.*;

import android.content.Context;
import gov.anzong.androidnga.common.util.LogUtils;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import sp.phone.http.bean.ThreadData;
import sp.phone.http.bean.ThreadRowInfo;
import sp.phone.mvp.model.thread.ArticlePageBasis;
import sp.phone.mvp.model.thread.ArticlePagingInfo;
import sp.phone.mvp.model.thread.ArticleQuery;
import sp.phone.mvp.model.thread.ArticleSource;
import sp.phone.view.webview.LocalWebView;

/**
 * Runs the real owner and LocalWebView override against a recording Android boundary.
 * backendLoadCount counts calls forwarded to the platform, NOT rendered documents.
 * This source is deliberately outside the Android/JVM source sets: the recording
 * WebView fields below belong only to this host fixture and are never packaged.
 */
public class BodyWorkBoundaryTest {
    private static final String IMAGE = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j1ioAAAAASUVORK5CYII=";

    @Test
    public void unchangedMultiImageRebindsDoNotRepeatDiagnosticWork() {
        LogUtils.setDebug(true);
        android.util.Log.debugCalls = 0;
        List<LocalWebView> created = new ArrayList<>();
        ArticleBodyViews<LocalWebView> owner = new ArticleBodyViews<>(() -> {
            LocalWebView web = new LocalWebView(new Context());
            created.add(web);
            return web;
        }, web -> { web.stopLoading(); web.destroy(); });
        ThreadRowInfo[] rows = {row(101, 0), row(102, 0), row(103, 0)};
        owner.setData(page(rows));
        LocalWebView[] initial = new LocalWebView[rows.length];
        int reuses = 0;
        try {
            for (int i = 0; i < rows.length; i++) {
                initial[i] = owner.getOrCreate(i);
                bind(initial[i], rows[i]);
            }
            for (int round = 0; round < 200; round++) {
                // A fresh response with the same accepted scope is not a new document.
                if (round % 20 == 0) owner.setData(page(rows));
                for (int i = 0; i < rows.length; i++) {
                    LocalWebView retained = owner.getOrCreate(i);
                    assertSame(initial[i], retained);
                    reuses++;
                    bind(retained, rows[i]);
                }
            }
            assertEquals(3, created.size());
            assertEquals("The real LocalWebView override must skip unchanged HTML", 3, loads(created));
        } finally {
            owner.clear();
            owner.clear();
        }
        int released = 0;
        for (LocalWebView web : created) {
            assertEquals(1, web.destroyCount);
            assertEquals(1, web.stopCount);
            released += web.destroyCount;
        }
        System.out.println("BODY_WORK_METRICS {\"kind\":\"host-platform-boundary\",\"imagesPerRow\":8,"
                + "\"create\":" + created.size() + ",\"reuse\":" + reuses
                + ",\"forwardedLoads\":" + loads(created) + ",\"release\":" + released
                + ",\"live\":" + (created.size() - released) + ",\"duplicateDebugCalls\":"
                + android.util.Log.debugCalls + ",\"rendererVerified\":false}");
        assertEquals("Unchanged body binds must not perform one diagnostic write per bind", 0, android.util.Log.debugCalls);
    }

    private static void bind(LocalWebView web, ThreadRowInfo row) {
        // Different String instances also exercise content equality rather than reference equality.
        web.loadDataWithBaseURL(null, new String(row.getFormattedHtmlData()), "text/html", "utf-8", null);
    }

    private static int loads(List<LocalWebView> views) {
        int result = 0;
        for (LocalWebView web : views) result += web.backendLoadCount;
        return result;
    }

    private static ThreadRowInfo row(int pid, int revision) {
        ThreadRowInfo row = new ThreadRowInfo();
        row.setTid(123); row.setPid(pid); row.setLou(pid - 100);
        StringBuilder html = new StringBuilder("<html><body><p>local-row-")
                .append(pid).append("-revision-").append(revision).append("</p>");
        for (int i = 0; i < 8; i++) html.append("<img src='").append(IMAGE).append("'>");
        row.setFormattedHtmlData(html.append("</body></html>").toString());
        return row;
    }

    private static ThreadData page(ThreadRowInfo... rows) {
        ThreadData data = new ThreadData();
        data.setPagingInfo(new ArticlePagingInfo(new ArticleQuery(123, 0, 0, 0), ArticleSource.READ_PHP,
                123, 1, 1, 20, 1, rows.length, ArticlePageBasis.REPORTED,
                false, false, null, "local-body-fixture", 1));
        data.setRowList(Arrays.asList(rows)); data.setRowNum(rows.length);
        return data;
    }
}
