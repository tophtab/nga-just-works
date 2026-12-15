package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source connection contracts only; real menu/layout tests live in androidTest. */
class MiuixProfileAccountEntryContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val folder = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer")
    private fun source(name: String) = File(folder, name).readText()
    private fun compact(text: String) = text.replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "").replace(Regex("\\s+"), "")

    @Test fun homeRetiresAvatarMenuAndPlacesTitleInNativeLeadingSlot() {
        val home = compact(source("MiuixHomeScreen.kt"))
        assertFalse("The home top bar must no longer own an avatar/account anchor", home.contains("MiuixHomeAccount("))
        assertFalse(home.contains("accountMenuOpen"))
        assertFalse(home.contains("WindowListPopup("))
        val leading = home.substringAfter("SmallTopAppBar(").substringBefore("actions={")
        assertTrue(leading.contains("title=title,"))
        assertTrue(leading.contains("titlePadding=MIUIX_HOME_TITLE_START_PADDING"))
        assertTrue(home.contains("MIUIX_HOME_TITLE_START_PADDING=24.dp"))
        assertFalse(leading.contains("navigationIcon={"))
        assertFalse(leading.contains("CoilImage"))
        assertTrue(home.contains("MiuixActions(buildList{"))
        assertTrue(home.contains("onClick=onNotifications"))
    }

    @Test fun selfProfileIdentityOwnsRightHandMenuForBothLoginStates() {
        val profile = compact(source("MiuixMyProfileScreen.kt"))
        assertTrue("The existing identity card must own the new end-slot menu", profile.contains("MiuixProfileAccountMenu("))
        assertTrue(profile.contains("onLogin:()->Unit"))
        assertFalse(profile.contains("onAccountMenu"))
        assertTrue(profile.contains("enabled=active&&started.value"))
        val header = profile.substringAfter("item(key=\"account\")").substringBefore("item(key=\"guest\")")
        assertTrue(header.contains("endActions={"))
        assertTrue(header.indexOf("UID") < header.lastIndexOf("MiuixProfileAccountMenu("))
        assertTrue(header.contains("title=details?.name?:owner?.name?:\"未登录\""))
        val home = compact(source("MiuixHomeScreen.kt"))
        assertTrue(home.contains("MiuixMyProfileScreen("))
        assertTrue(home.contains("onLogin=onLogin"))
        assertFalse(compact(source("MiuixOtherProfileView.kt")).substringAfter("internalfunMiuixOtherProfileScreen(").contains("MiuixProfileAccountMenu("))
    }
}
