package gov.anzong.androidnga.ui.reader.body

import android.app.Application
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.core.ast.PostInline
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h892dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PostEmoticonBoundsTest {
    @Test fun allBundledSizesMatchTheActualAssetsIncludingUnlistedFiles() {
        val assets = RuntimeEnvironment.getApplication().assets
        for ((index, label) in EmoticonUtils.EMOTICON_LABEL.withIndex()) {
            val group = label[0]
            val files = assets.list(group).orEmpty().toSet()
            assertTrue(group, files.containsAll(EmoticonUtils.getFileNames(index).asList()))
            for (file in files) {
                val path = "$group/$file"
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
                assertTrue(path, options.outWidth > 0 && options.outHeight > 0)
                assertEquals(path, options.outWidth to options.outHeight, bundledEmoticonBounds(path))
            }
        }
        for (path in listOf("", "a1.gif", "ac/ac01.png", "ac/ac45.png", "a2/a2_06.png", "ng/ng_0.png", "pg/pg1.png")) {
            assertNull(path, bundledEmoticonBounds(path))
        }
    }

    @Test fun coldInlineLayoutReservesExactSizesWithoutOpeningAssetsOnMain() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val samples = listOf(
            PostInline.Emoticon("jojo立2", "a2/a2_38.png", "a2"),
            PostInline.Emoticon("问号大", "ng/ng_38.png", "ng"),
            PostInline.Emoticon("闪光", "ac/ac43.png", "ac"),
            PostInline.Emoticon("legacy", "a1.gif", "legacy"),
        )
        val all = EmoticonUtils.EMOTICON_LABEL.flatMapIndexed { index, (key) ->
            EmoticonUtils.EMOTICON_URL[index].map { (name, file) -> PostInline.Emoticon("$key:$name", "$key/$file", key) }
        }
        var mainAssetReads = 0
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val context = object : ContextWrapper(owner.get()) {
                override fun getAssets(): AssetManager {
                    if (Looper.getMainLooper().isCurrentThread) mainAssetReads++
                    return super.getAssets()
                }
            }
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme(previewDark = true) {
                        val tokens = rememberMiuixPostBodyTokens(16f, isDark = true, emoticonSizeDp = 100)
                        CompositionLocalProvider(LocalContext provides context) {
                            // Size the whole catalog, but limit actual image painting to the first line.
                            PostInlineText(samples + all, tokens, false, emptyList(), PostBodyCallbacks(), maxLines = 1)
                        }
                    }
                }
                window.drawFrames(4)
                val nodes = window.semantics(unmerged = true)
                val measured = samples.map { sample ->
                    nodes.single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(sample.code) == true }.size
                }
                assertEquals(listOf(IntSize(100, 104), IntSize(46, 60), IntSize(100, 86), IntSize(48, 48)), measured)
                assertEquals(0, mainAssetReads)
            }
        }
    }
}
