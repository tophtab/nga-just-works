package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MiuixLiquidNavigationWiringTest {
    @Test fun liquidNavigationMatchesOs4LabelScaleAndUsesNeutralSelection() {
        assertEquals(10, MIUIX_LIQUID_NAV_LABEL_SP)
        val light = liquidNavigationIndicatorColor(isDark = false)
        val dark = liquidNavigationIndicatorColor(isDark = true)
        for (tint in listOf(light, dark)) {
            assertTrue("Selection must show the underlying glass", tint.alpha in 0.15f..0.32f)
            assertEquals(tint.red, tint.green, 0.001f)
            assertEquals(tint.red, tint.blue, 0.001f)
        }
        assertTrue("Dark surfaces need a lighter gray overlay", dark.red > light.red)
    }

    @Test fun liquidWinsOverOldStyleAndKeepsTheSameSelectedDestinationAsOs4() {
        val policy = MiuixHomeNavigationPolicy
        val old = MiuixHomeNavigationConfig("os4")
        val chosen = MiuixHomeNavigationConfig(policy.resolveStyle("liquid", policy.encode(old)))
        val restored = policy.load(policy.encode(chosen), null)
        assertEquals("liquid", restored.style)
        assertEquals(policy.visible(old), policy.visible(restored))
        for (id in listOf("bookmark", "all", "profile")) assertEquals(id, policy.selected(restored, id))
    }

    @Test fun statisticsAllowTheResolvedBarOnlyForMiuix() {
        for ((sdk, expected) in listOf(32 to "floating", 33 to "liquid")) {
            val resolved = MiuixHomeNavigationPolicy.platformStyle("liquid", sdk)
            for (appearance in listOf("miuix", "classic", "expressive")) {
                val profile = AppearanceStatisticsProfile.fromConfiguration(
                    gov.anzong.androidnga.BuildConfig.VERSION_NAME, appearance, resolved,
                    tablet = false, splitEnabled = false, homeLayout = "fill",
                )
                assertTrue(profile.isValidFor(appearance))
                assertEquals(if (appearance == "miuix") expected else AppearanceStatisticsProfile.NOT_APPLICABLE,
                    profile.bottomBar)
            }
        }
    }
}
