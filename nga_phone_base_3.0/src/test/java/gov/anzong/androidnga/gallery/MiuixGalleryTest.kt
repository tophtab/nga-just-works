package gov.anzong.androidnga.gallery

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import coil.ImageLoader
import coil.compose.LocalImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.request.SuccessResult
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixGalleryTest {
    @Test fun brokenImageCanRetryWithoutNavigating() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val loads = mutableListOf<String>()
        // Scope Coil to this composition, even if another Robolectric app has already warmed it.
        val loader = ImageLoader.Builder(app)
            .interceptorDispatcher(Dispatchers.Main.immediate)
            .components {
                add(object : Interceptor {
                    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                        val request = chain.request
                        val url = request.data.toString()
                        loads += url
                        return if (loads.count { it == url } == 1) {
                            ErrorResult(null, request, java.io.IOException("offline"))
                        } else {
                            SuccessResult(ColorDrawable(Color.CYAN), request, DataSource.MEMORY)
                        }
                    }
                })
            }.build()
        try {
            verifyRetry(loader, loads)
        } finally {
            loader.shutdown()
        }
    }

    // The production painter uses Coil 2's singleton overload; scope its provider just for this test.
    @Suppress("DEPRECATION")
    private fun verifyRetry(loader: ImageLoader, loads: List<String>) {
        val urls = listOf("file:///nonexistent/first.png", "file:///nonexistent/second.png")
        val pages = mutableListOf<Int>()
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { win ->
                win.setContent {
                    CompositionLocalProvider(LocalImageLoader provides loader) {
                        NgaMiuixTheme {
                            MiuixPage("2 / 2", largeTitle = false) { p ->
                                MiuixImageZoomScreen(p, ImageZoomUiState(urls, 1), 1, pages::add, {}, {})
                            }
                        }
                    }
                }
                fun has(label: String) = win.semantics(true).any { n ->
                    !n.boundsInRoot.isEmpty && n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                }
                win.drawFrames(16)
                assertTrue("error must be visible: calls=${loads}, page=$pages, " +
                    "labels=${win.semantics(true).mapNotNull { it.config.getOrNull(SemanticsProperties.Text) }}",
                    has("图片加载失败"))
                assertTrue("retry must be visible", has("重试"))
                val retry = win.semantics().single { n -> !n.boundsInRoot.isEmpty &&
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "重试" } == true }
                val before = loads.toList()
                assertEquals(1, before.count { it == urls.last() })
                assertTrue(retry.config[SemanticsActions.OnClick].action!!.invoke())
                win.drawFrames(16)
                assertEquals(before + urls.last(), loads)
                assertFalse(has("重试"))
                assertFalse(has("图片加载失败"))
                assertEquals(listOf(1), pages)
            }
        }
    }
}
