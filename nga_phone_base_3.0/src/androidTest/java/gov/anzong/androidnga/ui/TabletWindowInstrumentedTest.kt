package gov.anzong.androidnga.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Rect
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.window.WindowSdkExtensions
import androidx.window.WindowSdkExtensionsDecorator
import androidx.window.core.ExperimentalWindowApi
import androidx.window.embedding.DividerAttributes
import androidx.window.embedding.EmbeddingAnimationBackground
import androidx.window.embedding.EmbeddingAnimationParams
import androidx.window.embedding.SplitAttributes
import androidx.window.layout.WindowMetrics
import androidx.window.layout.WindowMetricsCalculator
import androidx.window.layout.WindowMetricsCalculatorDecorator
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.min
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class TabletWindowInstrumentedTest {

    @Test
    fun tabletIdentity_tracksMaximumWindowAndSurvivesNarrowPane() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val calc = WindowMetricsCalculator.getOrCreate()
                val maximum = calc.computeMaximumWindowMetrics(activity)
                val shortSideDp = (min(maximum.bounds.width(), maximum.bounds.height()) / activity.resources.displayMetrics.density).roundToInt()

                if (shortSideDp >= 600) {
                    val pane = Configuration(activity.resources.configuration).apply {
                        screenWidthDp = 400; screenHeightDp = 800; smallestScreenWidthDp = 400
                    }
                    val paneRes = activity.createConfigurationContext(pane).resources
                    val narrow = object : ContextWrapper(activity) {
                        override fun getApplicationContext(): Context = this
                        override fun getResources(): Resources = paneRes
                    }
                    assertTrue(TabletSplit.isTabletDevice(narrow))
                } else {
                    Assume.assumeTrue(maximum.bounds.width() > 0)
                }

                try {
                    listOf(
                        Triple(1280, 800, true),
                        Triple(393, 852, false),
                        Triple(800, 1280, true),
                    ).forEach { (w, h, expected) ->
                        @OptIn(ExperimentalWindowApi::class)
                        WindowMetricsCalculator.overrideDecorator(object : WindowMetricsCalculatorDecorator {
                            override fun decorate(calculator: WindowMetricsCalculator) = object : WindowMetricsCalculator {
                                override fun computeCurrentWindowMetrics(host: Activity) = calculator.computeCurrentWindowMetrics(host)
                                override fun computeMaximumWindowMetrics(host: Activity) = WindowMetrics(Rect(0, 0, w, h), 1f)
                            }
                        })
                        assertEquals(expected, TabletSplit.isTabletDevice(activity))
                        WindowMetricsCalculator.reset()
                    }
                } finally {
                    WindowMetricsCalculator.reset()
                }
            }
        }
    }

    @Test
    fun splitAttributes_respectExtensionGates() {
        val create = TabletSplit::class.java.getDeclaredMethod("splitAttributes", Int::class.javaPrimitiveType).apply { isAccessible = true }
        try {
            for (ext in listOf(0, 4, 5, 6)) {
                @OptIn(ExperimentalWindowApi::class)
                WindowSdkExtensions.overrideDecorator(object : WindowSdkExtensionsDecorator {
                    override fun decorate(windowSdkExtensions: WindowSdkExtensions) =
                        object : WindowSdkExtensions() { override val extensionVersion = ext }
                })
                val color = Color.rgb(24, 24, 24)
                val attrs = create.invoke(TabletSplit, color) as SplitAttributes
                assertEquals(SplitAttributes.SplitType.ratio(0.5f), attrs.splitType)
                val anim = attrs.animationParams
                if (ext >= 5) {
                    assertEquals(color, (anim.animationBackground as EmbeddingAnimationBackground.ColorBackground).color)
                } else {
                    assertEquals(EmbeddingAnimationBackground.DEFAULT, anim.animationBackground)
                }
                assertEquals(EmbeddingAnimationParams.AnimationSpec.DEFAULT, anim.openAnimation)
                assertEquals(DividerAttributes.NO_DIVIDER, attrs.dividerAttributes)
                WindowSdkExtensions.reset()
            }
        } finally {
            WindowSdkExtensions.reset()
        }
    }
}
