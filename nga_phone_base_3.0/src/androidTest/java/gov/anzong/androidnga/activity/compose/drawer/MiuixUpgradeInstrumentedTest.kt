package gov.anzong.androidnga.activity.compose.drawer

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.launcher.LauncherIconManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.theme.ThemeManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real production screen/PackageManager checks; does not send votes or use account credentials. */
@RunWith(AndroidJUnit4::class)
class MiuixUpgradeInstrumentedTest {
    @Test
    fun pagerSurvivesEmptyLoadReloadAndRailToBottomChanges() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val model = ForumBoardViewModel
        instrumentation.waitForIdleSync()
        val original = requireNotNull(model.boardLiveData.value)
        assertTrue("Bundled categories must load before testing the empty transition", original.size >= 6)
        val width = mutableStateOf(800f)
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    model.boardLiveData.value = emptyList()
                    activity.setContentView(ComposeView(activity).apply {
                        setContent {
                            Box(Modifier.fillMaxSize()) {
                                Box(Modifier.width(width.value.dp)) {
                                    MiuixHomeScreen("Miuix lifecycle regression", emptyList(), model, emptyList(),
                                        MiuixDrawerEntry("设置", Icons.Outlined.Notifications) {}, {}, {}, { _, _ -> })
                                }
                            }
                        }
                    })
                }
                awaitFrames(scenario)
                for (w in listOf(800f, 500f, 800f)) {
                    scenario.onActivity { model.boardLiveData.value = original; width.value = w }
                    awaitFrames(scenario)
                    scenario.onActivity { activity -> assertFalse(activity.isFinishing); assertTrue(activity.window.decorView.isAttachedToWindow) }
                    scenario.onActivity { model.boardLiveData.value = emptyList() }
                    awaitFrames(scenario)
                }
            }
        } finally {
            instrumentation.runOnMainSync { model.boardLiveData.value = original }
        }
    }

    @Test
    fun displayedSubboardAndSubjectEachProduceIndependentTags() {
        val item = sp.phone.mvp.model.entity.ThreadPageInfo().apply {
            tid = 123
            pid = 0
            subject = "[卡组😀]正文[讨论]"
            board = "标准模式讨论"
        }
        val classic = sp.phone.param.TopicTitleHelper.handleTitleFormat(item)
        val row = gov.anzong.androidnga.ui.miuix.MiuixTopicRows.topics(listOf(item)).single()
        assertEquals(classic.toString(), row.title.toString())
        val ranges = gov.anzong.androidnga.ui.miuix.MiuixTitleTagRanges.subjectRanges(row.title.toString(), row.subjectLength)
        assertEquals(listOf("[卡组😀]", "[讨论]", "[标准模式讨论]"), ranges.map { row.title.subSequence(it.start, it.end).toString() })
        assertTrue(row.title is android.text.Spanned)
    }

    @Test
    fun signatureWebViewUsesRoundedMiuixAndUnchangedClassicBorder() {
        for (miuix in listOf(false, true)) {
            val measured = CountDownLatch(1)
            var css = ""
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val web = android.webkit.WebView(activity)
                    web.settings.javaScriptEnabled = true
                    web.webViewClient = object : android.webkit.WebViewClient() {
                        override fun onPageFinished(view: android.webkit.WebView, url: String?) {
                            view.evaluateJavascript("JSON.stringify((()=>{let d=document.querySelector('div'),s=getComputedStyle(d);return {radius:s.borderTopLeftRadius,border:s.borderTopWidth,padding:s.paddingTop,text:d.textContent}})())") {
                                css = it
                                measured.countDown()
                            }
                        }
                    }
                    activity.setContentView(web)
                    val html = gov.anzong.androidnga.ui.miuix.MiuixSignatureHtml.wrap(
                        "<a href='#signature'>保留链接😀</a>", "222222", "FFFFFF", miuix, "DDDDDD")
                    web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)
                }
                assertTrue("Signature WebView did not finish", measured.await(10, TimeUnit.SECONDS))
                assertTrue(css.contains(if (miuix) "12px" else "0px"))
                assertTrue(css.contains(if (miuix) "1px" else "3px"))
                assertTrue(css.contains("保留链接"))
            }
        }
    }

    @Test
    fun launcherAppearanceSwitchIsReversibleAndKeepsRealMainEnabled() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originalMiuix = ThemeManager.getInstance().isMiuixStyle
        try {
            for (miuix in listOf(false, true, false, true)) {
                LauncherIconManager.sync(context, miuix)
                val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
                val entries = context.packageManager.queryIntentActivities(query, 0)
                assertEquals(1, entries.size)
                assertEquals("gov.anzong.androidnga.launcher." + if (miuix) "MiuixLauncher" else "ClassicLauncher", entries.single().activityInfo.name)
                val realMain = ComponentName(context.packageName, "gov.anzong.androidnga.activity.MainActivity")
                val state = context.packageManager.getComponentEnabledSetting(realMain)
                assertTrue(state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT || state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                assertTrue(context.packageManager.getActivityInfo(realMain, 0).enabled)
            }
        } finally {
            LauncherIconManager.sync(context, originalMiuix)
        }
    }

    private fun awaitFrames(scenario: ActivityScenario<SettingsActivity>) {
        val done = CountDownLatch(1)
        scenario.onActivity { activity ->
            val deadline = SystemClock.uptimeMillis() + 2_000
            var frames = 0
            activity.window.decorView.postOnAnimation(object : Runnable {
                override fun run() {
                    frames++
                    if (frames >= 4 || SystemClock.uptimeMillis() > deadline) done.countDown()
                    else activity.window.decorView.postOnAnimation(this)
                }
            })
        }
        assertTrue("The UI did not complete its frame transition", done.await(4, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
}
