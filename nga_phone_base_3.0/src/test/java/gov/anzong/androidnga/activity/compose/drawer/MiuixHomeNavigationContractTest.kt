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

    // SOURCE CONTRACTS ONLY: these guards do not dispatch a pointer or prove a swipe.
    @Test fun sourceContractOuterPagerOwnsDestinationSwipesExceptDuringReorder() {
        val home = source(drawer + "MiuixHomeScreen.kt")
        val outer = compact(home.substringAfter("HorizontalPager(").substringBefore("beyondViewportPageCount"))
        assertEquals(1, Regex("HorizontalPager\\(").findAll(home).count())
        assertTrue("The outer native pager, not the All category pager, must accept swipes",
            outer.contains("userScrollEnabled=!favoriteReordering,") ||
                outer.contains("userScrollEnabled=!anyReordering,"))
        assertTrue(home.contains("\"bookmark\" -> MiuixAdaptiveHomePage"))
        assertTrue(home.contains("\"all\" -> MiuixAllBoardsPage"))
        assertTrue(home.contains("\"profile\" -> MiuixMyProfileScreen"))
        assertFalse(home.contains("moveHomeBoard"))
        assertFalse(home.contains("ForumBoardView("))
    }

    @Test fun sourceContractAllCategoriesAreClickOnlyWithoutChangingSharedOrClassicPager() {
        val home = source(drawer + "MiuixHomeScreen.kt")
        val all = compact(source(base + "gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt")
            .substringAfter("fun MiuixForumBoardCategories(").substringBefore("/** Content-only Miuix host"))
        assertTrue(home.contains("MiuixForumBoardCategories(viewModel, includeSystemBottomInset, contentBottomPadding)"))
        assertTrue("Only this Miuix caller disables category swipes", all.contains("userScrollEnabled=false,"))
        assertTrue(all.contains("MiuixHomeNavigationPolicy.allBoardIndices"))
        assertTrue(all.contains("tabKeys=categories.map{it.id}"))
        assertTrue(all.contains("indexOfFirst{it.id==id}"))
        val shared = compact(source("lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/widget/TabLayoutWithPager.kt"))
        assertTrue(shared.contains("userScrollEnabled:Boolean=true"))
        assertTrue(shared.contains("userScrollEnabled=userScrollEnabled&&draggedTabKey==null"))
        assertTrue("Disabling touch must not remove category clicks", shared.contains("pagerState.animateScrollToPage(index)"))
        assertTrue(shared.contains("onClick=onTabClick"))
    }

    @Test fun sourceContractUnlockedSelectionObservesCurrentPageAndPendingRelease() {
        val home = compact(source(drawer + "MiuixHomeScreen.kt"))
        assertTrue("Observe pending release too, even if currentPage does not change after cancellation",
            home.contains("snapshotFlow{pager.currentPagetonavigationPending}"))
        assertTrue("A click's intermediate pages must not overwrite its selection intent",
            home.contains("collect{(page,pending)->if(!pending)selectedId=ids[page]"))
        assertFalse("A fling prediction is not the visual selection owner", home.contains("pager.targetPage"))
    }

    @Test fun sourceContractOnlyActualNativeDragTakesOverAndInvalidatesBeforeCancel() {
        val home = compact(source(drawer + "MiuixHomeScreen.kt"))
        assertTrue(home.contains("pager.interactionSource.interactions.collect"))
        val takeover = home.substringAfter("if(interactionisDragInteraction.Start){", "").substringBefore("}")
        assertTrue("Listen to DragInteraction.Start, not the programmatic animation's busy flag", takeover.isNotEmpty())
        val invalidation = takeover.indexOf("++navigationTicket")
        val cancellation = takeover.indexOf("navigationJob?.cancel()")
        assertTrue("Invalidate the old finally before cancelling its job", invalidation >= 0 && cancellation > invalidation)
        assertTrue(takeover.contains("navigationJob=null"))
        assertTrue(takeover.contains("navigationPending=false"))
        assertTrue(takeover.contains("selectedId=ids[pager.currentPage]"))
        assertFalse(takeover.contains("isScrollInProgress"))
    }

    @Test fun sourceContractPreservesTicketFenceRestorationAndSettledOnlyProfileActivation() {
        val home = compact(source(drawer + "MiuixHomeScreen.kt"))
        assertTrue(home.contains("varselectedIdbyrememberSaveable{mutableStateOf(\"bookmark\")}"))
        assertTrue(home.contains("valpager=remember{PagerState(ids.indexOf(selectedId).coerceAtLeast(0),0f){3}}"))
        assertFalse(home.contains("rememberPagerState("))
        assertTrue(home.contains("beyondViewportPageCount=ids.lastIndex"))
        val select = home.substringAfter("valselect:(String)->Unit=").substringBefore("valcontext=")
        assertTrue(select.contains("if(index>=0&&!favoriteReordering)") || select.contains("if(index>=0&&!anyReordering)"))
        assertTrue(select.indexOf("++navigationTicket") in 0 until select.indexOf("navigationJob?.cancel()"))
        assertTrue(select.contains("finally{if(ticket==navigationTicket)navigationPending=false}"))
        assertTrue(home.contains("derivedStateOf{MiuixHomeNavigationPolicy.profileActive("))
        assertTrue(home.contains("selectedId,navigationPending,pagerDragged,pager.currentPage,pager.settledPage,pager.currentPageOffsetFraction"))
        assertTrue(home.contains("valpagerDraggedbypager.interactionSource.collectIsDraggedAsState()"))
        assertTrue(home.contains("active=profileActive"))
    }

    private fun compact(text: String): String = text
        .replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "")
        .replace(Regex("\\s+"), "")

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
        assertFalse(home.contains("MiuixHomeAccount("))
        assertTrue(source(drawer + "MiuixProfileAccountMenu.kt").contains("+ \"登录账号\""))
        assertTrue(home.contains("Column") || home.contains("Row"))
        assertTrue(fragment.substringAfter("fun NavigationDrawerView()").contains("最近被喷"))
    }

    @Test fun styleOnlySettingIsMiuixGatedAndRetiredEditorHasNoActiveControls() {
        val settings = source(base + "sp/phone/ui/fragment/SettingsFragment.kt")
        val appearance = settings.substringAfter("title = \"外观设置\"").substringBefore("SettingsSection(")
        assertTrue(appearance.contains("if (ThemeManager.getInstance().isMiuixStyle)"))
        val gate = appearance
            .substringAfter("if (ThemeManager.getInstance().isMiuixStyle)")
            .substringBefore("} else {")
        assertTrue(gate.contains("SettingsItem.Choice("))
        assertTrue(gate.contains("PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE"))
        assertTrue(gate.contains("\"底栏样式\""))
        assertTrue(gate.contains("\"OS4 底栏\""))
        assertFalse(gate.contains("openSubFragment"))
        assertFalse(gate.contains("openComposeFragment"))
        assertFalse(gate.contains("MiuixHomeNavigationFragment"))
        assertFalse(gate.contains("首页分类导航"))
        assertFalse(settings.contains("首页分类导航"))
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
