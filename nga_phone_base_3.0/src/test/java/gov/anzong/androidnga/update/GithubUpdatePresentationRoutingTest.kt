package gov.anzong.androidnga.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The restored update Fragment keeps one stable identity but has exactly one presentation host. */
class GithubUpdatePresentationRoutingTest {
    @Test fun capturedAppearanceHasExactlyOneWindowOwner() {
        val miuix = GithubUpdatePresentation.capture(miuixStyleAtCreation = true)
        val classic = GithubUpdatePresentation.capture(miuixStyleAtCreation = false)
        assertTrue(miuix.usesMiuix)
        assertFalse(miuix.showsDialog)
        assertFalse(classic.usesMiuix)
        assertTrue(classic.showsDialog)
        assertEquals(!miuix.usesMiuix, miuix.showsDialog)
    }

    @Test fun failedExternalOrSkipActionKeepsTheSheetAvailableForRetry() {
        val state = GithubUpdateSheetState()
        var calls = 0
        state.performAction { calls++; false }
        assertTrue(state.show)
        state.performAction { calls++; true }
        assertFalse(state.show)
        assertEquals(2, calls)
        state.performAction { calls++; true }
        assertEquals("Ignore extra taps during exit animation", 2, calls)
    }

    @Test fun cancelHidesTheSheetWithoutInvokingAnExternalOrSkipAction() {
        val state = GithubUpdateSheetState()
        state.requestDismiss()
        assertFalse(state.show)
        var called = false
        state.performAction { called = true; true }
        assertFalse(called)
    }

    @Test fun retainedFragmentFreezesAppearanceAndSelectsExactlyOneHost() {
        val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
        val source = File(
            root,
            "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/update/GithubUpdateDialog.kt",
        ).readText()
        val fragment = source.substringAfter("class GithubUpdateSheetFragment : DialogFragment()")

        assertTrue("Capture appearance once in Fragment.onCreate", fragment.contains("GithubUpdatePresentation.capture"))
        assertTrue("DialogFragment window is disabled for Compose presentation", fragment.contains("setShowsDialog(presentation.showsDialog)"))
        assertTrue("Miuix content has a dedicated renderer", fragment.contains("MiuixGithubUpdateSheet"))
        assertTrue("Classic uses ClassicComposeDialogHost", fragment.contains("ClassicComposeDialogHost.createDialog"))
        assertTrue("Classic renders through ClassicM3DialogCard", source.contains("ClassicM3DialogCard("))
        assertFalse("Classic no longer inflates an XML layout", fragment.contains("inflater.inflate("))
        assertTrue("Compose host is attached only to the Activity decor", fragment.contains("decor.addView"))
        assertTrue("Compose host lives through the Miuix exit animation", fragment.contains("onDismissFinished"))
        assertTrue("The owned host is removed after dismissal", fragment.contains("decor.removeView"))
    }
}
