package gov.anzong.androidnga.util

import android.app.Application
import android.os.Looper
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
import gov.anzong.androidnga.ui.settings.SettingsItem
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import sp.phone.common.UserManagerImpl
import sp.phone.ui.fragment.SettingsFragment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ClassicCacheClearTest.App::class, qualifiers = "zh-rCN",
    instrumentedPackages = ["gov.anzong.androidnga.util"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClassicCacheClearTest {
    class App : Application(), ImageLoaderFactory {
        override fun newImageLoader() = ImageLoader.Builder(this).diskCache {
            DiskCache.Builder().directory(File(cacheDir, AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY))
                .maxSizeBytes(1024L * 1024L).build()
        }.build()
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class, coil.annotation.ExperimentalCoilApi::class)
    @Test fun classicConfirmationClearsManagedImagesAndKeepsOtherFiles() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        UserManagerImpl.getInstance().initialize(app)
        val disk = requireNotNull(Coil.imageLoader(app).diskCache)
        val key = "https://example.invalid/icon.png"
        requireNotNull(disk.openEditor(key)).apply {
            metadata.toFile().writeText("meta")
            data.toFile().writeText("image")
            commit()
        }
        val orphan = File(disk.directory.toFile(), "${"f".repeat(64)}.0.tmp").apply { writeText("orphan") }
        val other = File(app.cacheDir, "not-images").apply { writeText("keep") }
        val draft = File(app.filesDir, "draft").apply { writeText("keep") }
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                WindowRecomposerPolicy.withFactory({ window.recomposer }) {
                    Robolectric.buildActivity(SettingsActivity::class.java).setup().use { controller ->
                        val host = controller.get()
                        assertFalse(host.isMiuixStyle)
                        val fm = host.supportFragmentManager
                        fm.executePendingTransactions()
                        val fragment = fm.fragments.filterIsInstance<SettingsFragment>().single()
                        val clear = fragment.currentCategories().flatMap { it.sections }.flatMap { it.items }
                            .single { it.key == PreferenceKey.KEY_CLEAR_CACHE } as SettingsItem.Action
                        fun choose(button: Int) {
                            clear.onClick()
                            fm.executePendingTransactions()
                            window.drawDialogs()
                            val node = dialogNodes().map { it.second }.single {
                                it.config.contains(SemanticsActions.OnClick) &&
                                    it.config.getOrNull(SemanticsProperties.Text)?.any { it.text == host.getString(button) } == true
                            }
                            assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
                            window.drawDialogs()
                        }
                        choose(android.R.string.cancel)
                        requireNotNull(disk.openSnapshot(key)).close()
                        assertTrue(orphan.isFile)
                        choose(android.R.string.ok)
                        // Classic puts its message in a custom Toast view, not Toast.makeText.
                        @Suppress("DEPRECATION")
                        fun feedback() = (ShadowToast.getLatestToast()?.view as? ViewGroup)
                            ?.children?.filterIsInstance<TextView>()?.singleOrNull()?.text?.toString()
                        for (i in 1..100) {
                            shadowOf(Looper.getMainLooper()).idle()
                            if (feedback()?.contains("缓存") == true) break
                            Thread.sleep(10)
                        }
                        assertEquals("缓存清除成功", feedback())
                        assertNull(disk.openSnapshot(key))
                        assertFalse(orphan.exists())
                        assertEquals("keep", draft.readText())
                        assertEquals("keep", other.readText())
                    }
                }
            }
        }
    }
}
