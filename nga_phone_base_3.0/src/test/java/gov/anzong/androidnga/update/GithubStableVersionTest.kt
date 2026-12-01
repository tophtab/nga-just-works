package gov.anzong.androidnga.update

import org.junit.Assert.*
import org.junit.Test

class GithubStableVersionTest {
    @Test fun comparesNumericComponentsInsteadOfLexicographicText() {
        assertTrue(version("6.10.0") > version("6.9.99"))
        assertTrue(version("10.0.0") > version("9.99.99"))
        assertTrue(version("6.3.9") > version("6.3.8"))
        assertEquals(0, version("6.3.8").compareTo(version("6.3.8")))
        assertTrue(version("6.3.7") < version("6.3.8"))
    }
    @Test fun zeroIsValidAndNumericComponentsDoNotOverflow() {
        assertEquals("0.0.0", version("0.0.0").tag)
        assertTrue(version("999999999999999999999999999999.0.0") > version("999999999999999999999999999998.99.99"))
        assertEquals("6.3.8", version("6.3.8").tag)
    }
    @Test fun rejectsNonStableMalformedAndNormalizedTags() {
        listOf("", "v6.3.8", "V6.3.8", "6.3", "6.3.8.0", "6.3.8-beta.1", "6.3.8-debug.11", "6.3.8+build", "06.3.8", "6.03.8", "6.3.08", " 6.3.8", "6.3.8\n", "+6.3.8", "-1.0.0", "６.３.８", "6/3/8", "1".repeat(129) + ".0.0").forEach {
            assertNull("Unexpected valid stable version: $it", GithubStableVersion.parse(it))
        }
        assertNull(GithubStableVersion.parse(null))
    }
    private fun version(tag: String) = requireNotNull(GithubStableVersion.parse(tag))
}
