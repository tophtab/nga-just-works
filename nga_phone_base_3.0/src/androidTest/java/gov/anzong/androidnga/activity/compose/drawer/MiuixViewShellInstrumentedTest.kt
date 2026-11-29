package gov.anzong.androidnga.activity.compose.drawer

import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.FragmentTemplateActivity
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.activity.fragment.ForumWebFragment
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Exercises the real built-in browser host with an entirely offline, scrolling document. */
@RunWith(AndroidJUnit4::class)
class MiuixViewShellInstrumentedTest {
    @Test fun builtInBrowserRetainsItsDocumentAndChromeWhileScrolling() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertTrue("Run against an explicitly configured Miuix debug target", NgaUiStyle.isMiuix())
        run {
            val svg = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='320' height='600'%3E%3Crect width='320' height='600' fill='%233333ff'/%3E%3C/svg%3E"
            val html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>" +
                "<style>body{margin:0;background:#ff3333}img{display:block;width:100%;height:600px}div{height:400px;background:#ff3333}</style>" +
                "</head><body>" + (0 until 12).joinToString("") { "<div>offline fixture $it</div><img src=\"$svg\">" } + "</body></html>"
            val intent = Intent(context, FragmentTemplateActivity::class.java)
                .putExtra("fragment", ForumWebFragment::class.java.name)
                .putExtra("title", "Offline browser fixture")
                // The real fragment performs its ordinary loadUrl; no network or test-only renderer.
                .putExtra("url", "data:text/html;charset=utf-8;base64," + android.util.Base64.encodeToString(html.toByteArray(), android.util.Base64.NO_WRAP))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ActivityScenario.launch<FragmentTemplateActivity>(intent).use { scenario ->
                val web = AtomicReference<WebView>()
                val deadline = SystemClock.uptimeMillis() + 15_000
                var dom: JSONObject? = null
                while (SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { activity -> web.set(findWebView(activity.window.decorView)) }
                    web.get()?.let { dom = inspect(it) }
                    if (dom?.optInt("loaded") == 12 && dom!!.optInt("height") > 5000) break
                    SystemClock.sleep(60)
                }
                assertNotNull("The production browser fragment must attach a WebView", web.get())
                assertEquals("All offline images must decode before scrolling", 12, dom?.optInt("loaded"))
                assertTrue("Document must really scroll", dom!!.getInt("height") > 5000)
                val original = dom!!.getString("identity")
                val bounds = Rect()
                scenario.onActivity {
                    val view = web.get()
                    assertTrue("Browser remains hardware accelerated", view.isHardwareAccelerated)
                    assertTrue(view.getGlobalVisibleRect(bounds))
                    val rootLocation = IntArray(2)
                    view.rootView.getLocationOnScreen(rootLocation)
                    bounds.offset(rootLocation[0], rootLocation[1])
                }
                println("NGA_BUILTIN_BROWSER_SCREEN_BOUNDS=$bounds")
                assertTrue("Browser must stay below the native shell's top bar", bounds.top > 0)
                // ActivityScenario being resumed does not mean its WSA window transition is done.
                instrumentation.waitForIdleSync()
                SystemClock.sleep(1500)
                val video = "/sdcard/nga-builtin-browser-fixture.mp4"
                val recordingFailure = AtomicReference<Throwable>()
                val recorder = Thread {
                    try {
                        val descriptor = instrumentation.uiAutomation.executeShellCommand("screenrecord --bit-rate 4000000 --time-limit 8 $video")
                        android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                            val buffer = ByteArray(4096)
                            while (input.read(buffer) != -1) Unit
                        }
                    } catch (failure: Throwable) {
                        recordingFailure.set(failure)
                    }
                }
                recorder.start()
                SystemClock.sleep(600)
                val top = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                val markerX = bounds.centerX()
                val markerY = bounds.top - 12
                val markerColor = top.getPixel(markerX, markerY)
                top.recycle()
                repeat(24) { step ->
                    instrumentation.runOnMainSync {
                        web.get().evaluateJavascript("scrollTo(0,${if (step % 2 == 0) 600 else 0});void 0", null)
                    }
                    SystemClock.sleep(60)
                    val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                    if (step == 0) {
                        java.io.File(context.getExternalFilesDir(null), "builtin-browser-fixture.png").outputStream().use {
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                        }
                    }
                    assertEquals("WebView repaint must not escape into the top bar at step $step", markerColor, bitmap.getPixel(markerX, markerY))
                    var colored = 0
                    var samples = 0
                    for (y in bounds.top + 16 until bounds.bottom - 16 step 12) {
                        for (x in bounds.left + 16 until bounds.right - 16 step 12) {
                            val color = bitmap.getPixel(x, y)
                            if ((Color.red(color) > 200 && Color.blue(color) < 100) ||
                                (Color.blue(color) > 200 && Color.red(color) < 100)) colored++
                            samples++
                        }
                    }
                    bitmap.recycle()
                    assertTrue("The real browser viewport blanked at step $step: $colored/$samples", samples > 0 && colored > samples * 9 / 10)
                }
                val after = inspect(web.get())
                assertEquals("Scroll invalidations must not reload the document", original, after.getString("identity"))
                assertEquals(12, after.getInt("loaded"))
                recorder.join(15_000)
                assertFalse("Offline browser recording did not finish", recorder.isAlive)
                assertNull("Offline browser recording failed", recordingFailure.get())
                val evidence = JSONObject()
                    .put("entryRoute", "FragmentTemplateActivity/ForumWebFragment")
                    .put("offline", true).put("samples", 24).put("images", 12)
                    .put("viewport", org.json.JSONArray(listOf(bounds.left, bounds.top, bounds.right, bounds.bottom)))
                    .put("video", video).put("identityRetained", true)
                java.io.File(context.getExternalFilesDir(null), "builtin-browser-fixture.json").writeText(evidence.toString(2))
                println("NGA_BUILTIN_BROWSER_FIXTURE images=12 samples=24 viewport=$bounds identityRetained=true")
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, scenario.state)
            }
        }
    }

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findWebView(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    private fun inspect(view: WebView): JSONObject {
        val done = CountDownLatch(1)
        val result = AtomicReference<String>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.evaluateJavascript("JSON.stringify({loaded:Array.from(document.images).filter(i=>i.complete&&i.naturalWidth>0).length,height:document.documentElement.scrollHeight,identity:performance.timeOrigin.toString()})") {
                result.set(it)
                done.countDown()
            }
        }
        assertTrue("Browser DOM query timed out", done.await(5, TimeUnit.SECONDS))
        return JSONObject(JSONTokener(result.get()).nextValue() as String)
    }
}
