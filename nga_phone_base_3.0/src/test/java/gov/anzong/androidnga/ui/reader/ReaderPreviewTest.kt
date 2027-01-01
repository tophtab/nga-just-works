package gov.anzong.androidnga.ui.reader

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import coil.ImageLoader
import coil.compose.LocalImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.SuccessResult
import coil.size.Size
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.PostDocument
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowKind
import sp.phone.mvp.model.thread.ArticleRowPresentation

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderPreviewTest {
    private fun floor(id: Int) = ArticleFloorItem(
        ThreadRowInfo().apply {
            pid = id; tid = 103; lou = 1; authorid = 42; content = "正文"
            presentation = ArticleRowPresentation(ArticleRowKind.POST, true, true, true, true, false)
        },
        1, id, 103, "作者", "42", false, false, "10:30", "#1", 3,
        deviceSummary = "", avatarUrl = null, document = PostDocument(emptyList()),
        allImageUrls = emptyList(), isSignatureVisible = false, isPinned = false, hasAlterInfo = false,
    )

    private val urls = List(36) { "file:///preview/$it.jpg" }
    private val full = urls.map { it.replace("preview", "full") }
    private val initial = ArticleReaderUiState(tid = 103, isMiuixStyle = true, showAvatars = false)
    private val state = mutableStateOf(initial)
    private val requests = mutableListOf<Pair<String, Size>>()
    private var release = CompletableDeferred<Unit>()

    private fun page(count: Int): ArticlePageState.Content {
        val doc = PostDocument(List(count) { PostBlock.ImageBlock(urls[it], full[it], "配图 $it") }, imageUrls = full.take(count))
        return ArticlePageState.Content(1, ThreadData(), listOf(floor(109).copy(document = doc, allImageUrls = doc.imageUrls)))
    }

    @Suppress("DEPRECATION")
    private fun render(callbacks: ArticleReaderCallbacks = ArticleReaderCallbacks(), check: MiuixComposeTestWindow.() -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val bitmap = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.GREEN)
        val loader = ImageLoader.Builder(app).interceptorDispatcher(Dispatchers.Main.immediate).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): SuccessResult {
                    requests += chain.request.data.toString() to chain.size
                    release.await()
                    val drawable = BitmapDrawable(app.resources, bitmap)
                    return SuccessResult(drawable, chain.request, DataSource.MEMORY)
                }
            })
        }.build()
        try {
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { host ->
                MiuixComposeTestWindow(host.get()).use { window ->
                    window.setContent {
                        CompositionLocalProvider(LocalImageLoader provides loader) {
                            ArticleReaderScreen(state.value, false, null, callbacks)
                        }
                    }
                    window.drawFrames(20)
                    window.check()
                }
            }
        } finally {
            release.complete(Unit)
            loader.shutdown()
        }
    }

    private fun MiuixComposeTestWindow.image(i: Int) = semantics(true).single {
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("配图 $i") == true
    }

    @Test fun firstWindowLoadsNearImagesThenScrollKeepsOriginalGalleryAndLinks() {
        state.value = initial.copy(pages = mapOf(1 to page(urls.size)))
        var opened: Pair<String, List<String>>? = null
        render(ArticleReaderCallbacks(onImageClick = { url, items -> opened = url to items })) {
            val visible = urls.indices.filter { !image(it).boundsInWindow.isEmpty }
            val first = requests.map { it.first }
            assertTrue(visible.isNotEmpty() && visible.all { urls[it] in first })
            assertTrue("far image requested: ${first.size}", first.size < urls.size && urls.last() !in first)
            val scroll = semantics(true).single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                .config[SemanticsActions.ScrollBy].action!!
            assertTrue(scroll(0f, 50000f))
            drawFrames(48)
            assertTrue(urls.last() in requests.map { it.first })
            val last = image(urls.lastIndex)
            assertFalse(last.boundsInWindow.isEmpty)
            assertTrue(last.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(full.last() to full, opened)
            assertTrue(scroll(0f, -50000f))
            drawFrames(48)
            assertFalse(image(0).boundsInWindow.isEmpty)
        }
    }

    @Test fun offLoadsNothingAndPreviewDecodeIsBoundedWhenEnabled() {
        state.value = initial.copy(pages = mapOf(1 to page(1)), showImages = false)
        render {
            assertTrue(requests.isEmpty())
            state.value = state.value.copy(showImages = true)
            drawFrames(12)
            assertEquals(urls.first(), requests.single().first)
            assertNotEquals(Size.ORIGINAL, requests.single().second)
        }
    }

    @Test fun returningToPageReservesKnownGeometryButAnotherThreadDoesNot() {
        val loaded = initial.copy(pages = mapOf(1 to page(1)))
        state.value = loaded
        render {
            val placeholder = image(0).size
            release.complete(Unit)
            drawFrames(10)
            val display = image(0).size
            assertTrue(display.height > placeholder.height)
            release = CompletableDeferred()
            state.value = initial.copy(pages = mapOf(1 to ArticlePageState.Loading))
            drawFrames(5)
            state.value = loaded
            drawFrames(10)
            assertEquals(display, image(0).size)
            state.value = loaded.copy(tid = 104)
            drawFrames(10)
            assertEquals(placeholder, image(0).size)
        }
    }

    @Test fun errorOffersRetryForCurrentSourceAndCacheExit() {
        val retried = mutableListOf<Int>()
        var exits = 0
        state.value = initial.copy(pages = mapOf(1 to ArticlePageState.Error(1, "offline")))
        render(ArticleReaderCallbacks(onRefreshPage = { retried += it }, onBack = { exits++ })) {
            fun click(text: String) {
                val item = semantics().single { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }
                assertTrue(item.config[SemanticsActions.OnClick].action!!.invoke())
            }
            click("重试")
            click("重试")
            drawFrames(5)
            click("重试")
            assertEquals(listOf(1), retried)
            state.value = state.value.copy(isCacheMode = true)
            drawFrames(12)
            click("重新读取缓存")
            click("返回缓存列表")
            assertEquals(listOf(1, 1), retried)
            assertEquals(1, exits)
        }
    }

    @Test fun simultaneousDuplicatesShareTheSamePreviewLoad() {
        val item = page(1)
        val doc = item.floors.single().document
        val duplicates = doc.copy(blocks = List(3) { doc.blocks.first() })
        state.value = initial.copy(pages = mapOf(1 to item.copy(floors = listOf(item.floors.single().copy(document = duplicates)))))
        render {
            assertEquals(1, requests.size)
            release.complete(Unit)
            drawFrames(12)
            val visible = semantics(true).filter { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("配图 0") == true }
            assertEquals(3, visible.size)
            assertEquals(1, visible.map { it.size }.distinct().size)
            assertEquals(1, requests.size)
        }
    }

    @Test fun videoProtectionFollowsPagerSlotsAndSpansTheWholeTransition() {
        val base = page(1)
        val pages = mutableMapOf<Int, ArticlePageState>(1 to base)
        val slots = listOf(1, 7, 31, 88)
        fun safe(index: Int, moving: Boolean = false) = canSampleReaderPages(pages, slots, index, moving)
        assertTrue(safe(0, moving = true))
        pages[31] = base.copy(page = 31, hasNativeVideo = true)
        assertTrue(safe(0))
        assertFalse(safe(0, moving = true))
        for (slot in 1..3) assertFalse("current or adjacent slot $slot", safe(slot))
        assertTrue(safe(0)) // reversal
        pages.remove(31)
        assertTrue(safe(2))
    }

    @Test fun galleryThumbnailsDeferFarRowsAndKeepTheSelectedOriginal() {
        val first = page(urls.size).floors.single()
        val gallery = PostBlock.Album(null, urls.indices.map { PostBlock.ImageBlock(urls[it], full[it], "相片 $it") })
        val item = first.copy(document = PostDocument(listOf(gallery), imageUrls = full))
        val content = ArticlePageState.Content(1, ThreadData(), listOf(item))
        var opened: Pair<String, List<String>>? = null
        state.value = initial.copy(pages = mapOf(1 to content))
        render(ArticleReaderCallbacks(onImageClick = { url, images -> opened = url to images })) {
            assertTrue(requests.isNotEmpty() && requests.size < urls.size)
            assertFalse(requests.any { it.first == urls.last() })
            val scroll = semantics(true).single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                .config[SemanticsActions.ScrollBy].action!!
            assertTrue(scroll(0f, 50000f))
            drawFrames(48)
            val last = semantics().single {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("相片 ${urls.lastIndex}") == true
            }
            assertTrue(requests.any { it.first == urls.last() })
            assertTrue(last.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(full.last() to full, opened)
        }
    }

    @Test fun sameAlbumThumbnailsShareOneLoadButKeepTheirOwnTargetsAndCrop() {
        val pictures = List(3) { PostBlock.ImageBlock(urls[0], full[it], "相册 $it") }
        val originals = pictures.map { it.fullUrl }
        val doc = PostDocument(listOf(PostBlock.Album(null, pictures)), imageUrls = originals)
        val item = floor(109).copy(document = doc, allImageUrls = originals)
        val content = ArticlePageState.Content(1, ThreadData(), listOf(item))
        state.value = initial.copy(pages = mapOf(1 to content), showImages = false)
        var opened: Pair<String, List<String>>? = null
        render(ArticleReaderCallbacks(onImageClick = { url, list -> opened = url to list })) {
            assertTrue(requests.isEmpty())
            state.value = state.value.copy(showImages = true)
            drawFrames(16)
            assertEquals("Identical pending thumbnails", 1, requests.size)
            release.complete(Unit)
            drawFrames(14)
            val bitmap = capture()
            try {
                pictures.indices.forEach { i ->
                    val slot = semantics().single {
                        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("相册 $i") == true
                    }
                    val b = slot.boundsInWindow
                    assertEquals(b.width, b.height, 1f)
                    assertEquals(Size(b.width.toInt(), b.height.toInt()), requests.single().second)
                    // A 16:9 bitmap must cover the square, including the top edge.
                    assertEquals(android.graphics.Color.GREEN, bitmap.getPixel(b.center.x.toInt(), b.top.toInt() + 4))
                    assertTrue(slot.config[SemanticsActions.OnClick].action!!.invoke())
                    assertEquals(full[i] to originals, opened)
                }
            } finally { bitmap.recycle() }
        }
    }
}
