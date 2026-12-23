package gov.anzong.androidnga.ui.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutModelsTest {

    @Test
    fun buildAboutSections_wiresActionsAndHasUniqueIds() {
        var changelogShown = 0
        var debugOpened = 0
        val urls = mutableListOf<String>()
        val licenses = mutableListOf<String>()

        val sections = buildAboutSections(
            appName = "NGA Just Works",
            versionName = "6.5.1",
            actions = AboutActions(
                onShowChangelog = { changelogShown++ },
                onOpenUrl = urls::add,
                onOpenLicense = licenses::add,
                onOpenDebug = { debugOpened++ },
            ),
        )

        val items = sections.flatMap { it.items }
        assertEquals(items.size, items.map { it.id }.toSet().size)
        assertTrue(items.none { it.title.contains("检测更新") || it.title.contains("检查更新") })

        val byId = items.associateBy { it.id }
        byId.getValue("app_name").onClick!!.invoke()
        byId.getValue("version").onClick!!.invoke()
        byId.getValue("license").onClick!!.invoke()
        byId.getValue("source").onClick!!.invoke()
        byId.getValue("issues").onClick!!.invoke()
        byId.getValue("original_authors").onLongClick!!.invoke()

        assertEquals(1, changelogShown)
        assertEquals(1, debugOpened)
        assertEquals(listOf(AboutLinks.LICENSE_ASSET_URL), licenses)
        assertEquals(listOf(AboutLinks.RELEASES_URL, AboutLinks.PROJECT_URL, AboutLinks.ISSUES_URL), urls)
    }
}
