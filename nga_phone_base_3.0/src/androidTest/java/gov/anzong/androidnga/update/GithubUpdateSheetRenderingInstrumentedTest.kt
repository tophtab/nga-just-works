package gov.anzong.androidnga.update

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alibaba.fastjson2.JSON
import com.google.android.material.R as MaterialR
import com.google.android.material.button.MaterialButton
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.SettingsActivity
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real AppCompat host and pixels, not just a source/visibility assertion.
 * Test data only; no request, download, external browser or skip-preference writes.
 */
@RunWith(AndroidJUnit4::class)
class GithubUpdateSheetRenderingInstrumentedTest {
    @get:Rule val classicAppearance = GithubUpdateAppearanceFixture(miuix = false)

    @Test fun lightAppCompatHostShowsPrimaryActionAndRoundCorners() = verifyCase("light", false, 1f, false)
    @Test fun darkAppCompatHostShowsPrimaryActionAndRoundCorners() = verifyCase("dark", true, 1f, false)
    @Test fun largeFontShortWindowKeepsActionsAndScrollableNotes() = verifyCase("large-short", false, 1.3f, true)
    @Test fun publishedReleaseNotesRenderWithReachableActions() = verifyCase("release", false, 1f, false, true)

    @Test fun updateClickUsesTheValidatedApkUrlAndDismissesWithoutOpeningABrowser() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var launched: android.content.Intent? = null
        val monitor = object : android.app.Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: android.content.Intent?): android.app.Instrumentation.ActivityResult? {
                if (intent?.action != android.content.Intent.ACTION_VIEW) return null
                launched = android.content.Intent(intent)
                return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED, null)
            }
        }
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            instrumentation.addMonitor(monitor)
            try {
                scenario.onActivity { activity ->
                    val current = release()
                    val fragment = GithubUpdateSheetFragment.newInstance(current)
                    fragment.showNow(activity.supportFragmentManager, GithubUpdateSheetFragment.TAG)
                    fragment.requireView().findViewById<Button>(R.id.updater_update).performClick()
                    assertEquals(current.apkUrl, launched?.dataString)
                    assertTrue(launched?.hasCategory(android.content.Intent.CATEGORY_BROWSABLE) == true)
                    activity.supportFragmentManager.executePendingTransactions()
                    assertNull(activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG))
                }
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        }
    }

    private fun verifyCase(label: String, dark: Boolean, scale: Float, shortWindow: Boolean, publishedNotes: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val oldNight = AppCompatDelegate.getDefaultNightMode()
        val oldConfiguration = android.content.res.Configuration(instrumentation.targetContext.resources.configuration)
        val published = if (publishedNotes) instrumentation.context.assets.open("github_update_release_fixture.md")
            .bufferedReader().use { it.readText() } else null
        instrumentation.runOnMainSync {
            AppCompatDelegate.setDefaultNightMode(if (dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)
        }
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                val oldBounds = resizeTestTask(scenario, if (shortWindow) 480 else 420, if (shortWindow) 640 else 1000)
                try {
                    scenario.onActivity { activity ->
                        val configuration = android.content.res.Configuration(activity.resources.configuration)
                        configuration.fontScale = scale
                        configuration.setLocale(java.util.Locale.SIMPLIFIED_CHINESE)
                        @Suppress("DEPRECATION")
                        activity.resources.updateConfiguration(configuration, activity.resources.displayMetrics)
                        GithubUpdateSheetFragment.newInstance(release(published)).showNow(activity.supportFragmentManager, GithubUpdateSheetFragment.TAG)
                    }
                    awaitLayout(scenario)
                    if (shortWindow) {
                        scenario.onActivity { activity ->
                            val dialog = sheet(activity).requireDialog()
                            val density = activity.resources.displayMetrics.density
                            dialog.window!!.setLayout((360 * density).toInt(), (560 * density).toInt())
                        }
                        instrumentation.waitForIdleSync()
                    }
                    snapshot(scenario, label)
                    assertRendering(scenario)
                    if (!shortWindow) {
                        scenario.recreate()
                        awaitLayout(scenario)
                        assertRendering(scenario)
                    }
                    scenario.onActivity { activity ->
                        val fragment = sheet(activity)
                        val notes = fragment.requireView().findViewById<TextView>(R.id.updater_notes)
                        assertFalse("Native heading formatting must remove literal Markdown markers", notes.text.contains("## "))
                        val scroll = fragment.requireView().findViewById<ScrollView>(R.id.updater_notes_scroll)
                        scroll.isSmoothScrollingEnabled = false
                        assertTrue("Notes need a non-zero viewport", scroll.height > 0)
                        scroll.fullScroll(View.FOCUS_DOWN)
                    }
                    instrumentation.waitForIdleSync()
                    scenario.onActivity { activity ->
                        val fragment = sheet(activity)
                        val root = fragment.requireView()
                        val notes = root.findViewById<TextView>(R.id.updater_notes)
                        val scroll = root.findViewById<ScrollView>(R.id.updater_notes_scroll)
                        val lastLine = published?.trim()?.lineSequence()?.last() ?: "END_OF_LOCAL_FIXTURE"
                        assertTrue("Last release note must remain in the real TextView", notes.text.contains(lastLine))
                        assertFalse("End of notes must be reachable", scroll.canScrollVertically(1))
                        val lastLineBottom = notes.top + notes.paddingTop + notes.layout.getLineBottom(notes.layout.lineCount - 1) - scroll.scrollY
                        assertTrue("Last text line is actually inside the notes viewport", lastLineBottom <= scroll.height - scroll.paddingBottom + 1)
                    }
                    snapshot(scenario, "$label-end")
                    scenario.onActivity { activity ->
                        val root = sheet(activity).requireView()
                        root.findViewById<Button>(R.id.updater_cancel).performClick()
                        activity.supportFragmentManager.executePendingTransactions()
                        assertNull(activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG))
                    }
                } finally {
                    oldBounds?.let { (task, bounds) -> shell("am task resize $task ${bounds.left} ${bounds.top} ${bounds.right} ${bounds.bottom}") }
                }
            }
        } finally {
            instrumentation.runOnMainSync {
                AppCompatDelegate.setDefaultNightMode(oldNight)
                @Suppress("DEPRECATION")
                instrumentation.targetContext.resources.updateConfiguration(oldConfiguration, instrumentation.targetContext.resources.displayMetrics)
            }
        }
    }

    /** Resize only this disposable .debug task, never global display density or production data. */
    private fun resizeTestTask(scenario: ActivityScenario<SettingsActivity>, width: Int, height: Int): Pair<Int, Rect>? {
        if (android.os.Build.HARDWARE != "windows_x86_64") return null
        var task = -1
        var bounds = Rect()
        scenario.onActivity { activity ->
            task = activity.taskId
            bounds = Rect(activity.windowManager.currentWindowMetrics.bounds)
        }
        shell("am task resize $task 64 64 ${64 + width} ${64 + height}")
        SystemClock.sleep(250)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        return task to bounds
    }

    private fun shell(command: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ).use { it.readBytes() }
    }

    private fun sheet(activity: SettingsActivity) = activity.supportFragmentManager
        .findFragmentByTag(GithubUpdateSheetFragment.TAG) as GithubUpdateSheetFragment

    private fun awaitLayout(scenario: ActivityScenario<SettingsActivity>) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        var laidOut = false
        do {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                laidOut = sheet(activity).view?.findViewById<Button>(R.id.updater_update)?.isLaidOut == true
            }
            if (!laidOut) SystemClock.sleep(30)
        } while (!laidOut && SystemClock.uptimeMillis() < deadline)
        assertTrue("Material sheet must complete layout", laidOut)
        // Material's shape interpolator has a 500ms transition after expanded layout.
        SystemClock.sleep(600)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private fun assertRendering(scenario: ActivityScenario<SettingsActivity>) {
        scenario.onActivity { activity ->
            val fragment = sheet(activity)
            val root = fragment.requireView()
            val primary = root.findViewById<Button>(R.id.updater_update)
            val surface = fragment.requireDialog().findViewById<View>(MaterialR.id.design_bottom_sheet)
            val diagnostic = "class=${primary.javaClass.name}, text=${Integer.toHexString(primary.currentTextColor)}, bg=${primary.background?.javaClass?.name}, sheet=${surface.width}x${surface.height}"
            assertTrue("Use a MaterialButton even with an AppCompat inflater: $diagnostic", primary is MaterialButton)
            val bitmap = Bitmap.createBitmap(primary.width, primary.height, Bitmap.Config.ARGB_8888)
            primary.draw(Canvas(bitmap))
            val fill = bitmap.getPixel(primary.width / 2, primary.height / 4)
            assertTrue("Primary fill must be opaque and distinguishable from white text: $diagnostic", Color.alpha(fill) > 200 && contrast(fill, primary.currentTextColor) >= 4.5)
            bitmap.recycle()
            for (id in listOf(R.id.updater_cancel, R.id.updater_update, R.id.updater_more)) {
                val control = root.findViewById<View>(id)
                val visible = Rect()
                assertTrue("Action $id is drawn in the window", control.getGlobalVisibleRect(visible))
                assertEquals("Action $id cannot be vertically clipped", control.height, visible.height())
                assertTrue("Action $id retains 48dp height", visible.height() >= 48 * root.resources.displayMetrics.density - 1)
                assertTrue(control.isEnabled && control.isClickable)
            }
            val surfaceBitmap = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
            surface.draw(Canvas(surfaceBitmap))
            assertTrue("Top corner must really be transparent instead of a square surface", Color.alpha(surfaceBitmap.getPixel(1, 1)) < 32)
            assertTrue("Top middle must stay opaque", Color.alpha(surfaceBitmap.getPixel(surface.width / 2, 1)) > 200)
            surfaceBitmap.recycle()
        }
    }

    private fun snapshot(scenario: ActivityScenario<SettingsActivity>, label: String) {
        // waitForIdleSync is a main-queue barrier, not a SurfaceFlinger frame-present barrier.
        SystemClock.sleep(250)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        scenario.onActivity { activity ->
            val output = File(activity.getExternalFilesDir(null), "update-sheet-$label.png")
            output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val root = sheet(activity).requireView()
            val primary = root.findViewById<Button>(R.id.updater_update)
            val notes = root.findViewById<TextView>(R.id.updater_notes)
            val scroll = root.findViewById<ScrollView>(R.id.updater_notes_scroll)
            File(activity.getExternalFilesDir(null), "update-sheet-$label.json").writeText(JSON.toJSONString(mapOf(
                "label" to label, "width" to root.width, "height" to root.height,
                "notesHeight" to notes.height, "viewportHeight" to scroll.height, "scrollY" to scroll.scrollY,
                "lines" to notes.layout.lineCount, "canScrollDown" to scroll.canScrollVertically(1),
            )))
            android.util.Log.i("GithubUpdateSheetRendering", "$label primary=${primary.javaClass.name} tint=${primary.backgroundTintList} text=${Integer.toHexString(primary.currentTextColor)}")
        }
        screenshot.recycle()
    }

    private fun release(published: String? = null): GithubRelease {
        val body = published ?: ("## 新增\n\n- 默认开启自动更新\n- 更新弹窗与页码优化\n\n## 修复\n\n" +
            (1..45).joinToString("\n") { "- 第${it}条本地长日志，用于检查独立滚动和固定底部操作。" } + "\nEND_OF_LOCAL_FIXTURE")
        return requireNotNull(GithubReleaseParser.parse(JSON.toJSONString(mapOf(
            "tag_name" to "6.3.9", "draft" to false, "prerelease" to false,
            "html_url" to "https://github.com/tophtab/nga-just-works/releases/tag/6.3.9",
            "published_at" to "2026-12-01T05:32:57Z", "body" to body,
            "assets" to listOf(mapOf("name" to "NGA-Just-Works-6.3.9.apk", "state" to "uploaded",
                "browser_download_url" to "https://github.com/tophtab/nga-just-works/releases/download/6.3.9/NGA-Just-Works-6.3.9.apk")),
        ))))
    }

    private fun contrast(first: Int, second: Int): Double {
        fun luminance(color: Int): Double {
            fun component(value: Int): Double {
                val s = value / 255.0
                return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * component(Color.red(color)) + 0.7152 * component(Color.green(color)) + 0.0722 * component(Color.blue(color))
        }
        val a = luminance(first)
        val b = luminance(second)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }
}
