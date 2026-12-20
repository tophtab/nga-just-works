package gov.anzong.androidnga.update

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import sp.phone.ui.fragment.SettingsFragment

/** Resource and Android wiring contracts; does not claim device/rendering coverage. */
class GithubUpdateSettingsContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }

    private fun xml(path: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File(root, "nga_phone_base_3.0/src/main/res/$path"))

    private fun settingsSource(): String =
        File(root, "nga_phone_base_3.0/src/main/java/sp/phone/ui/fragment/SettingsFragment.kt").readText()

    private fun bottomSectionBlock(): String {
        val buildSections = settingsSource()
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

    @Test fun bottomGroupContainsAutoThenManualThenAbout() {
        assertEquals(
            listOf("github_auto_check_updates", "github_check_updates", "about"),
            SettingsFragment.BOTTOM_GROUP_KEYS,
        )
        val lastGroup = bottomSectionBlock()
        assertTrue(
            "Bottom section must be untitled",
            Regex("""title\s*=\s*null\b""").containsMatchIn(lastGroup.substringBefore("items")),
        )
        val keyExprs = extractSettingsItems(lastGroup).map { (_, block) ->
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
    }

    @Test fun automaticToggleDefaultsOnAndManualRemainsIndependent() {
        val items = extractSettingsItems(bottomSectionBlock())
        val (autoType, auto) = items.first { (_, block) ->
            block.contains("PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES")
        }
        val (manualType, manual) = items.first { (_, block) ->
            block.contains("PreferenceKey.KEY_GITHUB_CHECK_UPDATES")
        }
        assertEquals("Switch", autoType)
        assertTrue(auto.contains("PreferenceUtils.getData(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true)"))
        assertTrue(auto.contains("title = getString(R.string.github_updater_auto_check)"))
        assertTrue(auto.contains("summary = getString(R.string.github_updater_auto_check_summary)"))
        assertFalse("Update rows have no leading icon", auto.contains("icon"))
        assertEquals("Action", manualType)
        assertTrue(manual.contains("title = getString(R.string.github_updater_check)"))
        assertTrue(manual.contains("GithubUpdateDialog.checkManually(requireActivity())"))
        assertFalse("Update rows have no leading icon", manual.contains("icon"))
        assertFalse(manual.contains("enabled ="))
        assertFalse(manual.contains("openSubFragment"))
        assertFalse(manual.contains("openComposeFragment"))
        assertFalse(manual.contains("summary ="))
    }

    @Test fun exactChineseCopyIsInResources() {
        val nodes = xml("values/github_updater_strings.xml").getElementsByTagName("string")
        val strings = (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent }
        assertEquals("自动检查更新", strings["github_updater_auto_check"])
        assertEquals("每次启动检查一次正式版本", strings["github_updater_auto_check_summary"])
        assertEquals("检查更新", strings["github_updater_check"])
        assertEquals("当前已是最新版本", strings["github_updater_latest"])
        assertNotEquals("Failure cannot claim latest", strings["github_updater_latest"], strings["github_updater_check_failed"])
        assertNotNull(strings["github_updater_check_failed"])
    }


    @Test fun miuixRowsDoNotInjectLeadingUpdateIconsOrReserveTheirSlot() {
        val source = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/ui/miuix/MiuixPreferenceScreen.kt").readText()
        assertFalse(source.contains("updateStartAction"))
        assertFalse(source.contains("ic_update_auto"))
        assertFalse(source.contains("ic_update_check"))
    }
}
