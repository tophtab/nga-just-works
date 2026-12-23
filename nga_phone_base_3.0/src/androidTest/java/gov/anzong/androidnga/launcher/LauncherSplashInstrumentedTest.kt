package gov.anzong.androidnga.launcher

import android.annotation.TargetApi
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutManager
import android.os.Build
import android.os.SystemClock
import android.util.Xml
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.MainActivity
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class LauncherSplashInstrumentedTest {
    private lateinit var context: Context
    private lateinit var pm: PackageManager
    private var classicState = 0
    private var miuixState = 0
    private var miuixMainState = 0
    private var classicWasEnabled = false

    @Before
    fun saveState() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        pm = context.packageManager
        classicState = pm.getComponentEnabledSetting(component(CLASSIC))
        miuixState = pm.getComponentEnabledSetting(component(MIUIX))
        miuixMainState = pm.getComponentEnabledSetting(component(MIUIX_MAIN))
        classicWasEnabled = isEnabled(CLASSIC)
    }

    @After
    fun restoreState() {
        if (!::pm.isInitialized) return
        if (pm.getComponentEnabledSetting(component(MIUIX_MAIN)) != miuixMainState) {
            pm.setComponentEnabledSetting(component(MIUIX_MAIN), miuixMainState, PackageManager.DONT_KILL_APP)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            Api33.restore(pm, component(CLASSIC), classicState, component(MIUIX), miuixState)
        } else {
            val order = if (classicWasEnabled) listOf(CLASSIC to classicState, MIUIX to miuixState)
            else listOf(MIUIX to miuixState, CLASSIC to classicState)
            order.forEach { (name, state) -> pm.setComponentEnabledSetting(component(name), state, PackageManager.DONT_KILL_APP) }
        }
    }

    @Test
    fun aliasesLaunchCorrectMainSubclassAndPublishShortcuts() {
        assertTrue(MainActivity::class.java.isAssignableFrom(Class.forName(MIUIX_MAIN)))
        val shortcuts = requireNotNull(context.getSystemService(ShortcutManager::class.java))
        val expectedIds = setOf("shortcut_id_daxuanwo", "shortcut_id_yishiting")

        for (miuix in listOf(false, true)) {
            assertTrue(LauncherIconManager.syncVerified(context, miuix))
            val resolved = onlyEnabledLauncher()
            val expectedAlias = if (miuix) MIUIX else CLASSIC
            val expectedRoot = if (miuix) MIUIX_MAIN else MAIN
            assertEquals(expectedAlias, resolved.activityInfo.name)
            assertEquals(expectedRoot, resolved.activityInfo.targetActivity)
            assertTrue(isEnabled(MAIN) && isEnabled(MIUIX_MAIN))

            val alias = pm.getActivityInfo(component(expectedAlias), PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS)
            val theme = context.resources.getIdentifier(if (miuix) "AppTheme.Launch.Miuix" else "AppTheme.Launch", "style", context.packageName)
            assertTrue(theme != 0)
            assertEquals(theme, alias.themeResource)

            val intents = parseShortcutIntents(alias.metaData.getInt("android.app.shortcuts"))
            assertEquals(4, intents.size)
            intents.forEach { assertNotNull(pm.resolveActivity(it, 0)) }

            val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(component(expectedAlias))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ActivityScenario.launch<MainActivity>(launch).use { scenario ->
                scenario.onActivity { assertEquals(expectedRoot, it.javaClass.name) }
            }

            val deadline = SystemClock.uptimeMillis() + 3000
            var manifest = shortcuts.manifestShortcuts
            while ((manifest.map { it.id }.toSet() != expectedIds) && SystemClock.uptimeMillis() < deadline) {
                SystemClock.sleep(50)
                manifest = shortcuts.manifestShortcuts
            }
            assertEquals(expectedIds, manifest.map { it.id }.toSet())
        }
    }

    @Test
    fun disabledMiuixTargetFallsBackToClassic() {
        pm.setComponentEnabledSetting(component(MIUIX_MAIN), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        assertFalse(LauncherIconManager.syncVerified(context, true))
        assertEquals(MAIN, onlyEnabledLauncher().activityInfo.targetActivity)
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(component(MIUIX_MAIN)))
    }

    private fun parseShortcutIntents(resource: Int): List<Intent> = buildList {
        context.resources.getXml(resource).use { parser ->
            var event = parser.next()
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "intent") {
                    add(Intent.parseIntent(context.resources, parser, Xml.asAttributeSet(parser)))
                }
                event = parser.next()
            }
        }
    }

    private fun onlyEnabledLauncher(): ResolveInfo {
        val launchers = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName),
            0,
        )
        assertEquals(1, launchers.size)
        return launchers.single()
    }

    private fun isEnabled(name: String): Boolean {
        val c = component(name)
        return when (val state = pm.getComponentEnabledSetting(c)) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> pm.getActivityInfo(c, PackageManager.MATCH_DISABLED_COMPONENTS).enabled
            else -> state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
    }

    private fun component(name: String) = ComponentName(context.packageName, name)

    @TargetApi(33)
    private object Api33 {
        fun restore(pm: PackageManager, classic: ComponentName, classicState: Int, miuix: ComponentName, miuixState: Int) {
            pm.setComponentEnabledSettings(
                listOf(
                    PackageManager.ComponentEnabledSetting(classic, classicState, PackageManager.DONT_KILL_APP),
                    PackageManager.ComponentEnabledSetting(miuix, miuixState, PackageManager.DONT_KILL_APP),
                ),
            )
        }
    }

    companion object {
        private const val CLASSIC = "gov.anzong.androidnga.launcher.ClassicLauncher"
        private const val MIUIX = "gov.anzong.androidnga.launcher.MiuixLauncher"
        private const val MAIN = "gov.anzong.androidnga.activity.MainActivity"
        private const val MIUIX_MAIN = "gov.anzong.androidnga.activity.MiuixMainActivity"
    }
}
