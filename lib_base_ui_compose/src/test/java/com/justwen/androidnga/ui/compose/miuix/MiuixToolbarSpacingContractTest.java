package com.justwen.androidnga.ui.compose.miuix;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Source-ownership guard, runnable with plain JDK/JUnit (no Android/Gradle).
 * This does NOT prove measured Compose bounds; run MiuixToolbarAlignmentInstrumentedTest too.
 */
public class MiuixToolbarSpacingContractTest {
    private static final String SHARED = "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/miuix/";
    private static final String APP = "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/";

    @Test public void bothOfficialPageBarsOwnTheActualCardGutter() throws IOException {
        String page = read(SHARED + "MiuixPage.kt");
        assertEquals("Both small and large bars must own start padding", 2,
                occurrences(page, "navigationIconPadding\\s*=\\s*MiuixCardHorizontalMargin"));
        assertEquals("Both small and large bars must own end padding", 2,
                occurrences(page, "actionIconPadding\\s*=\\s*MiuixCardHorizontalMargin"));
        assertTrue("Use the real 12dp topic-card edge, not a second toolbar token",
                Pattern.compile("val\\s+MiuixCardHorizontalMargin\\s*=\\s*12\\.dp")
                        .matcher(read(SHARED + "MiuixWidgets.kt")).find());
        assertTrue("Topic cards must still consume the same margin",
                read("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt")
                        .contains(".padding(horizontal = MiuixCardHorizontalMargin)"));
    }

    @Test public void navigationDoesNotAddASecondGutterAndKeeps44dp() throws IOException {
        String navigation = function(read(SHARED + "MiuixPage.kt"), "fun MiuixNavigationIcon(");
        assertFalse("Official bar owns the start gutter", navigation.contains(".padding("));
        assert44dp(navigation);
    }

    @Test public void trailingActionDoesNotAddASecondGutterAndKeeps44dp() throws IOException {
        String row = function(read(SHARED + "MiuixOptionsMenu.kt"), "fun RowScope.MiuixActionRow(");
        assertFalse("Do not pad the final icon a second time", row.contains(".padding(end ="));
        assertFalse("End spacing must not depend on overflow presence", row.contains("icons.last()"));
        assert44dp(row);
    }

    @Test public void overflowHonorsCallerModifierWithoutAnImplicitGutterAndKeeps44dp() throws IOException {
        String overflow = function(read(SHARED + "MiuixOptionsMenu.kt"), "fun MiuixOverflowMenu(");
        assertFalse("Official bar owns the end gutter", overflow.contains("modifier.padding(end ="));
        assertTrue("Keep the caller's modifier", Pattern.compile("modifier\\s*=\\s*modifier\\s*,").matcher(overflow).find());
        assert44dp(overflow);
    }

    @Test public void customSearchRowExplicitlyOwnsItsGutter() throws IOException {
        String search = read(APP + "MiuixSearchPage.kt");
        assertTrue("Search is a custom Row, not an official bar: it must now own start padding",
                Pattern.compile("\\.padding\\(\\s*start\\s*=\\s*MiuixCardHorizontalMargin\\s*,\\s*end\\s*=\\s*MiuixCardHorizontalMargin")
                        .matcher(search).find());
        assertTrue(search.contains("MiuixNavigationIcon(MiuixNavIcon.Back, onBack)"));
    }

    @Test public void directHomeBarUsesTheSameTrailingEdge() throws IOException {
        String home = read(APP + "drawer/MiuixHomeScreen.kt");
        assertEquals("Home calls SmallTopAppBar directly and must opt into the same end gutter", 1,
                occurrences(home, "actionIconPadding\\s*=\\s*MiuixCardHorizontalMargin"));
    }

    @Test public void rtlBackCallbackAndWindowInsetOwnershipRemainIntact() throws IOException {
        String page = read(SHARED + "MiuixPage.kt");
        String navigation = function(page, "fun MiuixNavigationIcon(");
        assertTrue(navigation.contains("onClick = onClick"));
        assertTrue(navigation.contains("navIcon == MiuixNavIcon.Back && layoutDirection == LayoutDirection.Rtl"));
        assertTrue(navigation.contains("scaleX = -1f"));
        assertTrue(page.contains("WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)"));
        assertFalse("Do not bypass official bar safe-area handling", page.contains("defaultWindowInsetsPadding = false"));
        assertFalse("Do not move the title to fix icon gutters", page.contains("titlePadding ="));
    }

    @Test public void badgeKeepsFixed48dpSiblingAndSingleAnnouncement() throws IOException {
        String row = function(read(SHARED + "MiuixOptionsMenu.kt"), "fun RowScope.MiuixActionRow(");
        assertEquals("Badge wrapper and button retain their existing fixed 48dp boxes", 2,
                occurrences(row, "Modifier\\.size\\(48\\.dp\\)"));
        assertTrue(row.contains(".align(Alignment.TopEnd)"));
        assertTrue(row.contains(".clearAndSetSemantics { }"));
        assertTrue(row.contains("miuixActionBadgeLabel(action.badgeCount ?: 0)"));
    }

    private static void assert44dp(String source) {
        assertTrue("Keep at least a 44dp wide clickable layout", Pattern.compile("minWidth\\s*=\\s*44\\.dp").matcher(source).find());
        assertTrue("Keep at least a 44dp tall clickable layout", Pattern.compile("minHeight\\s*=\\s*44\\.dp").matcher(source).find());
    }

    private static int occurrences(String source, String regex) {
        return (int) Pattern.compile(regex).matcher(source).results().count();
    }

    private static String function(String source, String declaration) {
        int start = source.indexOf(declaration);
        assertTrue("Missing production function " + declaration, start >= 0);
        int end = source.indexOf("\n}", start);
        assertTrue("Missing function boundary " + declaration, end >= 0);
        return source.substring(start, end + 2);
    }

    private static String read(String relative) throws IOException {
        Path root = Paths.get(System.getProperty("nga.projectRoot", System.getProperty("user.dir"))).toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("lib_base_ui_compose/src"))) root = root.getParent();
        if (root == null) throw new IOException("Cannot locate project root; set -Dnga.projectRoot");
        return new String(Files.readAllBytes(root.resolve(relative)), StandardCharsets.UTF_8);
    }
}
