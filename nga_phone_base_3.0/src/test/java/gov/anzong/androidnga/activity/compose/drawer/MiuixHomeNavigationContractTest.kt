package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import java.util.function.Function
import org.junit.Assert.*
import org.junit.Test

/** Integration guards complement the production Composable/device tests. */
class MiuixHomeNavigationContractTest {
    private val root = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val base = "nga_phone_base_3.0/src/main/java/"
    private val drawer = base + "gov/anzong/androidnga/activity/compose/drawer/"
    private fun source(path: String) = File(root, path).readText()

    @Test fun primaryPagerIsFixedAndNestedBoardSwipeHasOneOwner() {
        val home = source(drawer + "MiuixHomeScreen.kt")
        assertEquals(1, Regex("HorizontalPager\\(").findAll(home).count())
        assertTrue(home.contains("userScrollEnabled = false"))
        assertTrue(home.contains("\"bookmark\" -> MiuixAdaptiveHomePage"))
        assertTrue(home.contains("\"all\" -> MiuixAllBoardsPage"))
        assertTrue(home.contains("\"profile\" -> MiuixMyProfileScreen"))
        assertTrue(home.contains("MiuixHomeNavigationPolicy.allBoardIndices"))
        assertTrue(home.contains("indexOfFirst { it.id == id }"))
        assertFalse(home.contains("moveHomeBoard"))
        assertFalse(home.contains("ForumBoardView("))
    }

    @Test fun allOfficialStylesUseOneOutlineFilledIconPolicy() {
        val components = source(drawer + "MiuixHomeNavigationComponents.kt") +
            source(drawer + "MiuixOs4HomeSurface.kt")
        for (api in listOf("NavigationBar {", "FloatingNavigationBar {", "GlassNavigationBar(", "NavigationRail("))
            assertTrue("Missing official component $api", components.contains(api))
        for (pair in listOf("Icons.Filled.Favorite", "Icons.Outlined.FavoriteBorder", "AllBoardsFilled", "AllBoardsOutline", "Icons.Filled.Person", "Icons.Outlined.Person"))
            assertTrue(pair, components.contains(pair))
        assertFalse(components.contains("MORE_ID"))
        assertFalse(components.contains("WindowListPopup"))
    }

    @Test fun rootBarPrecedesRailAndAccountsHaveNoDuplicateLoginOrSubtitle() {
        val home = source(drawer + "MiuixHomeScreen.kt")
        assertTrue(home.indexOf("SmallTopAppBar(") < home.indexOf("MiuixHomeCategoryRail("))
        assertFalse(home.contains("账号与资料"))
        val fragment = source(drawer + "NavigationDrawerFragment.kt")
        val miuix = fragment.substringAfter("private fun MiuixHome()").substringBefore("private fun getTopAppBarData")
        assertFalse(miuix.contains("MiuixDrawerEntry(\"登录账号\""))
        assertTrue(home.contains("listOf(\"登录账号\")"))
        assertTrue(home.contains("Column") || home.contains("Row"))
        assertTrue(fragment.substringAfter("fun NavigationDrawerView()").contains("最近被喷"))
    }

    @Test fun styleOnlySettingIsMiuixGatedAndRetiredEditorHasNoActiveControls() {
        val java = source(base + "sp/phone/ui/fragment/SettingsFragment.java")
        val gate = java.substringAfter("private void addMiuixBottomBarStylePreference()").substringBefore("private void updateTabletOnlyPreferences()")
        assertTrue(gate.contains("if (!ThemeManager.getInstance().isMiuixStyle())"))
        assertTrue(gate.contains("ListPreference navigation"))
        assertTrue(gate.contains("\"OS4 底栏\""))
        assertFalse(gate.contains("setFragment"))
        assertFalse(gate.contains("首页分类导航"))
        val retired = source(drawer + "MiuixHomeNavigationFragment.kt")
        assertFalse(retired.contains("MiuixHomeNavigationRepository"))
        assertFalse(retired.contains("Move("))
        assertFalse(retired.contains("Visible("))
    }

    @Test fun classicPageKeepsExistingReorderAndDoesNotObserveStyleOnlyPreference() {
        val content = source(base + "gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt")
        assertTrue(content.contains("forumBoardViewModel.moveHomeBoard(fromIndex - 1, toIndex - 1)"))
        assertTrue(content.contains("TabLayoutWithPager("))
        assertFalse(content.contains("MIUIX_BOTTOM_BAR_STYLE_KEY"))
        val repository = source(drawer + "MiuixHomeNavigationRepository.kt")
        assertTrue(repository.contains("key == MIUIX_BOTTOM_BAR_STYLE_KEY"))
        assertFalse(repository.contains("LEGACY_HOME_ORDER_KEY"))
    }

    @Test fun os4SamplingExtendsUnderBarButEveryScrollableReservesItsLastItem() {
        val surface = source(drawer + "MiuixOs4HomeSurface.kt")
        assertTrue(surface.contains("drawsBehindBar = true"))
        val home = source(drawer + "MiuixHomeScreen.kt")
        assertTrue(home.contains("bottom = if (behindBar) 0.dp else padding.calculateBottomPadding()"))
        assertTrue(home.contains("contentBottomPadding = listBottomPadding"))
        val grid = source(base + "gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt")
        assertEquals(2, Regex("contentPadding = PaddingValues\\(top = LocalMiuixHomeContentTopPadding.current, bottom = contentBottomPadding\\)").findAll(grid).count())
        assertTrue(source(drawer + "MiuixMyProfileScreen.kt").contains("bottom = 12.dp + contentBottomPadding"))
    }

    @Test fun floatingAlsoUsesTheExistingOverlayClearanceAndLeavesRegularNavigationOpaque() {
        val gate = source(drawer + "MiuixHomeNavigationSurface.kt")
        assertTrue(gate.contains("drawsBehindBar = supportedStyle == \"floating\""))
        val home = source(drawer + "MiuixHomeScreen.kt")
        assertTrue(home.contains("!persistentRail && navigationSurface.drawsBehindBar"))
        assertTrue(home.contains("val listBottomPadding = if (behindBar) padding.calculateBottomPadding() else 0.dp"))
        assertTrue(home.contains("bottom = if (behindBar) 0.dp else padding.calculateBottomPadding()"))
    }

    @Test fun baselineHomeCannotLoadBlurBelowTheExplicitApiGate() {
        val gate = source(drawer + "MiuixHomeNavigationSurface.kt")
        assertTrue(gate.contains("style == \"os4\" && Build.VERSION.SDK_INT >= 33"))
        assertTrue(gate.contains("MiuixHomeNavigationPolicy.platformStyle"))
        assertFalse(gate.contains("top.yukonga.miuix.kmp.blur"))
        assertFalse(source(drawer + "MiuixHomeScreen.kt").contains("top.yukonga.miuix.kmp.blur"))
        val manifest = source("nga_phone_base_3.0/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("tools:overrideLibrary=\"top.yukonga.miuix.kmp.blur\""))
        assertEquals(1, Regex("tools:overrideLibrary=").findAll(manifest).count())
    }
}
