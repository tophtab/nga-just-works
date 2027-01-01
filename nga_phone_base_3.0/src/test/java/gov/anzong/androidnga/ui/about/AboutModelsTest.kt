package gov.anzong.androidnga.ui.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutModelsTest {

    @Test
    fun logoCountsOnlyConsecutiveTapsAndStartsFreshAfterUnlock() {
        var now = 0L
        var opened = 0
        val tap = aboutLogoTapHandler({ now }) { opened++ }
        fun fourTaps() = repeat(4) {
            assertEquals(it + 1, tap())
            now += 600
        }
        fourTaps()
        now++ // 601 ms since the last tap: start a new sequence.
        fourTaps()
        assertEquals(0, opened)
        assertEquals(0, tap())
        assertEquals(1, opened)
        fourTaps()
        assertEquals(1, opened)
        assertEquals(0, tap())
        assertEquals(2, opened)
    }

    @Test
    fun buildAboutSections_wiresActionsAndHasUniqueIds() {
        var logoTaps = 0
        var rowTaps = 0
        var debugOpened = 0
        val urls = mutableListOf<String>()
        val licenses = mutableListOf<String>()

        val sections = buildAboutSections(
            appName = "NGA Just Works",
            versionName = "6.5.1",
            actions = AboutActions(
                onLogoTap = { logoTaps++ },
                onAppRowTap = { rowTaps++ },
                onOpenUrl = urls::add,
                onOpenLicense = licenses::add,
                onOpenDebug = { debugOpened++ },
            ),
        )

        val items = sections.flatMap { it.items }
        assertEquals(items.size, items.map { it.id }.toSet().size)
        assertTrue(items.none { it.title.contains("检测更新") || it.title.contains("检查更新") })

        val byId = items.associateBy { it.id }
        assertEquals("app_name", items.single { it.onLogoTap != null }.id)
        byId.getValue("app_name").onLogoTap!!.invoke()
        assertEquals(1, logoTaps)
        assertEquals(0, rowTaps)
        byId.getValue("app_name").onClick!!.invoke()
        byId.getValue("version").onClick!!.invoke()
        byId.getValue("license").onClick!!.invoke()
        byId.getValue("source").onClick!!.invoke()
        byId.getValue("issues").onClick!!.invoke()
        byId.getValue("original_authors").onLongClick!!.invoke()

        assertEquals(1, rowTaps)
        assertEquals(1, debugOpened)
        assertEquals(listOf(AboutLinks.LICENSE_ASSET_URL), licenses)
        assertEquals(listOf(AboutLinks.RELEASES_URL, AboutLinks.PROJECT_URL, AboutLinks.ISSUES_URL), urls)
    }
}
