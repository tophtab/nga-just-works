package sp.phone.ui.adapter;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.ScrollView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity;
import org.junit.Test;
import org.junit.runner.RunWith;
import sp.phone.view.webview.LocalWebView;
import sp.phone.view.webview.WebViewClientEx;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Isolates Chromium paint from RecyclerView rebinding and real network availability. */
@RunWith(AndroidJUnit4.class)
public class ReaderRasterInstrumentedTest {
    @Test public void longDocumentHasVisiblePixelsWhileParentScrolls() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        String mode = InstrumentationRegistry.getArguments().getString("ngaRasterMode", "default");
        if (mode.equals("whole")) WebView.enableSlowWholeDocumentDraw();
        AtomicInteger starts = new AtomicInteger();
        CountDownLatch loaded = new CountDownLatch(1);
        LocalWebView[] web = new LocalWebView[1]; ScrollView[] scroll = new ScrollView[1];
        AtomicReference<String> dom = new AtomicReference<>();
        try (ActivityScenario<ReaderFixtureActivity> scenario = ActivityScenario.launch(ReaderFixtureActivity.class)) {
            scenario.onActivity(activity -> {
                activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                scroll[0] = new ScrollView(activity);
                web[0] = new LocalWebView(activity);
                if (mode.equals("software")) web[0].setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                web[0].setWebViewClient(new WebViewClientEx() {
                    @Override public void onPageStarted(WebView v, String url, Bitmap icon) { starts.incrementAndGet(); super.onPageStarted(v,url,icon); }
                    @Override public void onPageFinished(WebView v,String url) { super.onPageFinished(v,url); loaded.countDown(); }
                });
                scroll[0].addView(web[0],new ScrollView.LayoutParams(-1,-2));
                activity.setContentView(scroll[0]);
                StringBuilder html = new StringBuilder("<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>body{margin:0}img{display:block;width:100%;height:600px}div{height:400px;background:#ff3333}</style></head><body>");
                String svg = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='320' height='600'%3E%3Crect width='320' height='600' fill='%233333ff'/%3E%3C/svg%3E";
                for(int i=0;i<12;i++) html.append("<div>fixture ").append(i).append("</div><img src=\"").append(svg).append("\">");
                web[0].loadDataWithBaseURL("https://fixture.invalid/",html.append("</body></html>").toString(),"text/html","UTF-8",null);
            });
            assertTrue("WebView did not finish the explicit offline document",loaded.await(12,TimeUnit.SECONDS));
            CountDownLatch evaluated = new CountDownLatch(1);
            instrumentation.runOnMainSync(() -> web[0].evaluateJavascript("JSON.stringify({images:document.images.length,loaded:Array.from(document.images).filter(i=>i.complete&&i.naturalWidth>0).length,height:document.documentElement.scrollHeight})",s->{dom.set(s);evaluated.countDown();}));
            assertTrue("Attached document did not service JavaScript",evaluated.await(5,TimeUnit.SECONDS));
            System.out.println("NGA_RASTER_PROBE mode="+mode+" dom="+dom.get()+" starts="+starts.get());
            int[] dimensions=new int[2];
            long measuredUntil=SystemClock.uptimeMillis()+5000;
            do {
                instrumentation.runOnMainSync(()->{dimensions[0]=web[0].getWidth();dimensions[1]=web[0].getHeight();});
                if(dimensions[1]>5000) break;
                SystemClock.sleep(40);
            } while(SystemClock.uptimeMillis()<measuredUntil);
            assertTrue("Test must contain a tall actual view: height="+dimensions[1],dimensions[1]>5000);
            for(int i=0;i<8;i++) {
                final int y=i*750;
                instrumentation.runOnMainSync(()->scroll[0].scrollTo(0,y));
                SystemClock.sleep(120);
                Bitmap image=instrumentation.getUiAutomation().takeScreenshot();assertNotNull(image);
                int[] p=new int[2];int[] size=new int[2];instrumentation.runOnMainSync(()->{scroll[0].getLocationOnScreen(p);size[0]=scroll[0].getWidth();size[1]=scroll[0].getHeight();});
                int count=0,samples=0;
                for(int py=p[1]+size[1]/4;py<p[1]+size[1]*3/4;py+=10) for(int px=p[0]+size[0]/4;px<p[0]+size[0]*3/4;px+=10) {
                    int color=image.getPixel(px,py); if(Math.max(Color.red(color),Color.blue(color))-Color.green(color)>60)count++; samples++;
                }
                image.recycle();assertTrue("Blank raster at parent scroll="+y+", mode="+mode+", colored="+count+"/"+samples,count>samples/2);
            }
            assertEquals("Scrolling must not reload the document",1,starts.get());
        } finally { instrumentation.runOnMainSync(()->{if(web[0]!=null){if(web[0].getParent() instanceof ViewGroup)((ViewGroup)web[0].getParent()).removeView(web[0]);web[0].destroy();}}); }
    }
}
