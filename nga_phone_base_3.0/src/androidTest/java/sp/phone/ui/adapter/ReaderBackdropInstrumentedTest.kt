package sp.phone.ui.adapter

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import android.widget.ScrollView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color as ComposeColor

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.view.webview.LocalWebView
import sp.phone.view.webview.WebViewClientEx
import gov.anzong.androidnga.ui.miuix.readerContentViewport
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.json.JSONTokener

/** Actual AndroidView/WebView rendered within the production backdrop-recording modifier. */
@RunWith(AndroidJUnit4::class)
class ReaderBackdropInstrumentedTest {
    @Test fun retainedWebDocumentRendersInsideComposeWithoutBlanking() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val capture = InstrumentationRegistry.getArguments().getString("ngaCaptureReader", "true") == "true"
        val pageReady = CountDownLatch(1)
        val documentStarts = AtomicInteger()
        var rootView: ComposeView? = null
        var web: LocalWebView? = null
        var scroll: ScrollView? = null
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContentView(ComposeView(activity).apply {
                    rootView = this
                    setContent {
                        NgaMiuixTheme {
                            val chrome = rememberMiuixChromeSurface()
                            Box(Modifier.fillMaxSize().then(if (capture) chrome.contentModifier else Modifier)) {
                                Box(Modifier.matchParentSize().background(ComposeColor.Green))
                                AndroidView(factory = { context ->
                                    val body = LocalWebView(context).also { web = it }
                                    body.setBackgroundColor(Color.WHITE)
                                    body.webViewClient = object : WebViewClientEx() {
                                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                            documentStarts.incrementAndGet()
                                            super.onPageStarted(view, url, favicon)
                                        }
                                        override fun onPageFinished(view: WebView, url: String?) {
                                            super.onPageFinished(view, url)
                                            pageReady.countDown()
                                        }
                                    }
                                    val host = ScrollView(context).also { scroll = it }
                                    host.addView(body, android.widget.FrameLayout.LayoutParams(-1, -2))
                                    val svg = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='320' height='600'%3E%3Crect width='320' height='600' fill='%233333ff'/%3E%3C/svg%3E"
                                    val html = buildString {
                                        append("<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>body{margin:0}img{display:block;width:100%;height:600px}div{height:400px;background:#ff3333}</style></head><body>")
                                        repeat(12) { append("<div>fixture $it</div><img src=\"$svg\">") }
                                        append("</body></html>")
                                    }
                                    body.loadDataWithBaseURL("https://fixture.invalid/", html, "text/html", "UTF-8", null)
                                    host
                                }, modifier = Modifier.fillMaxSize().padding(top = 64.dp, bottom = 64.dp).readerContentViewport())
                            }
                        }
                    }
                })
            }
            assertTrue("Fixture document did not finish", pageReady.await(12, TimeUnit.SECONDS))
            var document: JSONObject? = null
            val decodeDeadline = SystemClock.uptimeMillis() + 5000
            do {
                val ready = CountDownLatch(1)
                val result = AtomicReference<String>()
                instrumentation.runOnMainSync {
                    web!!.evaluateJavascript("JSON.stringify({images:document.images.length,loaded:Array.from(document.images).filter(i=>i.complete&&i.naturalWidth>0).length,height:document.documentElement.scrollHeight,width:innerWidth,rects:Array.from(document.images).map(i=>({top:i.getBoundingClientRect().top+scrollY,height:i.getBoundingClientRect().height}))})") {
                        result.set(it); ready.countDown()
                    }
                }
                assertTrue("Image readiness script did not complete", ready.await(5, TimeUnit.SECONDS))
                val value = result.get()?.let { JSONTokener(it).nextValue() }
                document = (value as? String)?.let(::JSONObject)
                if (document?.optInt("images") == 12 && document?.optInt("loaded") == 12) break
                SystemClock.sleep(40)
            } while (SystemClock.uptimeMillis() < decodeDeadline)
            val dom = requireNotNull(document) { "No actual fixture document was inspected" }
            assertEquals("Fixture must contain twelve images", 12, dom.getInt("images"))
            assertEquals("Every image must decode, not just leave a colored WebView background", 12, dom.getInt("loaded"))
            var height = 0
            val until = SystemClock.uptimeMillis() + 5000
            do {
                instrumentation.runOnMainSync { height = web!!.height }
                if (height > 5000) break
                SystemClock.sleep(40)
            } while (SystemClock.uptimeMillis() < until)
            println("NGA_READER_BACKDROP capture=$capture dom=$dom height=$height")
            assertTrue("DOM loaded but recorded AndroidView did not measure: capture=$capture, height=$height", height > 5000)
            val initialStarts = documentStarts.get()
            repeat(48) { frame ->
                instrumentation.runOnMainSync { scroll!!.scrollTo(0, (if (frame % 24 < 12) frame % 12 else 11 - frame % 12) * 750) }
                SystemClock.sleep(16)
            }
            repeat(8) { step ->
                var cssScale = 1f
                instrumentation.runOnMainSync {
                    cssScale = web!!.width.toFloat() / dom.getInt("width")
                    scroll!!.scrollTo(0, (dom.getJSONArray("rects").getJSONObject(step).getDouble("top") * cssScale).toInt())
                }
                SystemClock.sleep(100)
                val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                val p = IntArray(2); val size = IntArray(2)
                instrumentation.runOnMainSync { scroll!!.getLocationOnScreen(p); size[0] = scroll!!.width; size[1] = scroll!!.height }
                var blue = 0; var count = 0
                val imageBottom = minOf(size[1] / 2, (200 * cssScale).toInt())
                for (y in p[1] + (24 * cssScale).toInt() until p[1] + imageBottom step 10) {
                    for (x in p[0] + size[0] / 4 until p[0] + size[0] * 3 / 4 step 10) {
                        val color = bitmap.getPixel(x, y)
                        if (Color.blue(color) > 220 && Color.red(color) < 90 && Color.green(color) < 90) blue++
                        count++
                    }
                }
                bitmap.recycle()
                assertTrue("Decoded blue image is absent at image=$step, capture=$capture, blue=$blue/$count", count > 0 && blue > count * 9 / 10)
                // A real WebView background draw must not clear earlier Compose
                // pixels above its AndroidView viewport when it invalidates.
                val boundary = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                val origin = IntArray(2)
                instrumentation.runOnMainSync { rootView!!.getLocationOnScreen(origin) }
                val marker = boundary.getPixel(origin[0] + 50, origin[1] + 20)
                if (step == 7) {
                    val size = IntArray(2)
                    instrumentation.runOnMainSync { size[0] = rootView!!.width; size[1] = rootView!!.height }
                    val cropped = Bitmap.createBitmap(boundary, origin[0], origin[1], size[0], size[1])
                    java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "reader-viewport-boundary.png")
                        .outputStream().use { cropped.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    cropped.recycle()
                }
                boundary.recycle()
                assertTrue("WebView repainted outside its viewport: color=${Integer.toHexString(marker)}, capture=$capture",
                    Color.green(marker) > 200 && Color.red(marker) < 50)
            }
            assertEquals("Viewport clipping must not reload the document", initialStarts, documentStarts.get())
            instrumentation.runOnMainSync { (web!!.parent as? ViewGroup)?.removeView(web); web!!.destroy() }
        }
    }
}
