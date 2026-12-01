package gov.anzong.androidnga.update

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

/** Resource and Android wiring contracts; does not claim device/rendering coverage. */
class GithubUpdateSettingsContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }

    private fun xml(path: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File(root, "nga_phone_base_3.0/src/main/res/$path"))
    private fun children(parent: Element) = (0 until parent.childNodes.length)
        .mapNotNull { parent.childNodes.item(it) as? Element }
    private fun findKey(document: org.w3c.dom.Document, key: String) =
        (0 until document.getElementsByTagName("*").length)
            .map { document.getElementsByTagName("*").item(it) as Element }
            .firstOrNull { it.getAttribute("android:key") == key }

    @Test fun bottomGroupContainsAutoThenManualWithNoFollowingSettings() {
        val document = xml("xml/settings.xml")
        val topLevel = children(document.documentElement)
        val lastGroup = topLevel.last()
        assertEquals("PreferenceCategory", lastGroup.tagName)
        assertFalse(lastGroup.hasAttribute("android:title"))
        assertEquals(listOf("github_auto_check_updates", "github_check_updates"),
            children(lastGroup).map { it.getAttribute("android:key") })

    }

    @Test fun automaticToggleDefaultsOnAndManualRemainsIndependent() {
        val auto = requireNotNull(findKey(xml("xml/settings.xml"), "github_auto_check_updates"))
        val manual = requireNotNull(findKey(xml("xml/settings.xml"), "github_check_updates"))
        assertEquals("SwitchPreference", auto.tagName)
        assertEquals("true", auto.getAttribute("android:defaultValue"))
        assertEquals("@string/github_updater_auto_check", auto.getAttribute("android:title"))
        assertEquals("@string/github_updater_auto_check_summary", auto.getAttribute("android:summary"))
        assertFalse("Update rows have no leading icon", auto.hasAttribute("android:icon"))
        assertEquals("Preference", manual.tagName)
        assertEquals("@string/github_updater_check", manual.getAttribute("android:title"))
        assertFalse("Update rows have no leading icon", manual.hasAttribute("android:icon"))
        assertFalse(manual.hasAttribute("android:dependency"))
        assertFalse(manual.hasAttribute("android:fragment"))
        assertFalse(manual.hasAttribute("android:summary"))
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
