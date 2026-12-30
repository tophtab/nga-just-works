package gov.anzong.androidnga.activity.compose.drawer

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.ui.TabletSplit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real layouts and icon vectors, not string snapshots or injected fake UI. */
@RunWith(AndroidJUnit4::class)
class MiuixThreeTabsInstrumentedTest {
    @Test fun selectedAndUnselectedNavigationIconsAreDifferentVectors() {
        for (id in MIUIX_HOME_NAV_IDS) assertNotEquals(id,
            miuixHomeDestinationIcon(id, false), miuixHomeDestinationIcon(id, true))
        assertEquals("AllBoardsOutline", miuixHomeDestinationIcon("all", false).name)
        assertEquals("AllBoardsFilled", miuixHomeDestinationIcon("all", true).name)
        assertEquals(listOf("bookmark", "all", "profile"), MIUIX_HOME_NAV_IDS)
    }

    @Test fun realStylePreferenceMigratesPersistsAndNeverWritesClassicOrder() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val preferences = gov.anzong.androidnga.base.util.PreferenceUtils.getDefaultPreferences()
        val styleBefore = preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null)
        val profileKey = gov.anzong.androidnga.common.PreferenceKey.KEY_MIUIX_PROFILE_STYLE
        val profileBefore = preferences.getString(profileKey, null)
        val legacyBefore = preferences.getString(MIUIX_HOME_NAV_KEY, null)
        val classicBefore = preferences.getString(LEGACY_HOME_ORDER_KEY, null)
        try {
            assertTrue(preferences.edit().remove(MIUIX_BOTTOM_BAR_STYLE_KEY).remove(profileKey)
                .putString(MIUIX_HOME_NAV_KEY, """{"v":1,"style":"floating","hidden":["bookmark"],"order":["club"]}""").commit())
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    org.junit.Assume.assumeTrue(sp.phone.theme.ThemeManager.getInstance().isMiuixStyle)
                    val fragment = activity.supportFragmentManager.fragments
                        .filterIsInstance<sp.phone.ui.fragment.SettingsFragment>().single()
                    val categories = fragment.currentCategories()
                    val owners = categories.flatMap { category ->
                        category.sections.flatMap { it.items }.filter { it.key == MIUIX_BOTTOM_BAR_STYLE_KEY }
                            .map { category.id }
                    }
                    assertEquals(listOf(sp.phone.ui.fragment.SettingsFragment.CATEGORY_APPEARANCE), owners)
                    for (query in listOf("液态玻璃", "Liquid")) {
                        val results = gov.anzong.androidnga.ui.settings.searchSettingsCategories(categories, query)
                        assertEquals(listOf(MIUIX_BOTTOM_BAR_STYLE_KEY), results.flatMap { it.items }.map { it.key })
                    }
                    val style = requireNotNull(fragment.findSettingItem(MIUIX_BOTTOM_BAR_STYLE_KEY) as? gov.anzong.androidnga.ui.settings.SettingsItem.Choice)
                    val profile = fragment.findSettingItem(profileKey) as gov.anzong.androidnga.ui.settings.SettingsItem.Choice
                    assertEquals("个人资料样式", profile.title)
                    assertEquals(listOf("经典", "分组"), profile.entries)
                    assertEquals("经典", profile.selectedEntry)
                    profile.onValueSelected("grouped")
                    assertEquals(MiuixProfileStyle.Grouped, MiuixHomeNavigationRepository.config.value.profileStyle)
                    assertEquals("floating", style.selectedValue)
                    assertEquals(listOf("classic", "floating", "os4", "liquid"), style.values)
                    assertNull(fragment.findSettingItem(MIUIX_HOME_NAV_KEY))
                    // Check the same call stack, before any queued listener, resume, or recreation.
                    for (next in listOf("liquid", "classic", "floating", "os4")) {
                        style.onValueSelected(next)
                        assertEquals(next, MiuixHomeNavigationRepository.config.value.style)
                        assertEquals(next, preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null))
                    }
                }
                instrumentation.waitForIdleSync()
                assertEquals("os4", preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null))
                assertEquals("os4", MiuixHomeNavigationRepository.config.value.style)
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.fragments
                        .filterIsInstance<sp.phone.ui.fragment.SettingsFragment>().single()
                    val choice = fragment.findSettingItem(MIUIX_BOTTOM_BAR_STYLE_KEY)
                        as gov.anzong.androidnga.ui.settings.SettingsItem.Choice
                    choice.onValueSelected("liquid")
                }
                instrumentation.waitForIdleSync()
                assertEquals("liquid", preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null))
                assertEquals("liquid", MiuixHomeNavigationRepository.config.value.style)
                assertEquals("liquid", MiuixHomeNavigationRepository.initialStyle())
                assertEquals(classicBefore, preferences.getString(LEGACY_HOME_ORDER_KEY, null))
                assertEquals("grouped", preferences.getString(profileKey, null))
                assertEquals(MiuixProfileStyle.Grouped, MiuixHomeNavigationRepository.config.value.profileStyle)
            }
        } finally {
            assertTrue(preferences.edit().putString(MIUIX_BOTTOM_BAR_STYLE_KEY, styleBefore)
                .putString(profileKey, profileBefore).putString(MIUIX_HOME_NAV_KEY, legacyBefore).commit())
        }
    }

    @Test fun darkModeChoiceAndBarStyleLiveInAppearanceCategory() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.fragments
                    .filterIsInstance<sp.phone.ui.fragment.SettingsFragment>().single()
                val sections = fragment.findCategorySections(sp.phone.ui.fragment.SettingsFragment.CATEGORY_APPEARANCE)
                val appearanceSection = requireNotNull(sections.firstOrNull { section ->
                    section.items.any { it.key == gov.anzong.androidnga.common.PreferenceKey.KEY_DARK_MODE_OPTION }
                })
                val visibleKeys = appearanceSection.items.map { it.key }
                assertFalse(gov.anzong.androidnga.common.PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM in visibleKeys)
                assertFalse(gov.anzong.androidnga.common.PreferenceKey.NIGHT_MODE in visibleKeys)
                if (MIUIX_BOTTOM_BAR_STYLE_KEY in visibleKeys) {
                    assertEquals(
                        "Bar style must immediately follow Appearance",
                        visibleKeys.indexOf(gov.anzong.androidnga.common.PreferenceKey.KEY_UI_STYLE) + 1,
                        visibleKeys.indexOf(MIUIX_BOTTOM_BAR_STYLE_KEY),
                    )
                }
            }
        }
    }

    @Test fun actualHomeTitleIsCentredInTheWholeTabletWindow() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                org.junit.Assume.assumeTrue(TabletSplit.isTabletDevice(activity))
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        Box(Modifier.fillMaxSize()) {
                            MiuixHomeScreen(ForumBoardViewModel, {}, {}, {}, {}, {})
                        }
                    }
                })
            }
            frames(scenario)
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val device = instrumentation.uiAutomation
            device.waitForIdle(150, 3_000)
            val root = requireNotNull(device.rootInActiveWindow)
            val activityDensity = instrumentation.targetContext.resources.displayMetrics.density
            val rootWidth = android.graphics.Rect().also { root.getBoundsInScreen(it) }.width()
            val candidates = buildList {
                fun visit(node: android.view.accessibility.AccessibilityNodeInfo) {
                    if (node.text?.toString() == "收藏板块") {
                        val bounds = android.graphics.Rect()
                        node.getBoundsInScreen(bounds)
                        if (bounds.top < 100 * activityDensity && bounds.centerX() > rootWidth / 3) add(node)
                    }
                    for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
                }
                visit(root)
            }
            assertEquals("The root toolbar must own one title", 1, candidates.size)
            val title = android.graphics.Rect()
            candidates.single().getBoundsInScreen(title)
            val window = android.graphics.Rect()
            root.getBoundsInScreen(window)
            assertEquals("Title centre must include the rail width", window.exactCenterX(), title.exactCenterX(), 2f)
        }
    }

    @Test fun singleGroupStaysHeaderlessAcrossDestinationRoundTrip() {
        withLoggedOutHome { scenario ->
            awaitDestination("bookmark")
            val name = ForumBoardViewModel.bookmarkGroups.value.items.single().name
            val add = InstrumentationRegistry.getInstrumentation().targetContext
                .getString(gov.anzong.androidnga.R.string.bookmark_group_add)
            fun checkBookmarkPage() {
                val nodes = accessibilityNodes()
                assertTrue("The empty grid keeps the create action", nodes.any { it.text?.toString() == add })
                assertFalse("The single group has no capsule", nodes.any { it.text?.toString() == name })
            }
            checkBookmarkPage()
            swipeContent(scenario, left = true)
            awaitDestination("all")
            swipeContent(scenario, left = false)
            awaitDestination("bookmark")
            checkBookmarkPage()
        }
    }

    /** Real input against MiuixHomeScreen; never replace this with a fake HorizontalPager.
     * Device-only follow-up. Use a disposable, logged-out test app: profile selection must
     * not launch live account work just to validate destination gesture ownership.
     */
    @Test fun realContentSwipesReachAllThreeDestinationsAndReturnWithoutChangingAllCategory() {
        withLoggedOutHome { scenario ->
            awaitDestination("bookmark")
            swipeContent(scenario, left = true)
            awaitDestination("all")
            val categoryBefore = selectedCategory()
            swipeContent(scenario, left = true)
            awaitDestination("profile")
            swipeContent(scenario, left = false)
            awaitDestination("all")
            assertEquals("Cross-destination swipes must not silently navigate All's category pager",
                categoryBefore, selectedCategory())
            swipeContent(scenario, left = false)
            awaitDestination("bookmark")
        }
    }

    @Test fun rapidProfileBookmarkClicksDoNotBounceBackAfterOldAnimationCancellation() {
        withLoggedOutHome {
            awaitDestination("bookmark")
            // Resolve both stable hosts before clicking; no idle/tree traversal between requests.
            val profile = destinationNode("profile")
            val bookmark = destinationNode("bookmark")
            assertTrue(profile.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
            assertTrue(bookmark.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
            awaitDestination("bookmark")
            assertDestinationRemains("bookmark")
        }
    }

    private fun withLoggedOutHome(block: (ActivityScenario<SettingsActivity>) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            assertTrue("Use a disposable logged-out test app; do not load a real profile",
                com.justwent.androidnga.bu.UserManager.getUserList().isEmpty())
        }
        val preferences = gov.anzong.androidnga.base.util.PreferenceUtils.getDefaultPreferences()
        val styleBefore = preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null)
        val profileKey = gov.anzong.androidnga.common.PreferenceKey.KEY_MIUIX_PROFILE_STYLE
        val profileBefore = preferences.getString(profileKey, null)
        try {
            assertTrue(preferences.edit().putString(MIUIX_BOTTOM_BAR_STYLE_KEY, "floating").commit())
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContentView(ComposeView(activity).apply {
                        setContent {
                            Box(Modifier.fillMaxSize()) {
                                MiuixHomeScreen(ForumBoardViewModel, {}, {}, {}, {}, {})
                            }
                        }
                    })
                }
                frames(scenario)
                block(scenario)
            }
        } finally {
            assertTrue(preferences.edit().putString(MIUIX_BOTTOM_BAR_STYLE_KEY, styleBefore).commit())
        }
    }

    private fun accessibilityNodes(): List<android.view.accessibility.AccessibilityNodeInfo> {
        val root = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow)
        return buildList {
            fun visit(node: android.view.accessibility.AccessibilityNodeInfo) {
                if (node.isVisibleToUser) add(node)
                for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
            }
            visit(root)
        }
    }

    private fun destinationNode(id: String): android.view.accessibility.AccessibilityNodeInfo {
        val label = miuixHomeCategoryTitle(id)
        val labels = accessibilityNodes().filter {
            it.text?.toString() == label || it.contentDescription?.toString() == label
        }
        assertTrue("Missing real destination node: $label", labels.isNotEmpty())
        val clickable = labels.mapNotNull { labelNode ->
            generateSequence(labelNode) { it.parent }.firstOrNull { it.isClickable }
        }.distinctBy { node -> android.graphics.Rect().also(node::getBoundsInScreen).toShortString() }
        assertEquals("Destination must have one real clickable owner: $label", 1, clickable.size)
        return clickable.single()
    }

    private fun awaitDestination(id: String) {
        val deadline = SystemClock.uptimeMillis() + 4_000
        var selected = false
        do {
            selected = runCatching { destinationNode(id).isSelected }.getOrDefault(false)
            if (selected) break
            SystemClock.sleep(16)
        } while (SystemClock.uptimeMillis() < deadline)
        assertTrue("Real navigation selection did not reach $id", selected)
        // Selection can change at the snap boundary before the spring has settled.
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(150, 3_000)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val selectedIds = MIUIX_HOME_NAV_IDS.filter { destinationNode(it).isSelected }
        assertEquals("Exactly one destination must be selected", listOf(id), selectedIds)
    }

    private fun selectedCategory(): String {
        val destinationTitles = MIUIX_HOME_NAV_IDS.map(::miuixHomeCategoryTitle).toSet()
        val labels = accessibilityNodes().filter { node ->
            val text = node.text?.toString()
            !text.isNullOrBlank() && text !in destinationTitles &&
                generateSequence(node) { it.parent }.take(3).any { it.isSelected }
        }.map { it.text.toString() }.distinct()
        assertEquals("The real cached All page must expose exactly one selected category", 1, labels.size)
        return labels.single()
    }

    private fun assertDestinationRemains(id: String) {
        val deadline = SystemClock.uptimeMillis() + 800
        do {
            assertTrue("An obsolete navigation request bounced selection back from $id", destinationNode(id).isSelected)
            SystemClock.sleep(16)
        } while (SystemClock.uptimeMillis() < deadline)
    }

    private fun swipeContent(scenario: ActivityScenario<SettingsActivity>, left: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val root = requireNotNull(instrumentation.uiAutomation.rootInActiveWindow)
        val window = android.graphics.Rect().also(root::getBoundsInScreen)
        var usesRail = false
        scenario.onActivity { activity ->
            val widthDp = window.width() / activity.resources.displayMetrics.density
            usesRail = MiuixHomeNavigationPolicy.rail(TabletSplit.isTabletDevice(activity), widthDp, MIUIX_HOME_RAIL_WIDTH_DP)
        }
        val contentLeft = if (usesRail) {
            val railRight = MIUIX_HOME_NAV_IDS.maxOf { id ->
                android.graphics.Rect().also(destinationNode(id)::getBoundsInScreen).right
            }
            railRight.toFloat()
        } else window.left.toFloat()
        val contentWidth = window.right - contentLeft
        val start = contentLeft + contentWidth * if (left) 0.82f else 0.18f
        val end = contentLeft + contentWidth * if (left) 0.18f else 0.82f
        val y = window.top + window.height() * 0.58f // Below top tabs, above the destination bar.
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float) {
            val event = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue("Native pointer injection failed", instrumentation.uiAutomation.injectInputEvent(event, true)) }
            finally { event.recycle() }
        }
        send(android.view.MotionEvent.ACTION_DOWN, start)
        try {
            for (step in 1..18) {
                SystemClock.sleep(16)
                send(android.view.MotionEvent.ACTION_MOVE, start + (end - start) * step / 18f)
            }
        } finally { send(android.view.MotionEvent.ACTION_UP, end) }
    }

    private fun frames(scenario: ActivityScenario<SettingsActivity>) {
        val done = CountDownLatch(1)
        scenario.onActivity { activity ->
            var count = 0
            val deadline = SystemClock.uptimeMillis() + 2000
            activity.window.decorView.postOnAnimation(object : Runnable {
                override fun run() {
                    if (++count >= 5 || SystemClock.uptimeMillis() >= deadline) done.countDown()
                    else activity.window.decorView.postOnAnimation(this)
                }
            })
        }
        assertTrue(done.await(4, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
}
