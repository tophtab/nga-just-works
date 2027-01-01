package gov.anzong.androidnga.ui.welcome

import android.app.Application
import gov.anzong.androidnga.activity.MiuixMainActivity
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsCoordinator
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsEvent
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsReporter
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsRequest
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsState
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsStore
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsTransport
import gov.anzong.androidnga.common.PreferenceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.theme.ThemeManager

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
// Launching the real drawer initializes process-wide account and theme owners.
// Use a distinct Robolectric sandbox, like the board rendering tests.
@Config(sdk = [35], application = Application::class,
    instrumentedPackages = ["gov.anzong.androidnga.ui.welcome"], qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WelcomeStatisticsTest : WelcomeTestHost() {
    @Before fun resetTheme() = ThemeManager.getInstance().applySavedAppearance()

    private fun record(block: (List<AppearanceStatisticsEvent>) -> Unit) {
        val sent = mutableListOf<AppearanceStatisticsEvent>()
        val store = object : AppearanceStatisticsStore {
            var value: AppearanceStatisticsState? = null
            override fun read() = value
            override fun write(state: AppearanceStatisticsState) { value = state }
        }
        val transport = object : AppearanceStatisticsTransport {
            override fun send(event: AppearanceStatisticsEvent, callback: (Boolean) -> Unit): AppearanceStatisticsRequest {
                sent += event
                callback(true)
                return AppearanceStatisticsRequest {}
            }
        }
        val reporter = AppearanceStatisticsReporter(app) {
            AppearanceStatisticsCoordinator(store, transport, { it.run() }, { 1000L }).also { it.start() }
        }
        try {
            block(sent)
            assertEquals(1L, sent.single().sequence)
            assertEquals(1L, store.value?.sequence)
        } finally {
            app.unregisterActivityLifecycleCallbacks(reporter)
            app.unregisterComponentCallbacks(reporter)
            prefs.unregisterOnSharedPreferenceChangeListener(reporter)
        }
    }

    @Test fun firstReportUsesTheConfirmedMiuixProfileEvenAfterRotation() = withFrames {
        record { sent ->
            launch().use { owner ->
                assertTrue(owner.get().showingWelcome)
                assertTrue(prefs.getBoolean(WELCOME_SHOWN, false))
                click("welcome_primary")
                click("welcome_classic")
                click("welcome_miuix")
                click("welcome_bar_os4")
                owner.recreate()
                draw()
                prefs.edit().putBoolean(PreferenceKey.KEY_BOARD_SUB_TABS, false).apply()
                owner.get().onConfigurationChanged(owner.get().resources.configuration)
                draw()
                assertTrue("Before confirmation: ${sent.map { it.appearance }}", sent.isEmpty())
                repeat(3) { click("welcome_primary") }
                assertHome(owner.get())
                assertEquals("miuix", sent.single().appearance)
                assertEquals("os4", sent.single().profile?.bottomBar)
            }
        }
    }

    @Test fun backAndSkipReportTheEffectiveStyleNotTheDraft() = withFrames {
        ThemeManager.getInstance().applyWelcomePreferences("expressive", prefs.edit())
        assertEquals("expressive", ThemeManager.getInstance().getUiStyle())
        record { sent ->
            launch(MiuixMainActivity::class.java).use { owner ->
                click("welcome_primary")
                click("welcome_miuix")
                owner.get().onBackPressedDispatcher.onBackPressed()
                draw()
                assertTrue("Skip has not happened yet: ${sent.map { it.appearance }}", sent.isEmpty())
                click("welcome_skip")
                assertHome(owner.get())
                assertEquals("expressive", sent.single().appearance)
            }
        }
    }

    @Test fun interruptedWelcomeRecordsNothingUntilTheNextRealForeground() = withFrames {
        record { sent ->
            launch().use { assertTrue(it.get().showingWelcome) }
            assertTrue("Interrupted: ${sent.map { it.appearance }}", sent.isEmpty())
            launch().use { assertHome(it.get()) }
            assertEquals("classic", sent.single().appearance)
        }
    }

    @Test fun defaultChoiceReportsMiuixWithItsActualBar() = withFrames {
        record { sent ->
            launch().use { owner ->
                repeat(3) { click("welcome_primary") }
                assertTrue(sent.isEmpty())
                click("welcome_primary")
                assertHome(owner.get())
                assertTrue(owner.get().isMiuixStyle)
                assertEquals("miuix", sent.single().appearance)
                assertEquals("classic", sent.single().profile?.bottomBar)
                owner.pause().resume()
                draw()
            }
        }
    }

    @Test fun expressiveIsNotCountedAsTheClassicFallback() = withFrames {
        record { sent ->
            launch().use { owner ->
                click("welcome_primary")
                click("welcome_expressive")
                repeat(2) { click("welcome_primary") }
                assertTrue(sent.isEmpty())
                click("welcome_primary")
                assertHome(owner.get())
                assertTrue(owner.get().isExpressiveStyle)
                assertEquals("expressive", sent.single().appearance)
                assertEquals("not_applicable", sent.single().profile?.bottomBar)
            }
        }
    }
}
