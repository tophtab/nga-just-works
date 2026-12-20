package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source-only ownership guard, NOT a Compose frame or pixel test.
 *
 * Comparing the first background/padding occurrences in the file accepted the old bug:
 * the menu Column's background is beige, while the user header owns the primary color.
 * Keep the assertions scoped to the actual Column and header modifier chains instead.
 * Real-frame coverage must render the production header frame, not an empty drawer Box;
 * compiling an androidTest APK alone does not execute or validate that frame.
 */
class ClassicPersistentDrawerInsetsContractTest {
    private val root = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) {
        it.parentFile
    }.first { File(it, "nga_phone_base_3.0/src/main").isDirectory }

    private val source: String
        get() = File(
            root,
            "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer/NavigationDrawerFragment.kt",
        ).readText()

    @Test
    fun persistentTopInsetBelongsToUserHeaderNotMenuColumn() {
        val source = source
        val drawer = functionBody(source, "NavigationDrawerView")
        val columnModifier = modifierBeforeChild(drawer, "Column", "UserHeaderView")

        assertFalse(
            "The beige menu Column must not consume the persistent status-bar inset",
            Regex("\\b(statusBarsPadding|windowInsetsPadding|safeDrawingPadding)\\s*\\(")
                .containsMatchIn(columnModifier),
        )
        assertTrue(
            "The actual drawer must forward its layout mode to the primary user header",
            Regex("UserHeaderView\\(\\s*isPersistent\\s*=\\s*isPersistent\\s*,?\\s*\\)")
                .containsMatchIn(drawer),
        )
        assertEquals(
            "There must be one explicit classic top-inset owner, not sheet plus Column plus header",
            1,
            Regex("\\.statusBarsPadding\\(\\)").findAll(source).count(),
        )
    }

    @Test
    fun primaryHeaderPaintsInsetOutsideItsUnshrunk160DpContent() {
        val source = source
        val header = functionBody(source, "UserHeaderView")
        assertTrue(
            "The account header must render the same production frame measured by androidTest",
            Regex("ClassicUserHeaderFrame\\(\\s*isPersistent\\s*=\\s*isPersistent\\s*\\)\\s*\\{")
                .containsMatchIn(header),
        )
        val frame = functionBody(source, "ClassicUserHeaderFrame")
        val headerModifier = modifierBeforeChild(frame, "Box", "content")
            .replace(Regex("\\s+"), "")
        val primaryBackground = headerModifier.indexOf(".background(MaterialTheme.colorScheme.primary)")
        val conditionalInset = headerModifier.indexOf(
            ".then(if(isPersistent)Modifier.statusBarsPadding()elseModifier)",
        )
        val contentHeight = headerModifier.indexOf(".height(160.dp)")

        assertTrue("The actual user header must own the primary background", primaryBackground >= 0)
        assertTrue(
            "Only the persistent primary header may own the top inset; do not pad the menu Column",
            conditionalInset >= 0,
        )
        assertTrue(
            "Primary background must wrap the inset, with 160dp measured INSIDE the padding; " +
                "height before padding would shrink the avatar/content area",
            primaryBackground < conditionalInset && conditionalInset < contentHeight,
        )
        assertTrue(
            "Animated account/avatar content must retain its existing 160dp area",
            Regex(
                "AnimatedContent\\(\\s*targetState\\s*=\\s*activeIndex\\s*,\\s*" +
                    "modifier\\s*=\\s*Modifier\\s*\\.fillMaxWidth\\(\\)\\s*" +
                    "\\.height\\(160\\.dp\\)\\s*,?\\s*\\)\\s*\\{",
            ).containsMatchIn(header),
        )
    }

    @Test
    fun persistentSheetExcludesOnlyStatusBarWhileModalKeepsMaterialDefaults() {
        val source = source
        val drawer = functionBody(source, "NavigationDrawerView")
        assertTrue(
            "Persistent sheet must start at the window top; phone/narrow modal keeps Material3 defaults",
            Regex(
                "windowInsets\\s*=\\s*if \\(isPersistent\\)\\s*\\{\\s*" +
                    "DrawerDefaults\\.windowInsets\\.exclude\\(WindowInsets\\.statusBars\\)\\s*" +
                    "\\}\\s*else\\s*\\{\\s*DrawerDefaults\\.windowInsets\\s*\\}",
            ).containsMatchIn(drawer),
        )
        assertTrue(
            "Other header callers must keep the phone/modal behavior by default",
            Regex("fun\\s+UserHeaderView\\(\\s*isPersistent\\s*:\\s*Boolean\\s*=\\s*false\\s*\\)")
                .containsMatchIn(source),
        )
    }

    private fun modifierBeforeChild(body: String, owner: String, child: String): String =
        Regex(
            "\\b${Regex.escape(owner)}\\(\\s*modifier\\s*=\\s*(Modifier.*?)" +
                "\\)\\s*\\{\\s*${Regex.escape(child)}\\(",
            RegexOption.DOT_MATCHES_ALL,
        ).find(body)?.groupValues?.get(1)
            ?: throw AssertionError("Cannot locate the production $owner modifier before $child")

    private fun functionBody(source: String, name: String): String {
        val declaration = Regex("\\bfun\\s+${Regex.escape(name)}\\s*\\(").find(source)
            ?: throw AssertionError("Cannot locate production function $name")
        val start = source.indexOf('{', declaration.range.last + 1)
        if (start < 0) throw AssertionError("Cannot locate the body of $name")
        var depth = 0
        for (index in start until source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(start + 1, index)
                }
            }
        }
        throw AssertionError("Unclosed production function $name")
    }
}
