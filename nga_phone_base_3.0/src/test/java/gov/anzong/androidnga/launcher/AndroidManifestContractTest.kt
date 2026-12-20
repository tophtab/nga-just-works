package gov.anzong.androidnga.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AndroidManifestContractTest {

    private val appRoot: File = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main/AndroidManifest.xml").isFile }
        .resolve("nga_phone_base_3.0")

    private fun parseManifest(): Element = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
    }.newDocumentBuilder()
        .parse(appRoot.resolve("src/main/AndroidManifest.xml"))
        .getElementsByTagName("application")
        .item(0) as Element

    private fun Element.androidAttr(name: String): String =
        getAttributeNS("http://schemas.android.com/apk/res/android", name)

    private fun Element.children(tag: String): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName == tag }

    @Test
    fun launcherActivitiesAndAliasesRemainConsistent() {
        val app = parseManifest()
        val activities = app.children("activity").associateBy { it.androidAttr("name") }
        val aliases = app.children("activity-alias").associateBy { it.androidAttr("name") }

        listOf(".activity.MainActivity", ".activity.MiuixMainActivity").forEach { name ->
            val act = requireNotNull(activities[name]) { "Missing $name" }
            assertEquals("true", act.androidAttr("enabled"))
            assertEquals("true", act.androidAttr("exported"))
            assertEquals(0, act.getElementsByTagName("intent-filter").length)
        }

        val classic = requireNotNull(aliases[".launcher.ClassicLauncher"])
        val miuix = requireNotNull(aliases[".launcher.MiuixLauncher"])
        assertEquals(".activity.MainActivity", classic.androidAttr("targetActivity"))
        assertEquals(".activity.MiuixMainActivity", miuix.androidAttr("targetActivity"))
        assertEquals("true", classic.androidAttr("enabled"))
        assertEquals("false", miuix.androidAttr("enabled"))
        listOf(classic, miuix).forEach { alias ->
            assertEquals("true", alias.androidAttr("exported"))
            assertTrue("activity-alias must not declare theme", alias.androidAttr("theme").isEmpty())
            assertEquals(1, alias.getElementsByTagName("intent-filter").length)
        }
    }

    @Test
    fun articleListDeclaresBrowsableCustomSchemeFilter() {
        val app = parseManifest()
        val article = app.children("activity").single { it.androidAttr("name") == ".activity.ArticleListActivity" }
        val hasCustomScheme = article.children("intent-filter").any { filter ->
            filter.children("data").any { it.androidAttr("scheme").startsWith("nga") } &&
                filter.children("category").any { it.androidAttr("name") == "android.intent.category.BROWSABLE" }
        }
        assertTrue("ArticleListActivity must keep a browsable custom scheme intent-filter", hasCustomScheme)
    }
}
