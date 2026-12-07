package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** API/wiring guard, not a substitute for the real-window geometry instrumentation. */
class MiuixOs4SpacingContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val base = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer")

    @Test fun officialGlassCapsuleHasNamed24DpOuterGutterNotExtraItemPadding() {
        val source = File(base, "MiuixOs4HomeSurface.kt").readText()
        assertTrue("The requested breathing room is outside the glass capsule", source.contains(".padding(horizontal = MIUIX_OS4_HORIZONTAL_GUTTER_DP.dp)"))
        assertTrue(source.contains("internal const val MIUIX_OS4_HORIZONTAL_GUTTER_DP = 24f"))
        assertTrue(source.contains("testTag(\"miuix_os4_navigation\")"))
        assertTrue(source.contains("GlassNavigationBar("))
        assertFalse("Keep official navigation/cutout/bottom insets enabled", source.contains("defaultWindowInsetsPadding = false"))
        assertFalse(source.contains("ContentPaddingHorizontal"))
    }

    @Test fun capsuleKeepsRecordedFullViewportOutsideOfItsGutter() {
        val source = File(base, "MiuixOs4HomeSurface.kt").readText()
        assertTrue(source.contains("chrome = chrome,"))
        val content = source.substringAfter("chrome = chrome,").substringBefore("bottomBar =")
        assertFalse("The content/backdrop viewport must not inherit the bar's gutter", content.contains("MIUIX_OS4_HORIZONTAL_GUTTER_DP"))
        assertTrue(source.contains("drawsBehindBar = true"))
        assertTrue(source.contains("rememberMiuixChromeBackdropApi33"))
        assertTrue(source.contains("backdrop = backdrop"))
    }
}
