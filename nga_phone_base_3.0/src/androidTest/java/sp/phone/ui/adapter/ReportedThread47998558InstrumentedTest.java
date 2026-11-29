package sp.phone.ui.adapter;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import androidx.fragment.app.DialogFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import gov.anzong.androidnga.R;
import gov.anzong.androidnga.activity.MainActivity;
import gov.anzong.androidnga.activity.ArticleListActivity;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.junit.Test;
import org.junit.runner.RunWith;
import sp.phone.ui.fragment.dialog.UrlInputDialogFragment;
import sp.phone.view.webview.LocalWebView;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Read-only live-thread diagnosis through Home's actual URL input dialog. */
@RunWith(AndroidJUnit4.class)
public class ReportedThread47998558InstrumentedTest {

    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private static final String URL = "https://bbs.nga.cn/read.php?page=1&tid=47998558";

    @Test public void actualUrlDialogLoadsImagesThenRecordsContinuousScrolling() throws Exception {
        org.junit.Assume.assumeTrue("Live forum read is opt-in", "true".equals(InstrumentationRegistry.getArguments().getString("ngaLiveThread47998558")));
        boolean builtIn = "true".equals(InstrumentationRegistry.getArguments().getString("ngaBuiltinBrowser"));
        File dir = new File(instrumentation.getTargetContext().getExternalFilesDir(null), "thread47998558-diagnosis");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        JSONObject evidence = new JSONObject().put("url", URL).put("forumWrites", false);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(a -> a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
            clickNode("更多选项");
            clickNode("由URL读取");
            scenario.onActivity(activity -> {
                UrlInputDialogFragment dialog = findUrlDialog(activity.getSupportFragmentManager());
                assertNotNull("The real URL dialog must be opened from the menu", dialog);
                EditText field = dialog.requireDialog().findViewById(R.id.et_add_url);
                assertNotNull(field); field.setText(URL);
                View confirm = dialog.requireDialog().findViewById(android.R.id.button1);
                assertNotNull(confirm); assertTrue(confirm.performClick());
            });
            AtomicReference<ArticleListActivity> reader = new AtomicReference<>();
            long deadline = SystemClock.uptimeMillis() + 30_000;
            List<LocalWebView> bodies = new ArrayList<>();
            do {
                instrumentation.runOnMainSync(() -> {
                    for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                        if (activity instanceof ArticleListActivity) {
                            reader.set((ArticleListActivity) activity);
                            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                            bodies.clear(); collect(activity.getWindow().getDecorView(), bodies);
                        }
                    }
                });
                if (reader.get() != null && (builtIn || !bodies.isEmpty())) break;
                SystemClock.sleep(100);
            } while (SystemClock.uptimeMillis() < deadline);
            assertNotNull("URL dialog did not reach ArticleListActivity", reader.get());
            evidence.put("actualTid", reader.get().getIntent().getData().getQueryParameter("tid"));
            assertEquals("47998558", evidence.getString("actualTid"));
            android.webkit.WebView body;
            if (builtIn) {
                body = openBuiltinBrowser();
            } else {
                assertFalse("No actual attached body exists", bodies.isEmpty());
                body = bodies.get(0);
            }
            JSONObject ready = null;
            int stableSamples = 0;
            String lastDocumentSize = null;
            deadline = SystemClock.uptimeMillis() + 30_000;
            do {
                ready = inspect(body);
                // This reported thread was observed with four decoded images out
                // of eight elements. Do not compare an early partially loaded view
                // against the baseline's fully settled main-post height.
                String size = ready == null ? null : ready.optInt("loaded") + ":" + ready.optInt("height");
                if (ready != null && ready.optInt("loaded") >= 4 && ready.optInt("height") > 0) {
                    stableSamples = size.equals(lastDocumentSize) ? stableSamples + 1 : 1;
                    if (stableSamples >= 3) break;
                } else stableSamples = 0;
                lastDocumentSize = size;
                SystemClock.sleep(150);
            } while (SystemClock.uptimeMillis() < deadline);
            evidence.put("ready", ready == null ? JSONObject.NULL : ready);
            final Rect viewport = new Rect();
            instrumentation.runOnMainSync(() -> {
                View root = reader.get().getWindow().getDecorView();
                int[] p = new int[2]; root.getLocationOnScreen(p); viewport.set(p[0], p[1], p[0]+root.getWidth(), p[1]+root.getHeight());
            });
            evidence.put("viewport", viewport.toShortString()).put("activityIdentity", System.identityHashCode(reader.get()));
            File json = new File(dir,"live-thread-summary.json");
            try (java.io.FileWriter out = new java.io.FileWriter(json)) { out.write(evidence.toString(2)); }
            saveScreenshot(dir, "loaded.png", viewport);
            assertNotNull("The actual body returned no document stats", ready);
            assertTrue("The reported thread did not reach its observed settled images: "+ready,
                    ready.optInt("images") >= 4 && ready.optInt("loaded") >= 4 && ready.optInt("height") > 0 && stableSamples >= 3);
            if (builtIn) {
                final android.webkit.WebView browserBody = body;
                instrumentation.runOnMainSync(() -> {
                    assertTrue(browserBody.getGlobalVisibleRect(viewport));
                    int[] root = new int[2]; browserBody.getRootView().getLocationOnScreen(root); viewport.offset(root[0], root[1]);
                });
                evidence.put("entryRoute", "thread-overflow-built-in-browser").put("browserReady", ready).put("viewport", viewport.toShortString());
                SystemClock.sleep(1500);
                saveScreenshot(dir, "builtin-browser-loaded.png", viewport);
            }
            String video = "/sdcard/nga-thread47998558-scroll.mp4";
            android.os.ParcelFileDescriptor recording = instrumentation.getUiAutomation().executeShellCommand("screenrecord --bit-rate 6000000 --time-limit 18 " + video);
            try {
                SystemClock.sleep(400);
                for (int i=0;i<12;i++) {
                    boolean down = i % 6 < 3;
                    int x=viewport.centerX(), from=viewport.top+viewport.height()*(down?3:1)/4, to=viewport.top+viewport.height()*(down?1:3)/4;
                    try (android.os.ParcelFileDescriptor action = instrumentation.getUiAutomation().executeShellCommand("input swipe "+x+" "+from+" "+x+" "+to+" 450")) {
                        try (java.io.FileInputStream wait = new java.io.FileInputStream(action.getFileDescriptor())) { while(wait.read()!=-1){} }
                    }
                    saveScreenshot(dir,"scroll-"+i+".png",viewport);
                }
                evidence.put("after", inspect(body));
                try (java.io.FileInputStream done = new java.io.FileInputStream(recording.getFileDescriptor())) { while(done.read()!=-1){} }
            } finally { recording.close(); }
            evidence.put("video",video).put("completedSwipes",12);
            if (builtIn) {
                clickNode("返回");
                SystemClock.sleep(500);
                AtomicReference<Boolean> back = new AtomicReference<>(false);
                instrumentation.runOnMainSync(() -> back.set(ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).stream().anyMatch(a -> a instanceof ArticleListActivity)));
                assertTrue("Back from built-in browser must return to the native thread", back.get());
                evidence.put("returnedToReader", true);
            }
            try(java.io.FileWriter out=new java.io.FileWriter(json)) { out.write(evidence.toString(2)); }
            System.out.println("NGA_REPORTED_THREAD_47998558="+evidence);
        }
    }
    private UrlInputDialogFragment findUrlDialog(androidx.fragment.app.FragmentManager manager) {
        manager.executePendingTransactions();
        for(androidx.fragment.app.Fragment fragment:manager.getFragments()) {
            if(fragment instanceof UrlInputDialogFragment)return (UrlInputDialogFragment)fragment;
            if(fragment.isAdded()) { UrlInputDialogFragment child=findUrlDialog(fragment.getChildFragmentManager());if(child!=null)return child; }
        }
        return null;
    }
    private android.webkit.WebView openBuiltinBrowser() throws Exception {
        clickNode("使用内置浏览器打开");
        AtomicReference<android.webkit.WebView> browser = new AtomicReference<>();
        long deadline = SystemClock.uptimeMillis() + 35000;
        do {
            instrumentation.runOnMainSync(() -> {
                for (Activity active : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (!(active instanceof com.justwen.androidnga.ui.FragmentTemplateActivity)) continue;
                    android.webkit.WebView candidate = findBrowser(active.getWindow().getDecorView());
                    if (candidate != null && candidate.getUrl() != null && candidate.getUrl().contains("tid=47998558")) browser.set(candidate);
                }
            });
            if (browser.get() != null) return browser.get();
            SystemClock.sleep(150);
        } while (SystemClock.uptimeMillis() < deadline);
        fail("The real thread menu did not open the exact thread in the built-in browser");
        return null;
    }
    private static android.webkit.WebView findBrowser(View view) {
        if (view instanceof android.webkit.WebView && view.isShown()) return (android.webkit.WebView) view;
        if (view instanceof ViewGroup) for (int i=0;i<((ViewGroup)view).getChildCount();i++) {
            android.webkit.WebView found = findBrowser(((ViewGroup)view).getChildAt(i)); if (found != null) return found;
        }
        return null;
    }
    private JSONObject inspect(android.webkit.WebView body) throws Exception {
        CountDownLatch done=new CountDownLatch(1);AtomicReference<String> result=new AtomicReference<>();
        instrumentation.runOnMainSync(()->body.evaluateJavascript("JSON.stringify({images:document.images.length,loaded:Array.from(document.images).filter(i=>i.complete&&i.naturalWidth>0).length,height:document.documentElement.scrollHeight,width:innerWidth,ready:document.readyState})",s->{result.set(s);done.countDown();}));
        if(!done.await(5,TimeUnit.SECONDS))return null;
        Object value=result.get()==null?null:new JSONTokener(result.get()).nextValue();return value instanceof String?new JSONObject((String)value):null;
    }
    private void saveScreenshot(File dir,String name,Rect rect) throws Exception {
        android.graphics.Bitmap whole=instrumentation.getUiAutomation().takeScreenshot();assertNotNull(whole);
        android.graphics.Bitmap crop=android.graphics.Bitmap.createBitmap(whole,rect.left,rect.top,rect.width(),rect.height());
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(new File(dir,name))) { assertTrue(crop.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out)); }
        crop.recycle();whole.recycle();
    }
    private void clickNode(String name) {
        long until=SystemClock.uptimeMillis()+5000;
        do {
            AccessibilityNodeInfo root=instrumentation.getUiAutomation().getRootInActiveWindow();List<AccessibilityNodeInfo> hits=new ArrayList<>();if(root!=null)nodes(root,name,hits);
            for(AccessibilityNodeInfo found:hits) { while(found!=null&&!found.isClickable())found=found.getParent();if(found!=null&&found.performAction(AccessibilityNodeInfo.ACTION_CLICK))return; }
            SystemClock.sleep(40);
        }while(SystemClock.uptimeMillis()<until);
        fail("Actual Home action not available: "+name);
    }
    private void nodes(AccessibilityNodeInfo node,String name,List<AccessibilityNodeInfo> out) {
        if(name.equals(String.valueOf(node.getText()))||name.equals(String.valueOf(node.getContentDescription())))out.add(node);
        for(int i=0;i<node.getChildCount();i++) {AccessibilityNodeInfo child=node.getChild(i);if(child!=null)nodes(child,name,out);}
    }
    private static void collect(View view,List<LocalWebView> out) {
        if(view instanceof LocalWebView&&view.isShown()&&view.isAttachedToWindow())out.add((LocalWebView)view);
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)collect(((ViewGroup)view).getChildAt(i),out);
    }
}
