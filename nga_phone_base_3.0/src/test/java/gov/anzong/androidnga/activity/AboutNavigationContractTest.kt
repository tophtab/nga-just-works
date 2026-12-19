package gov.anzong.androidnga.activity

import java.io.File
import org.junit.Assert.*
import org.junit.Test
import sp.phone.ui.fragment.SettingsFragment

/** Shared navigation/resource wiring only; not a device or pixel-rendering test. */
class AboutNavigationContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val main = File(root, "nga_phone_base_3.0/src/main")
    private fun source(path: String) = File(main, "java/$path").readText()

    private fun bottomSectionBlock(): String {
        val buildSections = source("sp/phone/ui/fragment/SettingsFragment.kt")
            .substringAfter("override fun buildSections(): List<SettingsSection>")
            .substringBefore("override fun onImageDomainSaved()")
        val lastIndex = buildSections.lastIndexOf("SettingsSection(")
        assertTrue("SettingsFragment.buildSections() must define SettingsSection entries", lastIndex >= 0)
        return buildSections.substring(lastIndex)
    }

    private fun extractSettingsItems(sectionBlock: String): List<Pair<String, String>> {
        val pattern = Regex("""SettingsItem\.(\w+)\s*\(""")
        val result = mutableListOf<Pair<String, String>>()
        var searchStart = 0
        while (true) {
            val match = pattern.find(sectionBlock, searchStart) ?: break
            val type = match.groupValues[1]
            var depth = 1
            var index = match.range.last + 1
            while (index < sectionBlock.length && depth > 0) {
                when (sectionBlock[index]) {
                    '(' -> depth++
                    ')' -> depth--
                }
                index++
            }
            assertEquals("Unbalanced parentheses in SettingsItem.$type", 0, depth)
            result += type to sectionBlock.substring(match.range.first, index)
            searchStart = index
        }
        return result
    }

    @Test fun aboutFollowsManualUpdateInTheSharedBottomSettingsGroup() {
        assertEquals(
            listOf("github_auto_check_updates", "github_check_updates", "about"),
            SettingsFragment.BOTTOM_GROUP_KEYS,
        )
        val group = bottomSectionBlock()
        assertTrue(
            "Bottom section must be untitled",
            Regex("""title\s*=\s*null\b""").containsMatchIn(group.substringBefore("items")),
        )
        val rows = extractSettingsItems(group)
        val keyExprs = rows.map { (_, block) ->
            Regex("""key\s*=\s*([^,\n]+)""").find(block)?.groupValues?.get(1)?.trim()
        }
        assertEquals(
            listOf(
                "PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES",
                "PreferenceKey.KEY_GITHUB_CHECK_UPDATES",
                "PreferenceKey.KEY_ABOUT",
            ),
            keyExprs,
        )
        val (aboutType, about) = rows.last()
        assertEquals("Action", aboutType)
        assertTrue(about.contains("title = getString(R.string.about)"))
        assertFalse(about.contains("PreferenceUtils.putData"))
        assertFalse(about.contains("enabled ="))
        assertFalse(about.contains("openSubFragment"))
        assertFalse(about.contains("openComposeFragment"))
        assertFalse(about.contains("icon"))
    }

    @Test fun settingOpensTheExistingAboutActivityAndKeepsManualUpdateIndependent() {
        val keys = File(root, "lib_base_common/src/main/java/gov/anzong/androidnga/common/PreferenceKey.kt").readText()
        assertTrue(keys.contains("KEY_ABOUT = \"about\""))
        val rows = extractSettingsItems(bottomSectionBlock())
        val aboutBlock = rows.firstOrNull { (_, block) -> block.contains("PreferenceKey.KEY_ABOUT") }?.second
        assertNotNull("About needs its own settings action item", aboutBlock)
        assertTrue(aboutBlock!!.contains("onClick ="))
        assertTrue(aboutBlock.contains("Intent(requireContext(), AboutActivity::class.java)"))
        assertTrue(aboutBlock.contains("startActivity("))
        assertFalse(aboutBlock.contains("GithubUpdateDialog"))
        val manualBlock = rows.firstOrNull { (_, block) -> block.contains("PreferenceKey.KEY_GITHUB_CHECK_UPDATES") }?.second
        assertNotNull("Manual update needs its own settings action item", manualBlock)
        assertTrue(manualBlock!!.contains("GithubUpdateDialog.checkManually(requireActivity())"))
        assertFalse(manualBlock.contains("AboutActivity"))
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
