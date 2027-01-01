package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.EditText
import androidx.appcompat.view.SupportMenuInflater
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.core.view.allViews
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import sp.phone.ai.AiConfig
import sp.phone.ai.AiConfigAndPromptTest.MemoryFile
import sp.phone.ai.AiConfigAndPromptTest.MemoryKeys
import sp.phone.ai.AiConfigStore
import sp.phone.ai.AiError
import sp.phone.ai.AiSummaryClient
import sp.phone.ui.fragment.SettingsAiFragment
import sp.phone.ui.fragment.SettingsFragment
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class MiuixAiSettingsFlowTest : AiSettingsWindow() {
    @Test @Config(instrumentedPackages = ["gov.anzong.androidnga.ui.miuix"])
    fun hubSearchAndSummaryFallbackOpenTheSameEditorWithoutLosingModelSearch() {
        val hub = SettingsFragment()
        withSettings(fragment = hub) { host ->
            fun verifyLaunch() {
                val intent = shadowOf(host).nextStartedActivity
                assertEquals(LauncherSubActivity::class.java.name, intent.component?.className)
                assertEquals(SettingsAiFragment::class.java.name, intent.getStringExtra("fragment"))
            }
            val title = host.getString(R.string.ai_settings_title)
            val model = "fixture-" + "model".repeat(14) + "family-7" + "xyz".repeat(24) + "-latest"
            ReflectionHelpers.setField(hub, "cachedAiModel", model)
            replace("family-7")
            drawFrames(36)
            val found = action(title)
            assertTrue("Keep a compact summary and a searchable full ID", found.config[SemanticsProperties.Text].any {
                it.text.startsWith("fixture-") && it.text.endsWith("-latest") && it.text.length < 70
            })
            found.click()
            verifyLaunch()
            replace("")
            drawFrames(28)
            val list = nodes().first { it.config.contains(SemanticsActions.ScrollToIndex) }
            assertTrue(list.config[SemanticsActions.ScrollToIndex].action!!.invoke(5))
            drawFrames(24)
            action(title).click()
            verifyLaunch()
            SettingsAiFragment.open(host)
            verifyLaunch()
        }
    }

    @Test fun discoverTestAndExplicitSaveUseOneDraftWithoutPersistingDuringTesting() = withSettings(true) { host ->
        MockWebServer().use { server ->
            server.start(InetAddress.getLoopbackAddress(), 0)
            val endpoint = server.url("/v1/chat/completions")
            val client = AiSummaryClient(endpoint, 5000L)
            val store = AiConfigStore(MemoryFile(), MemoryKeys())
            val fragment = host.supportFragmentManager.findFragmentByTag("ai")!!
            ReflectionHelpers.setField(fragment, "configStore", store)
            ReflectionHelpers.setField(fragment, "client", client)
            val dispatcher = client.transportForTest().dispatcher
            fun request(label: String, path: String, response: MockResponse, busy: Boolean = false) {
                val done = CountDownLatch(1)
                dispatcher.idleCallback = Runnable { done.countDown() }
                if (!busy) server.enqueue(response)
                action(label).click()
                try {
                    assertEquals(path, server.takeRequest(3, TimeUnit.SECONDS)?.path)
                    if (busy) {
                        drawFrames(12)
                        assertTrue(action(label).config.contains(SemanticsProperties.Disabled))
                        assertTrue("In-flight progress must be exposed to accessibility", nodes().any {
                            it.hasText(host.getString(R.string.ai_settings_testing)) &&
                                it.config.contains(SemanticsProperties.ProgressBarRangeInfo)
                        })
                    }
                } finally {
                    if (busy) server.enqueue(response)
                }
                assertTrue(done.await(5, TimeUnit.SECONDS))
                drawDialogs()
            }
            val ok = host.getString(android.R.string.ok)
            val model = host.getString(R.string.ai_settings_model_title)
            val test = host.getString(R.string.ai_settings_test_title)
            action(host.getString(R.string.ai_settings_endpoint_title)).click()
            drawDialogs()
            replace(endpoint.toString())
            action(ok).click()
            drawDialogs()
            action(host.getString(R.string.ai_settings_key_title)).click()
            drawDialogs()
            password().setText("offline-fixture")
            action(ok).click()
            drawDialogs()
            request(model, "/v1/models", MockResponse().setBody("""{"data":[{"id":"fixture-model"}]}"""))
            action("fixture-model").click()
            drawDialogs(12)
            action(ok).click()
            drawDialogs()
            assertTrue(action(model).hasText("fixture-model"))
            request(test, "/v1/chat/completions", MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":"response"}}]}"""), busy = true)
            assertTrue(nodes().any { it.hasText(host.getString(R.string.ai_settings_test_success_unsaved)) })
            assertNull(store.load())
            nodes().single {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(host.getString(R.string.ai_settings_save_title)) == true &&
                    it.config.contains(SemanticsActions.OnClick)
            }.click()
            drawFrames(16)
            assertEquals("fixture-model", store.load()?.model)
            assertTrue(action(host.getString(R.string.ai_settings_key_title)).hasText(host.getString(R.string.ai_settings_key_saved)))
            request(test, "/v1/chat/completions", MockResponse().setResponseCode(401).setBody("private-body"))
            assertTrue(nodes().any { it.hasText(AiError.AUTHENTICATION.message) })
            assertTrue(nodes().none { it.hasText("private-body") || it.hasText("offline-fixture") })
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun settingsHubUpdatesAiModelFromSummarySnapshotWithoutMainThreadReload() {
        AiConfigStore.resetSummaryForTest()
        val store = AiConfigStore(MemoryFile(), MemoryKeys())
        try {
            val hub = SettingsFragment()
            withSettings(fragment = hub) { _ ->
                store.save(AiConfig("https://example.test/v1", "sk-1", "async-summary-model"))
                drawFrames(12)
                assertEquals("async-summary-model", ReflectionHelpers.getField<String?>(hub, "cachedAiModel"))

                store.clear()
                drawFrames(12)
                assertNull(ReflectionHelpers.getField<String?>(hub, "cachedAiModel"))
            }
        } finally {
            AiConfigStore.resetSummaryForTest()
        }
    }
}

internal abstract class AiSettingsWindow {
    class Host : FragmentActivity(), MiuixChromeOwner {
        override val isMiuixStyle = true
        override val miuixChrome = MiuixChromeState()
        override fun getMenuInflater() = SupportMenuInflater(this)
        override fun onTitleChanged(title: CharSequence?, color: Int) {
            super.onTitleChanged(title, color)
            miuixChrome.updateTitle(title)
        }
    }

    protected fun password() = WindowInspector.getGlobalWindowViews().asSequence()
        .flatMap { it.allViews }.filterIsInstance<EditText>().single()

    protected fun nodes() = dialogNodes().map { it.second }
    protected fun SemanticsNode.hasText(label: String) =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    protected fun action(label: String) = nodes().single {
        it.hasText(label) && it.config.contains(SemanticsActions.OnClick) && !it.boundsInWindow.isEmpty
    }
    protected fun SemanticsNode.click() = assertTrue(config[SemanticsActions.OnClick].action!!.invoke())
    protected fun field() = nodes().single { it.config.contains(SemanticsActions.SetText) }
    protected fun replace(value: String) = assertTrue(field().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(value)))

    @Suppress("DEPRECATION")
    protected fun withSettings(
        glass: Boolean = false,
        fragment: BasePreferenceFragment = SettingsAiFragment(),
        check: MiuixComposeTestWindow.(Host) -> Unit,
    ) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(app)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val before = prefs.getString(key, null)
        try {
            MiuixControls.setGlassEnabled(glass, prefs)
            Robolectric.buildActivity(Host::class.java).setup().use { owner ->
                val host = owner.get()
                MiuixComposeTestWindow(host).use { window ->
                    if (fragment is SettingsFragment) AppDatabase.init(app)
                    host.supportFragmentManager.beginTransaction().add(fragment, "ai").commitNow()
                    val view = fragment.requireView() as ComposeView
                    view.setParentCompositionContext(window.recomposer)
                    host.addContentView(view, ViewGroup.LayoutParams(-1, -1))
                    try {
                        window.drawFrames(24)
                        window.check(host)
                    } finally {
                        host.supportFragmentManager.beginTransaction().remove(fragment).commitNow()
                        (view.parent as? ViewGroup)?.removeView(view)
                    }
                }
            }
        } finally {
            prefs.edit().putString(key, before).commit()
        }
    }
}