package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source contracts for reusing the existing Miuix profile data/layout for an external target. */
class MiuixExternalProfileContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private fun main(path: String) = File(root, "nga_phone_base_3.0/src/main/java/$path").readText()
    private fun compact(text: String) = text.replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "").replace(Regex("\\s+"), "")

    @Test fun profileActivityUsesExistingMiuixProfilePresentationForExternalUidOrUsername() {
        val activity = compact(main("gov/anzong/androidnga/activity/ProfileActivity.kt"))
        assertTrue(activity.contains("isMiuixPage()&&mParams!=null&&mParams!!.isNotEmpty()&&!isCurrentUserTarget(intent)"))
        assertTrue(activity.contains("MiuixOtherProfileView.create(this,mParams!!,intent)"))
        assertTrue("Miuix self profile must render pure Compose MiuixPage wrapping MiuixMyProfileScreen",
            activity.contains("NgaMiuixTheme") && activity.contains("MiuixPage(") && activity.contains("MiuixMyProfileScreen("))
        assertTrue("Classic profile must render pure Compose Material 3 UI",
            activity.contains("AppM3Theme") && activity.contains("M3ScaffoldApp(") && activity.contains("ClassicProfileScreen("))
        assertFalse("Legacy activity_user_profile XML inflation must be removed", activity.contains("activity_user_profile"))
    }

    @Test fun externalIntentIdentityIsNeverUsedAsViewerCredentialOwner() {
        val target = compact(main("gov/anzong/androidnga/activity/compose/drawer/MiuixOtherProfileView.kt"))
        assertTrue(target.contains("MiuixMyProfileTarget(query,intent.getStringExtra(\"uid\"),intent.getStringExtra(\"username\"))"))
        assertTrue(target.contains("MiuixMyProfileController(MiuixMyProfileTaskLoader(),target=target)"))
        assertTrue(target.contains("valcurrentOwner={targetViewerOwner()}"))
        assertTrue(target.contains("user?.toMiuixProfileOwner()?:MiuixMyProfileOwner.anonymous()"))
        assertFalse(target.contains("MiuixMyProfileOwner.create(targetUid"))
    }

    @Test fun externalPageReusesExistingInfoAndSignatureLayoutAndOmitsEditActions() {
        val target = compact(main("gov/anzong/androidnga/activity/compose/drawer/MiuixOtherProfileView.kt"))
        assertTrue(target.contains("MiuixMyProfileInfo(details)"))
        assertTrue(target.contains("MiuixMyProfileReputation(details)"))
        assertTrue(target.contains("MiuixMyProfileSignature(details.signature)"))
        val actions = compact(main("gov/anzong/androidnga/activity/compose/drawer/MiuixMyProfileActionFence.kt"))
        assertTrue(actions.contains("Action.MESSAGE"))
        assertTrue(actions.contains("Action.TOPICS"))
        assertTrue(actions.contains("Action.REPLIES"))
        assertTrue(actions.contains("Action.BLACKLIST"))
        assertTrue(actions.contains("Action.BROWSER"))
        assertTrue(actions.contains("Action.COPY"))
        assertTrue("Target viewer has no edit affordance", actions.contains("loaded&&state.target==null)add(Action.SIGNATURE"))
        assertFalse("Readonly target has no avatar editor route", target.contains("launchAvatar"))
        assertTrue("Signature launcher is inert on the readonly target", target.contains("launchSignature={_,_->}"))
    }

    @Test fun usernameAndUidUseJsonProfileLoadTaskQuerySemantics() {
        val loader = compact(main("gov/anzong/androidnga/activity/compose/drawer/MiuixMyProfileTaskLoader.kt"))
        val activity = compact(main("gov/anzong/androidnga/activity/ProfileActivity.kt"))
        assertTrue(loader.contains("overridefunloadQuery(query:String"))
        assertTrue(loader.contains("startTask(query"))
        assertTrue(activity.contains("mParams=\"uid=\$uid\""))
        assertTrue(activity.contains("mParams=\"uid=\${userName.substring(3)}\""))
        assertTrue(activity.contains("mParams=\"username=\${StringUtils.encodeUrl(userName,\"gbk\")}\""))
    }

    @Test fun externalMiuixEarlyReturnDoesNotCancelANullLegacyTaskOnDestroy() {
        val activity = compact(main("gov/anzong/androidnga/activity/ProfileActivity.kt"))
        val retirement = activity.substringAfter("privatefunretireProfileRequest(){").substringBefore("privatefunclearProfileData()")
        assertTrue(retirement.contains("if(mProfileLoadTask!=null){valtask=mProfileLoadTaskmProfileLoadTask=nulltask?.cancel()}"))
        assertTrue(activity.substringAfter("overridefunonDestroy(){").substringBefore("super.onDestroy()").contains("retireProfileRequest()"))
    }

    @Test fun refreshDispatchRunsBeforeAnyResolvedTargetUidRequirement() {
        val actions = compact(main("gov/anzong/androidnga/activity/compose/drawer/MiuixMyProfileActions.kt"))
        val dispatch = actions.substringAfter("privatefundispatch(").substringBefore("funcacheAvatar()")
        val refresh = dispatch.indexOf("if(action==Action.REFRESH){refresh()return}")
        val resolvedUid = dispatch.indexOf("valuid=if(state.target!=null)details?.uid?:returnelselease.owner.uid")
        assertTrue("Failed target loads still expose REFRESH, so dispatch must not require details first", refresh >= 0)
        assertTrue("REFRESH must execute before the unresolved target UID can return", resolvedUid > refresh)
    }

    @Test fun selfDetectionSupportsOnlyExactActiveUidUsernameOrUidAlias() {
        val activity = compact(main("gov/anzong/androidnga/activity/ProfileActivity.kt"))
        val helper = activity.substringAfter("privatefunisCurrentUserTarget(intent:Intent?):Boolean{")
            .substringBefore("@Composable")
        assertTrue(helper.contains("intent.hasExtra(\"uid\")"))
        assertTrue(helper.contains("target.startsWith(\"UID\")"))
        assertTrue(helper.contains("\"uid=\${target.substring(3)}\""))
        assertTrue(helper.contains("isSelfTargetForRouting(query)"))
        val policy = compact(main("sp/phone/profile/ProfileDataCache.kt"))
        assertTrue(policy.contains("query.substring(4)==activeUid"))
        assertTrue(policy.contains("query.substring(9)==encodedUsername"))
        assertFalse(helper.contains("endsWith"))
    }
}
