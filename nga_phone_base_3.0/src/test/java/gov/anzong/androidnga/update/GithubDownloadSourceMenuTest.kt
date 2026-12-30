package gov.anzong.androidnga.update

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import com.alibaba.fastjson2.JSON
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GithubDownloadSourceMenuTest {
    @Test fun realSheetReselectsAndSwitchesSourcesWithoutDismissing() {
        exercise(miuix = false, glass = false)
        exercise(miuix = false, glass = false, expressive = true)
        exercise(miuix = true, glass = false)
        exercise(miuix = true, glass = true)
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Suppress("DEPRECATION")
    private fun exercise(miuix: Boolean, glass: Boolean, expressive: Boolean = false) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(app)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val old = prefs.getString(key, null)
        val previous = ServiceRegistry.getOrNull<IThemeManagerService>()
        var rendered = true
        ServiceRegistry.register<IThemeManagerService>(object : IThemeManagerService {
            override fun isNightMode() = false
            override fun getThemeIndex() = 2
            override fun getTheme() = 0
            override fun isMiuixStyle() = rendered && miuix
            override fun isExpressiveStyle() = rendered && expressive
        })
        MiuixControls.setGlassEnabled(glass, prefs)
        val requests = LinkedBlockingQueue<String>()
        val finish = CountDownLatch(1)
        val calls = GithubReleaseRepository.newClient().newBuilder().addInterceptor { chain ->
            val url = chain.request().url
            requests.offer(url.toString())
            // Leave each transfer in flight, except the last mirror which exercises automatic fallback.
            if (url.host != "github.akams.cn") finish.await(10, TimeUnit.SECONDS)
            throw IOException("fixture")
        }.build()
        val payload = JSON.parseObject(GithubReleaseParserTest.fixture())
        payload.getJSONArray("assets").getJSONObject(0).put("size", 1_000_000)
        val release = requireNotNull(GithubReleaseParser.parse(payload.toJSONString()))
        val session = GithubInstallSession(SavedStateHandle(), release,
            GithubApkDownloader({ app.cacheDir }, { _, _ -> false }, calls))
        try {
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
                val host = controller.get()
                MiuixComposeTestWindow(host).use { window ->
                    WindowRecomposerPolicy.withFactory({ window.recomposer }) {
                        // Inject the transport through the real background-reclaim path, before the first frame.
                        BackgroundUpdate.keep(host, session)
                        val fragment = GithubUpdateSheetFragment.newInstance(release)
                        fragment.showNow(host.supportFragmentManager, GithubUpdateSheetFragment.TAG)
                        window.drawDialogs()
                        assertEquals(!miuix, fragment.showsDialog)
                        assertNull(BackgroundUpdate.release)
                        window.exerciseMenu(fragment, session, requests, glass)
                    }
                }
            }
        } finally {
            BackgroundUpdate.reclaim(release, SavedStateHandle())?.close()
            session.close()
            finish.countDown()
            rendered = false
            if (previous != null) ServiceRegistry.register<IThemeManagerService>(previous)
            prefs.edit().putString(key, old).commit()
        }
    }

    private fun MiuixComposeTestWindow.exerciseMenu(
        fragment: GithubUpdateSheetFragment,
        session: GithubInstallSession,
        requests: LinkedBlockingQueue<String>,
        glass: Boolean,
    ) {
        val app = decor.context
        val labels = listOf("github.com", "gh-proxy.com", "ghproxy.net", "github.akams.cn").associateWith { host ->
            if (host == "github.com") app.getString(R.string.github_updater_direct)
            else app.getString(R.string.github_updater_mirror, host)
        }

        fun expectRequest(prefix: String) {
            assertEquals(prefix + session.release.apkUrl, requests.poll(3, TimeUnit.SECONDS))
            drawDialogs()
        }

        fun choose(current: String, choice: String) {
            val anchor = rows { it == app.getString(R.string.github_updater_transfer, current) }.single()
            tap(anchor, .7f) // Hostname, not the arrow or the sheet's drag region.
            val options = labels.mapValues { (host, label) ->
                val option = rows { it == label }.single()
                val (root, node) = option
                assertEquals(label, host == current, node.config[SemanticsProperties.Selected])
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(requireNotNull(node.config[SemanticsActions.GetTextLayoutResult].action).invoke(layouts))
                val layout = layouts.single()
                assertFalse("Clipped $label", layout.didOverflowHeight || layout.isLineEllipsized(0))
                assertTrue(layout.getLineRight(0) <= layout.size.width + 1f)
                assertEquals("Only glass shares the anchor window", glass, root.rootView === anchor.first.rootView)
                option
            }
            tap(options.getValue(choice))
            assertTrue(rows { it in labels.values }.isEmpty())
            assertTrue(fragment.isAdded && !fragment.isRemoving)
            assertNull(BackgroundUpdate.release)
        }

        tap(rows { it == app.getString(R.string.github_updater_update) }.single())
        expectRequest("")
        choose("github.com", "github.com")
        expectRequest("")
        choose("github.com", "ghproxy.net")
        expectRequest("https://ghproxy.net/")
        choose("ghproxy.net", "ghproxy.net")
        expectRequest("https://ghproxy.net/")
        choose("ghproxy.net", "github.com")
        expectRequest("")
        choose("github.com", "gh-proxy.com")
        expectRequest("https://gh-proxy.com/")
        choose("gh-proxy.com", "github.akams.cn")
        expectRequest("https://github.akams.cn/")
        expectRequest("")
        assertEquals("github.com", session.ui.value.progress?.host)
        tap(rows { it == app.getString(R.string.github_updater_cancel_download) }.single())
        assertFalse(fragment.isAdded)
        assertNull(BackgroundUpdate.release)
    }

    private fun rows(match: (String) -> Boolean) = dialogNodes().filter { (_, node) ->
        !node.boundsInRoot.isEmpty && node.config.getOrNull(SemanticsProperties.Text)?.any { match(it.text) } == true
    }

    private fun MiuixComposeTestWindow.tap(target: Pair<View, SemanticsNode>, fraction: Float = .5f) {
        val (root, node) = target
        assertTrue(node.config.contains(SemanticsActions.OnClick))
        val b = node.boundsInRoot
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                b.left + b.width * fraction, b.center.y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { root.dispatchTouchEvent(event) } finally { event.recycle() }
            drawDialogs(1)
        }
        drawDialogs()
    }
}
