package gov.anzong.androidnga.activity

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

/** Shared navigation/resource wiring only; not a device or pixel-rendering test. */
class AboutNavigationContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val main = File(root, "nga_phone_base_3.0/src/main")
    private fun source(path: String) = File(main, "java/$path").readText()

    @Test fun aboutFollowsManualUpdateInTheSharedBottomSettingsGroup() {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(main, "res/xml/settings.xml"))
        val nodes = document.getElementsByTagName("PreferenceCategory")
        val group = nodes.item(nodes.length - 1) as Element
        val rows = (0 until group.childNodes.length).mapNotNull { group.childNodes.item(it) as? Element }
        assertEquals(listOf("github_auto_check_updates", "github_check_updates", "about"),
            rows.map { it.getAttribute("android:key") })
        val about = rows.last()
        assertEquals("Preference", about.tagName)
        assertEquals("@string/about", about.getAttribute("android:title"))
        assertEquals("false", about.getAttribute("android:persistent"))
        assertFalse(about.hasAttribute("android:dependency"))
        assertFalse(about.hasAttribute("android:fragment"))
        assertFalse(about.hasAttribute("android:icon"))
    }

    @Test fun settingOpensTheExistingAboutActivityAndKeepsManualUpdateIndependent() {
        val keys = File(root, "lib_base_common/src/main/java/gov/anzong/androidnga/common/PreferenceKey.kt").readText()
        assertTrue(keys.contains("KEY_ABOUT = \"about\""))
        val settings = source("sp/phone/ui/fragment/SettingsFragment.java")
        val start = settings.indexOf("PreferenceKey.KEY_ABOUT.equals(preference.getKey())")
        assertTrue("About needs its own preference click handler", start >= 0)
        val block = settings.substring(start, settings.indexOf("return true;", start) + "return true;".length)
        assertTrue(block.contains("new Intent(requireContext(), AboutActivity.class)"))
        assertTrue(block.contains("startActivity("))
        assertTrue(settings.contains("GithubUpdateDialog.checkManually(requireActivity())"))
    }

    @Test fun homeNoLongerSuppliesOrRendersAnAboutFooter() {
        val drawer = source("gov/anzong/androidnga/activity/compose/drawer/NavigationDrawerFragment.kt")
        val home = source("gov/anzong/androidnga/activity/compose/drawer/MiuixHomeScreen.kt")
        val model = source("gov/anzong/androidnga/activity/compose/drawer/NavigationDrawerViewModel.kt")
        assertFalse(drawer.contains("startAboutNgaClient"))
        assertFalse(drawer.contains("\"关于\""))
        assertFalse(home.contains("footer: MiuixDrawerEntry"))
        assertFalse(home.contains("footer.title"))
        assertFalse(model.contains("startAboutNgaClient"))
    }

    @Test fun aboutKeepsVersionAndChangelogButNoLegacyUpdateAction() {
        val about = source("gov/anzong/androidnga/activity/AboutActivity.kt")
        val models = source("gov/anzong/androidnga/ui/about/AboutModels.kt")
        val screen = source("gov/anzong/androidnga/ui/about/AboutScreen.kt")
        val combined = about + "\n" + models
        assertFalse(combined.contains("检测更新"))
        assertFalse(combined.contains("检查更新"))
        assertFalse(combined.contains("R.drawable.ic_update_24dp"))
        assertFalse(combined.contains("GithubUpdateDialog"))
        assertTrue(models.contains("title = \"版本\""))
        assertTrue(about.contains("R.string.start_title"))
        assertTrue(about.contains("VersionUpgradeDialogFragment().show"))
        assertTrue(models.contains("AboutLinks.RELEASES_URL"))
        assertTrue(about.contains("BuildConfig.VERSION_NAME"))
        assertTrue(about.contains("BaseComposeActivity"))
        assertTrue(screen.contains("androidx.compose.material3."))
        assertTrue(about.contains("AboutScreen("))
        assertTrue(about.contains("MiuixAboutPage("))
    }
}
