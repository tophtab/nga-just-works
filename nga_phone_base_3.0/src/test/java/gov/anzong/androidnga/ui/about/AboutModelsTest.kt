package gov.anzong.androidnga.ui.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutModelsTest {

    @Test
    fun buildAboutSections_buildsExpectedCardsAndWiresAllCallbacks() {
        var changelogShown = 0
        var debugOpened = 0
        val openedUrls = mutableListOf<String>()
        val openedLicenses = mutableListOf<String>()

        val sections = buildAboutSections(
            appName = "NGA Just Works",
            versionName = "6.5.1",
            actions = AboutActions(
                onShowChangelog = { changelogShown++ },
                onOpenUrl = { openedUrls.add(it) },
                onOpenLicense = { openedLicenses.add(it) },
                onOpenDebug = { debugOpened++ },
            ),
            appIconRes = 101,
            aboutIconRes = 102,
            licenseIconRes = 103,
            githubIconRes = 104,
            codeIconRes = 105,
            artIconRes = 106,
        )

        assertEquals(listOf("app", "develop"), sections.map { it.id })
        assertNull(sections[0].title)
        assertEquals("项目与开发", sections[1].title)

        val appItems = sections[0].items.associateBy { it.id }
        assertEquals(listOf("app_name", "version", "disclaimer", "license"), sections[0].items.map { it.id })
        assertEquals("NGA Just Works", appItems.getValue("app_name").title)
        assertTrue(appItems.getValue("app_name").isAppIcon)
        assertEquals(101, appItems.getValue("app_name").iconRes)
        appItems.getValue("app_name").onClick!!.invoke()
        assertEquals(1, changelogShown)

        assertEquals("版本", appItems.getValue("version").title)
        assertEquals("6.5.1", appItems.getValue("version").subtitle)
        assertFalse(appItems.getValue("version").isAppIcon)
        appItems.getValue("version").onClick!!.invoke()

        assertNull(appItems.getValue("disclaimer").onClick)
        assertNull(appItems.getValue("disclaimer").onLongClick)

        appItems.getValue("license").onClick!!.invoke()
        assertEquals(listOf(AboutLinks.LICENSE_ASSET_URL), openedLicenses)

        val devItems = sections[1].items.associateBy { it.id }
        assertEquals(listOf("source", "original_authors", "original_art", "issues"), sections[1].items.map { it.id })
        devItems.getValue("source").onClick!!.invoke()
        devItems.getValue("issues").onClick!!.invoke()
        assertEquals(
            listOf(AboutLinks.RELEASES_URL, AboutLinks.PROJECT_URL, AboutLinks.ISSUES_URL),
            openedUrls,
        )

        assertNull(devItems.getValue("original_authors").onClick)
        assertNotNull(devItems.getValue("original_authors").onLongClick)
        devItems.getValue("original_authors").onLongClick!!.invoke()
        assertEquals(1, debugOpened)

        assertNull(devItems.getValue("original_art").onClick)
        assertNull(devItems.getValue("original_art").onLongClick)
    }

    @Test
    fun buildAboutSections_hasUniqueIdsAndNoLegacyUpdateItem() {
        val sections = buildAboutSections(
            appName = "NGA Just Works",
            versionName = "6.5.1",
            actions = AboutActions({}, {}, {}, {}),
        )
        val allItems = sections.flatMap { it.items }
        assertEquals(allItems.size, allItems.map { it.id }.toSet().size)
        assertTrue(allItems.none { it.title.contains("检测更新") || it.title.contains("检查更新") })
    }
}
