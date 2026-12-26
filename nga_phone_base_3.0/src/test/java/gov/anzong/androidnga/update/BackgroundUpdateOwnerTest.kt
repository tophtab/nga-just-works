package gov.anzong.androidnga.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundUpdateOwnerTest {
    @Test fun pausingTheNewestPaneReturnsToAnEarlierStillResumedHost() {
        val hosts = UpdateForegroundHosts<String>()
        hosts.onResumed("home")
        hosts.onResumed("details")

        assertTrue(hosts.onPaused("details"))
        assertSame("home", hosts.latest { false })
        assertFalse(hosts.onPaused("details"))
    }

    @Test fun aFinishingHostIsSkippedButANonNewestPauseDoesNotStealOwnership() {
        val hosts = UpdateForegroundHosts<String>()
        hosts.onResumed("home")
        hosts.onResumed("details")
        hosts.onPaused("home")
        assertSame("details", hosts.latest { it != "details" })
        assertTrue(hosts.onPaused("details"))
        assertNull(hosts.latest { true })
    }

    @Test fun onlyTheSettingsRequestOwnerCanCompleteThePermissionRoundTrip() {
        val settings = UpdateSettingsReturnOwner<String>()
        settings.begin("requesting-pane")

        assertFalse(settings.claim("other-pane"))
        assertSame("requesting-pane", settings.current)
        assertTrue(settings.claim("requesting-pane"))
        assertNull(settings.current)
        assertFalse(settings.claim("requesting-pane"))
    }

    @Test fun settingsOwnershipSurvivesConfigurationRecreationAndClearsOnFinish() {
        val settings = UpdateSettingsReturnOwner<String>()
        val retained = "view-model-store-identity"
        settings.begin(retained)
        assertFalse(settings.clear("old-activity-instance"))
        assertFalse(settings.claim("another-pane"))
        assertTrue(settings.claim(retained))
        settings.begin(retained)
        assertTrue(settings.clear(retained))
        assertNull(settings.current)
    }
}
