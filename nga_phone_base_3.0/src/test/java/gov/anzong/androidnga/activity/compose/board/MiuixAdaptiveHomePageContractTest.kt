package gov.anzong.androidnga.activity.compose.board

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Source wiring guards only, not a substitute for the real Compose geometry tests. */
class MiuixAdaptiveHomePageContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val source = File(
        root,
        "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt",
    ).readText()

    @Test
    fun publicContentOnlyEntryUsesTheRealPreferenceIdentityAndPanePolicy() {
        assertTrue(source.contains("@Composable\nfun MiuixAdaptiveHomePage(content: @Composable () -> Unit)"))
        val entry = functionBody("MiuixAdaptiveHomePage")
        listOf(
            "rememberHomeLayoutCompact()",
            "TabletSplit.isTabletDevice(context)",
            "LocalContext.current",
            "LocalConfiguration.current",
            "homeFillsScreen()",
            "BoxWithConstraints(Modifier.fillMaxSize())",
            "compactMiuixHomeLayout(",
            "availableWidthDp = maxWidth.value",
            "HomePage(compact, content)",
        ).forEach { seam -> assertTrue("Missing real source seam: $seam", entry.contains(seam)) }
        assertFalse(entry.contains("key("))
        assertFalse(entry.contains("ForumBoardContent("))
        assertFalse(entry.contains("rememberLazyGridState("))
    }

    @Test
    fun preferenceAndMetricsRemainLiveRatherThanCapturedOutsideComposition() {
        val preference = functionBody("rememberHomeLayoutCompact")
        assertTrue(preference.contains("key == PreferenceKey.KEY_HOME_LAYOUT"))
        assertTrue(preference.contains("preferences.registerOnSharedPreferenceChangeListener(listener)"))
        assertTrue(preference.contains("preferences.unregisterOnSharedPreferenceChangeListener(listener)"))
        assertTrue(source.contains("PreferenceUtils.getData(PreferenceKey.KEY_HOME_LAYOUT, HOME_LAYOUT_FILL) == HOME_LAYOUT_COMPACT"))
        val metrics = functionBody("homeFillsScreen")
        assertTrue(metrics.contains("remember(activity, configuration)"))
        assertTrue(metrics.contains("metrics.computeCurrentWindowMetrics(activity).bounds.width() >="))
        assertTrue(metrics.contains("metrics.computeMaximumWindowMetrics(activity).bounds.width()"))
        assertTrue(functionBody("MiuixAdaptiveHomePage").contains("remember(context, configuration)"))
    }

    @Test
    fun sharedHostKeepsOneCompositionWithCentered480DpMaximum() {
        val host = functionBody("HomePage")
        assertTrue(host.contains("contentAlignment = Alignment.TopCenter"))
        assertTrue(host.contains(".then(if (compact) Modifier.widthIn(max = COMPACT_HOME_MAX_WIDTH) else Modifier)"))
        assertTrue(source.contains("private val COMPACT_HOME_MAX_WIDTH = 480.dp"))
        assertFalse(host.contains("key("))
        assertTrue(host.windowed("content()".length).count { it == "content()" } == 1)
    }

    @Test
    fun classicStillOwnsItsOriginalGateAndContentCall() {
        val classic = functionBody("ForumBoardView")
        assertTrue(classic.contains("TabletSplit.isTabletSmallestWidth(LocalConfiguration.current.smallestScreenWidthDp)"))
        assertTrue(classic.contains("val compact = compactSetting && fillsScreen && tablet"))
        assertTrue(classic.contains("HomePage(compact)"))
        assertTrue(classic.contains("ForumBoardContent(pageIndex, forumBoardViewModel)"))
        assertFalse(classic.contains("MiuixAdaptiveHomePage("))
    }

    private fun functionBody(name: String): String {
        val declaration = source.indexOf("fun $name(")
        check(declaration >= 0) { "Missing function $name" }
        var parameterDepth = 1
        var signatureEnd = source.indexOf('(', declaration) + 1
        while (signatureEnd < source.length && parameterDepth != 0) {
            when (source[signatureEnd++]) {
                '(' -> parameterDepth++
                ')' -> parameterDepth--
            }
        }
        val start = source.indexOf('{', signatureEnd)
        var depth = 1
        var end = start + 1
        while (end < source.length && depth != 0) {
            when (source[end++]) {
                '{' -> depth++
                '}' -> depth--
            }
        }
        check(depth == 0) { "Unclosed function $name" }
        return source.substring(start + 1, end - 1)
    }
}
