package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.assertEquals
import org.junit.Test

class MiuixSignatureHtmlTest {
    private val decodedFragment = "<img src='signature.png'><a href='https://example.invalid'>签名</a><script>keep()</script>"

    @Test
    fun classicHtmlRemainsByteForByteEquivalent() {
        val expected = "<HTML> <HEAD><META   http-equiv=Content-Type   content= \"text/html;   charset=utf-8 \">" +
            "<body bgcolor= '#112233'><font color='#aabbcc' size='2'>" +
            "<div style=\"border: 3px solid rgb(204, 204, 204);padding: 2px; \">" +
            decodedFragment + "</div></font></body>" +
            "<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>"
        assertEquals(expected, MiuixSignatureHtml.wrap(decodedFragment, "aabbcc", "112233", false, null))
    }

    @Test
    fun classicNullJavaStringOperandsKeepLegacyConcatenationSemantics() {
        // Reflection calls the same Java-facing static seam as ProfileActivity, including nulls.
        val wrap = MiuixSignatureHtml::class.java.getDeclaredMethod(
            "wrap", String::class.java, String::class.java, String::class.java,
            java.lang.Boolean.TYPE, String::class.java,
        )
        assertEquals(
            "<HTML> <HEAD><META   http-equiv=Content-Type   content= \"text/html;   charset=utf-8 \">" +
                "<body bgcolor= '#null'><font color='#null' size='2'>" +
                "<div style=\"border: 3px solid rgb(204, 204, 204);padding: 2px; \">" +
                "null</div></font></body>" +
                "<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>",
            wrap.invoke(null, null, null, null, false, null),
        )
    }

    @Test
    fun classicIgnoresMiuixThemeBorderEvenWhenItIsProvided() {
        assertEquals(
            MiuixSignatureHtml.wrap(decodedFragment, "aabbcc", "112233", false, null),
            MiuixSignatureHtml.wrap(decodedFragment, "aabbcc", "112233", false, "fefefe"),
        )
    }

    @Test
    fun miuixHtmlRoundsOnlyTheSignatureContainerAndKeepsDecodedContent() {
        val html = MiuixSignatureHtml.wrap(decodedFragment, "aabbcc", "112233", true, "445566")
        assertEquals(
            "<HTML> <HEAD><META   http-equiv=Content-Type   content= \"text/html;   charset=utf-8 \">" +
                "<body bgcolor= '#112233'><font color='#aabbcc' size='2'>" +
                "<div style=\"border: 1px solid #445566; border-radius: 12px; padding: 8px;\">" +
                decodedFragment + "</div></font></body>" +
                "<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>",
            html,
        )
    }
}
