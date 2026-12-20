package gov.anzong.androidnga.update

import com.alibaba.fastjson2.JSON

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source-level Android wiring contract. Device/theme/Fragment rendering still needs instrumentation. */
class GithubUpdateDialogContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private fun source(path: String) = File(root, "nga_phone_base_3.0/src/main/$path").readText()

    @Test fun settingsManualHookUsesFragmentActivityWithoutStartingAutoForSettings() {
        val host = source("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt")
        assertTrue(host.contains("fun checkManually(activity: FragmentActivity)"))
        assertTrue(host.contains("triggerAutomaticCheck = false"))
        assertTrue(host.contains("fun attach(activity: MainActivity)"))
        assertTrue(host.contains("PreferenceUtils.getData(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true)"))
        assertTrue(host.contains("registerOnSharedPreferenceChangeListener"))
        assertTrue(host.contains("unregisterOnSharedPreferenceChangeListener"))
        assertTrue(host.contains("GithubUpdateFeedback.LATEST"))
        assertTrue(host.contains("GithubUpdateFeedback.CHECK_FAILED"))
    }

    @Test fun manualCheckCanRepeatAndReportsItsTerminalResultOnce() {
        val controller = source("java/gov/anzong/androidnga/update/GithubUpdateController.kt")
        assertTrue(controller.contains("fun requestManually()"))
        assertTrue(controller.contains("fun takeFeedback(): GithubUpdateFeedback?"))
        assertTrue(controller.contains("GithubUpdateFeedback.LATEST"))
        assertTrue(controller.contains("GithubUpdateFeedback.CHECK_FAILED"))
        assertTrue(controller.contains("shown.activate(release.version.tag)"))
        assertTrue(controller.contains("requestGeneration != generation"))
    }

    @Test fun homeActuallyAttachesTheUpdaterAfterTheLegacyPromptHook() {
        val home = source("java/gov/anzong/androidnga/activity/MainActivity.kt")
        val legacy = home.indexOf("fixMultiMainActivityIssue()")
        val updater = home.indexOf("GithubUpdateDialog.attach(this)")
        assertTrue("Legacy multi-MainActivity hook must be present", legacy >= 0)
        assertTrue("Updater must be called from the home Activity", updater >= 0)
        assertTrue("Existing install-version dialog must be considered first", updater > legacy)
    }

    @Test fun publicAttachHookIsDocumentedWithoutChangingMainActivity() {
        val host = source("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt")
        assertTrue(host.contains("fun attach(activity: MainActivity)"))
        assertTrue(host.contains("onFragmentDetached"))
        assertTrue(host.contains("onDestroy"))
        assertTrue(host.contains("owner.controller.pending != null"))
        assertTrue(host.contains("FragmentOnAttachListener"))
        assertTrue(host.contains("onFragmentDetached"))
        assertFalse(host.contains("dismissLegacyUpgradeDialog"))
        assertFalse(host.contains("fragment.dismissAllowingStateLoss()"))
        assertFalse(host.contains("f.dismissAllowingStateLoss()"))
        assertTrue(host.contains("lifecycleScope.launch"))
        assertTrue(host.contains("repeatOnLifecycle(Lifecycle.State.RESUMED)"))
        assertTrue(host.contains("fm.findFragmentByTag(TAG)"))
        assertTrue(host.contains("existingFragment != null"))
    }
    @Test fun sheetIsRetainedByFragmentManagerAndHasEveryRequiredAction() {
        val host = source("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt")
        assertTrue(host.contains("class GithubUpdateSheetFragment : DialogFragment()"))
        assertTrue(host.contains("ClassicComposeDialogHost.createDialog("))
        assertTrue(host.contains("ClassicM3DialogCard("))
        assertTrue(host.contains("findFragmentByTag(GithubUpdateSheetFragment.TAG)"))
        assertTrue(host.contains("showNow"))
        val repository = source("java/gov/anzong/androidnga/update/GithubReleaseRepository.kt")
        assertTrue(repository.contains("GithubRelease.LATEST_ENDPOINT"))
        listOf("releasePageUrl", "apkUrl", "CATEGORY_BROWSABLE", "skip", "ACTION_VIEW", "ActivityNotFoundException").forEach { key -> assertTrue("Missing $key", host.contains(key)) }
        assertTrue(host.contains("R.string.github_updater_notes_heading"))
        assertTrue(host.contains("GithubReleaseNotes.parse("))
        assertTrue(host.contains("dismissAllowingStateLoss"))
    }

    @Test fun restoredSheetRetainsTheLatestReleaseTagAndActualVersionedAssetUrl() {
        val source = JSON.parseObject(GithubReleaseParserTest.fixture())
        source["tag_name"] = "release-fixture-6.3.8"
        source["html_url"] = "https://github.com/tophtab/nga-just-works/releases/tag/release-fixture-6.3.8"
        val asset = (source["assets"] as com.alibaba.fastjson2.JSONArray)[0] as com.alibaba.fastjson2.JSONObject
        asset["browser_download_url"] = "https://github.com/tophtab/nga-just-works/releases/download/release-fixture-6.3.8/NGA-Just-Works-6.3.8.apk"
        val release = requireNotNull(GithubReleaseParser.parse(source.toJSONString()))
        val restored = GithubReleaseParser.parse(GithubReleaseSavedJson.serialize(release))
        assertEquals("release-fixture-6.3.8", restored?.releaseTag)
        assertEquals(release.apkUrl, restored?.apkUrl)
        assertEquals(release.version, restored?.version)
    }
    @Test fun listenersAndRequestDoNotOutliveTheActivityAndSkipIsPreferenceBacked() {
        val host = source("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt")
        val controller = source("java/gov/anzong/androidnga/update/GithubUpdateController.kt")
        assertTrue(host.contains("removeFragmentOnAttachListener"))
        assertTrue(controller.contains("store: GithubSkippedTagStore"))
        assertTrue(host.contains("getSharedPreferences(\"github_updater\""))
        assertTrue(host.contains("last_skipped_stable_tag"))
        assertTrue(host.contains("Intent.FLAG_ACTIVITY_NEW_TASK"))
    }
    @Test fun postedPresentationAndNestedDialogsStayLifecycleSafe() {
        val host = source("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt")
        assertTrue(host.contains("activity.lifecycle.currentState == Lifecycle.State.RESUMED"))
        assertTrue(host.contains("hasBlockingDialogs(activity.supportFragmentManager)"))
        assertTrue(host.contains("hasBlockingDialogs(fragment.childFragmentManager)"))
        assertTrue(host.contains("catch (_: SecurityException)"))
        assertFalse(host.contains("PopupMenu("))
        assertTrue(host.contains("DropdownMenu("))
        assertTrue(host.contains("stringResource(R.string.github_updater_title, release.version.tag)"))
    }

    @Test fun surfaceUsesClassicComposeMaterial3DialogHost() {
        val host = source("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt")
        val composeHost = source("java/sp/phone/ui/fragment/dialog/ClassicComposeDialogHost.kt")
        assertTrue(host.contains("ClassicComposeDialogHost.createDialog("))
        assertTrue(host.contains("ClassicM3DialogCard("))
        assertTrue(host.contains("GithubReleaseNotes.parse("))
        assertTrue(host.contains(".verticalScroll(rememberScrollState())"))
        assertTrue(host.contains("DropdownMenu("))
        assertTrue(host.contains("R.string.github_updater_title"))
        assertTrue(host.contains("R.string.github_updater_date"))
        assertTrue(host.contains("R.string.github_updater_notes_heading"))
        assertTrue(host.contains("R.string.github_updater_empty_notes"))
        assertTrue(host.contains("R.string.github_updater_view_release"))
        assertTrue(host.contains("R.string.github_updater_skip"))
        assertTrue(host.contains("R.string.github_updater_cancel"))
        assertTrue(host.contains("R.string.github_updater_update"))
        assertFalse(host.contains("inflater.inflate("))
        assertFalse(host.contains("AlertDialog.Builder"))
        assertFalse(host.contains("metrics.heightPixels"))
        assertTrue(composeHost.contains("AppM3Theme"))
        assertTrue(composeHost.contains("AlertDialogDefaults.shape"))
        assertTrue(composeHost.contains("AlertDialogDefaults.containerColor"))
    }
}
