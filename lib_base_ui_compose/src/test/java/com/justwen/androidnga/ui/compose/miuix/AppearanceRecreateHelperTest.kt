package com.justwen.androidnga.ui.compose.miuix

import android.app.Activity
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import org.junit.Assert.assertEquals
import org.junit.Test

class AppearanceRecreateHelperTest {

    private class FakeHostActivity(
        override val isMiuixStyle: Boolean,
        override val isExpressiveStyle: Boolean,
        private val finishing: Boolean = false,
    ) : Activity(), MiuixChromeOwner {
        override val miuixChrome: MiuixChromeState = MiuixChromeState()
        var recreateCount: Int = 0
            private set

        override fun isFinishing(): Boolean = finishing

        override fun recreate() {
            recreateCount++
        }
    }

    private data class Case(
        val name: String,
        val isFinishing: Boolean = false,
        val appearanceExitInProgress: Boolean = false,
        val activityMiuix: Boolean = false,
        val activityExpressive: Boolean = false,
        val currentMiuix: Boolean = false,
        val currentExpressive: Boolean = false,
        val expectedRecreate: Boolean,
    )

    @Test
    fun recreateIfAppearanceChanged_matchesExpectedDecisions() {
        val cases = listOf(
            Case("same classic", expectedRecreate = false),
            Case("same miuix", activityMiuix = true, currentMiuix = true, expectedRecreate = false),
            Case("same expressive", activityExpressive = true, currentExpressive = true, expectedRecreate = false),
            Case("classic to miuix", currentMiuix = true, expectedRecreate = true),
            Case("classic to expressive", currentExpressive = true, expectedRecreate = true),
            Case("miuix to expressive", activityMiuix = true, currentExpressive = true, expectedRecreate = true),
            Case("finishing suppresses recreate", isFinishing = true, currentMiuix = true, expectedRecreate = false),
            Case("exit in progress suppresses recreate", appearanceExitInProgress = true, currentExpressive = true, expectedRecreate = false),
        )

        val previousService = ServiceRegistry.getOrNull<IThemeManagerService>()
        val previousExit = NgaUiStyle.appearanceExitInProgress
        try {
            cases.forEach { case ->
                NgaUiStyle.appearanceExitInProgress = case.appearanceExitInProgress
                ServiceRegistry.register<IThemeManagerService>(
                    object : IThemeManagerService {
                        override fun isNightMode(): Boolean = false
                        override fun getThemeIndex(): Int = 0
                        override fun getTheme(): Int = 0
                        override fun isMiuixStyle(): Boolean = case.currentMiuix
                        override fun isExpressiveStyle(): Boolean = case.currentExpressive
                    },
                )
                val host = FakeHostActivity(
                    isMiuixStyle = case.activityMiuix,
                    isExpressiveStyle = case.activityExpressive,
                    finishing = case.isFinishing,
                )
                val recreated = host.recreateIfAppearanceChanged()
                assertEquals(case.name, case.expectedRecreate, recreated)
                assertEquals(case.name, if (case.expectedRecreate) 1 else 0, host.recreateCount)
            }
        } finally {
            NgaUiStyle.appearanceExitInProgress = previousExit
            if (previousService != null) {
                ServiceRegistry.register(previousService)
            }
        }
    }
}
