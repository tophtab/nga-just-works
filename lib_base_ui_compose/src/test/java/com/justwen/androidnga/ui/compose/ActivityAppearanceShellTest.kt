package com.justwen.androidnga.ui.compose

import android.app.Activity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.classic.EdgeSwipeBackHelper
import com.justwen.androidnga.ui.compose.classic.classicColorsFor
import com.justwen.androidnga.ui.compose.expressive.ExpressiveColorPreset
import com.justwen.androidnga.ui.compose.expressive.expressiveColorsFor
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityAppearanceShellTest {

    private class FakeHostActivity(
        shell: ActivityAppearanceShell,
        private val finishing: Boolean = false,
    ) : Activity(), MiuixChromeOwner by shell {
        var recreateCount: Int = 0
            private set

        override fun isFinishing(): Boolean = finishing

        override fun recreate() {
            recreateCount++
        }
    }

    private class FakeThemeManagerService(
        private val nightMode: Boolean = false,
        private val themeIndex: Int = 2,
        private val miuix: Boolean = false,
        private val expressive: Boolean = false,
        private val expressiveDynamicColor: Boolean = false,
        private val expressiveScheme: String = ExpressiveColorPreset.VIOLET.key,
    ) : IThemeManagerService {
        override fun isNightMode(): Boolean = nightMode
        override fun getThemeIndex(): Int = themeIndex
        override fun getTheme(): Int = 0
        override fun isMiuixStyle(): Boolean = miuix
        override fun isExpressiveStyle(): Boolean = expressive
        override fun isExpressiveDynamicColor(): Boolean = expressiveDynamicColor
        override fun getExpressiveColorScheme(): String = expressiveScheme
    }

    @Test
    fun onCreateAfterSuper_enforcesOrderAndMiuixTransitionPolicy() {
        data class Case(
            val name: String,
            val miuix: Boolean = false,
            val expressive: Boolean = false,
            val nativeSplit: Boolean = false,
            val swipeBackEnabled: Boolean = true,
            val isRoot: Boolean = false,
            val legacyOpenHandled: Boolean = false,
            val swipeHelperCreated: Boolean = false,
            val expectTransitions: Boolean = false,
            val expectOpaqueWindow: Boolean = true,
        )

        val cases = listOf(
            Case("classic with swipe back", swipeHelperCreated = true),
            Case("expressive without swipe back", expressive = true),
            Case(
                name = "miuix without swipe back applies opaque transition",
                miuix = true,
                expectTransitions = true,
                expectOpaqueWindow = true,
            ),
            Case(
                name = "miuix with swipe back applies translucent transition",
                miuix = true,
                swipeHelperCreated = true,
                legacyOpenHandled = true,
                expectTransitions = true,
                expectOpaqueWindow = false,
            ),
            Case("miuix native split skips transitions", miuix = true, nativeSplit = true),
            Case("miuix root activity skips transitions", miuix = true, isRoot = true),
        )

        cases.forEach { case ->
            val events = mutableListOf<String>()
            var capturedOpaque: Boolean? = null
            var capturedLegacyHandled: Boolean? = null
            val shell = ActivityAppearanceShell(
                readIsMiuix = { case.miuix },
                readIsExpressive = { case.expressive },
                installPredictiveBack = { events += "predictiveBack" },
                createEdgeSwipeBack = { activity, isMiuix, nativeSplit, swipeEnabled, isRoot ->
                    events += "edgeSwipeBack"
                    assertEquals(case.name, case.miuix, isMiuix)
                    assertEquals(case.name, case.nativeSplit, nativeSplit)
                    assertEquals(case.name, case.swipeBackEnabled, swipeEnabled)
                    assertEquals(case.name, case.isRoot, isRoot)
                    if (case.swipeHelperCreated) EdgeSwipeBackHelper(activity) else null
                },
                applyMiuixTransitions = { _, opaqueWindow, legacyOpenHandled ->
                    events += "miuixTransitions"
                    capturedOpaque = opaqueWindow
                    capturedLegacyHandled = legacyOpenHandled
                },
            )
            val activity = FakeHostActivity(shell)

            shell.captureAppearance()
            assertEquals(case.name, case.miuix, activity.isMiuixStyle)
            assertEquals(case.name, case.expressive, activity.isExpressiveStyle)

            shell.attachAfterSuper(
                activity = activity,
                nativeSplitTransition = case.nativeSplit,
                swipeBackEnabled = case.swipeBackEnabled,
                isRootActivity = case.isRoot,
                legacyOpenHandled = case.legacyOpenHandled,
            )

            val expectedEvents = buildList {
                add("predictiveBack")
                add("edgeSwipeBack")
                if (case.expectTransitions) add("miuixTransitions")
            }
            assertEquals(case.name, expectedEvents, events)
            assertEquals(case.name, case.swipeHelperCreated, shell.hasEdgeSwipeBack)
            if (case.expectTransitions) {
                assertEquals(case.name, case.expectOpaqueWindow, capturedOpaque)
                assertEquals(case.name, case.legacyOpenHandled, capturedLegacyHandled)
            }
        }
    }

    @Test
    fun disableSwipeBack_clearsHelperAndSkipsPostCreateColorResolution() {
        val shell = ActivityAppearanceShell(
            readIsMiuix = { false },
            readIsExpressive = { false },
            installPredictiveBack = {},
            createEdgeSwipeBack = { activity, _, _, _, _ -> EdgeSwipeBackHelper(activity) },
            applyMiuixTransitions = { _, _, _ -> },
        )
        val activity = FakeHostActivity(shell)

        shell.captureAppearance()
        shell.attachAfterSuper(activity)
        assertTrue(shell.hasEdgeSwipeBack)

        shell.disableSwipeBack()
        assertFalse(shell.hasEdgeSwipeBack)

        var colorResolved = false
        shell.onPostCreate {
            colorResolved = true
            0xFF123456.toInt()
        }
        assertFalse(colorResolved)
    }

    @Test
    fun onResume_recreatesOnAppearanceChangeAndRefreshesBackgroundOnlyWhenActive() {
        val previousService = ServiceRegistry.getOrNull<IThemeManagerService>()
        val previousExit = NgaUiStyle.appearanceExitInProgress
        try {
            NgaUiStyle.appearanceExitInProgress = false
            ServiceRegistry.register<IThemeManagerService>(FakeThemeManagerService(miuix = false))

            val shell = ActivityAppearanceShell(
                readIsMiuix = { false },
                readIsExpressive = { false },
                installPredictiveBack = {},
                createEdgeSwipeBack = { activity, _, _, _, _ -> EdgeSwipeBackHelper(activity) },
                applyMiuixTransitions = { _, _, _ -> },
            )
            val activity = FakeHostActivity(shell)
            shell.captureAppearance()
            shell.attachAfterSuper(activity)

            var bgCalls = 0
            val recreatedSame = shell.onResume(activity) {
                bgCalls++
                0xFF112233.toInt()
            }
            assertFalse(recreatedSame)
            assertEquals(0, activity.recreateCount)
            assertEquals(1, bgCalls)

            ServiceRegistry.register<IThemeManagerService>(FakeThemeManagerService(miuix = true))
            val recreatedChanged = shell.onResume(activity) {
                bgCalls++
                0xFF112233.toInt()
            }
            assertTrue(recreatedChanged)
            assertEquals(1, activity.recreateCount)
            assertEquals(1, bgCalls)
        } finally {
            NgaUiStyle.appearanceExitInProgress = previousExit
            if (previousService != null) {
                ServiceRegistry.register(previousService)
            }
        }
    }

    @Test
    fun resolveComposeContainerBackgroundArgb_matchesAllAppearancesAndOverrides() {
        assertEquals(
            0xFFF7F7F7.toInt(),
            resolveComposeContainerBackgroundArgb(
                context = null,
                isMiuixStyle = true,
                isExpressiveStyle = false,
                themeManager = FakeThemeManagerService(nightMode = false),
            ),
        )
        assertEquals(
            0xFF000000.toInt(),
            resolveComposeContainerBackgroundArgb(
                context = null,
                isMiuixStyle = true,
                isExpressiveStyle = false,
                themeManager = FakeThemeManagerService(nightMode = true),
            ),
        )

        listOf(false, true).forEach { dark ->
            val expressiveExpected = expressiveColorsFor(
                context = null,
                darkTheme = dark,
                presetKey = ExpressiveColorPreset.OCEAN.key,
                dynamicColor = false,
            ).windowBackground.toArgb()
            assertEquals(
                expressiveExpected,
                resolveComposeContainerBackgroundArgb(
                    context = null,
                    isMiuixStyle = false,
                    isExpressiveStyle = true,
                    themeManager = FakeThemeManagerService(
                        nightMode = dark,
                        expressiveScheme = ExpressiveColorPreset.OCEAN.key,
                        expressiveDynamicColor = false,
                    ),
                ),
            )
        }

        listOf(0, 1, 2).forEach { themeIndex ->
            listOf(false, true).forEach { dark ->
                val classicExpected = classicColorsFor(darkTheme = dark, themeIndex = themeIndex)
                    .rowPrimary
                    .toArgb()
                assertEquals(
                    classicExpected,
                    resolveComposeContainerBackgroundArgb(
                        context = null,
                        isMiuixStyle = false,
                        isExpressiveStyle = false,
                        themeManager = FakeThemeManagerService(nightMode = dark, themeIndex = themeIndex),
                    ),
                )
            }
        }

        val customExpected = classicColorsFor(darkTheme = false, themeIndex = 2)
            .aboutWindowBackground
            .toArgb()
        assertEquals(
            customExpected,
            resolveComposeContainerBackgroundArgb(
                context = null,
                isMiuixStyle = false,
                isExpressiveStyle = false,
                themeManager = null,
                classicContainerColor = { it.aboutWindowBackground },
            ),
        )
        assertEquals(
            Color(0xFF123456).toArgb(),
            resolveComposeContainerBackgroundArgb(
                context = null,
                isMiuixStyle = false,
                isExpressiveStyle = false,
                themeManager = FakeThemeManagerService(),
                classicContainerColor = { Color(0xFF123456) },
            ),
        )
    }
}
