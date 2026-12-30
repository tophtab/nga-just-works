package sp.phone.ui.fragment.dialog

import com.alibaba.fastjson2.JSON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadRowInfo

class VoteDialogHostTest {

    @Test
    fun buildVoteHtmlReturnsFallbackForMissingOrBlankVote() {
        listOf(null, "", "   ").forEach { blank ->
            val row = ThreadRowInfo().apply { tid = 12345; vote = blank }
            assertEquals("本楼没有投票/投注内容", VoteDialogHost.buildVoteHtml(row, "1A1A1A", "FFFFFF"))
        }
    }

    @Test
    fun buildVoteHtmlEscapesScriptBreakoutQuotesAndHtmlMarkup() {
        val payloads = listOf(
            "1~it's a \"quote\" & \\slash~_1~3,0,3~max_select~1",
            "1~</script><script>alert(1)</script>~_1~1,0,1~max_select~1",
            "1~<img src=x onerror=alert(1)><svg onload=alert(2)>~_1~2,0,2~max_select~1",
            "1~line\u2028sep\u2029and\nnewline~_1~1,0,1~max_select~1",
        )
        val scriptCallRegex = Regex("<script>vote\\((\\d+),(\"(?:[^\"\\\\]|\\\\.)*\")\\)</script>")

        payloads.forEach { payload ->
            val row = ThreadRowInfo().apply { tid = 98765; vote = payload }
            val html = VoteDialogHost.buildVoteHtml(row, "1A1A1A", "FFFFFF")

            // Only the external vote.js tag and the single inline vote(...) tag may have </script>.
            assertEquals(2, Regex("</script>", RegexOption.IGNORE_CASE).findAll(html).count())
            assertFalse("Raw <img must not appear in HTML", html.contains("<img", ignoreCase = true))
            assertFalse("Raw <svg must not appear in HTML", html.contains("<svg", ignoreCase = true))
            assertFalse("Raw U+2028 must be escaped", html.contains('\u2028'))
            assertFalse("Raw U+2029 must be escaped", html.contains('\u2029'))

            val match = scriptCallRegex.find(html)
            assertTrue("Expected safe vote(...) script invocation in: $html", match != null)
            assertEquals("98765", match!!.groupValues[1])
            val decoded = JSON.parseObject(match.groupValues[2], String::class.java)
            assertEquals(payload, decoded)
        }
    }

    @Test
    fun buildVoteRequestBodyAcceptsOnlyValidatedVoteAndSettlePayloadsBoundToTid() {
        val validCases = listOf(
            Triple(VoteDialogHost.VoteAction.VOTE, 4242, "1") to
                "__lib=vote&raw=3&lite=js&__act=vote&tid=4242&voteid=1",
            Triple(VoteDialogHost.VoteAction.VOTE, 4242, "1,2,3") to
                "__lib=vote&raw=3&lite=js&__act=vote&tid=4242&voteid=1,2,3",
            Triple(VoteDialogHost.VoteAction.VOTE, 4242, " 1,100,2,50 ") to
                "__lib=vote&raw=3&lite=js&__act=vote&tid=4242&voteid=1,100,2,50",
            Triple(VoteDialogHost.VoteAction.SETTLE, 4242, "2") to
                "__lib=vote&raw=3&lite=js&__act=settle&tid=4242&voteid=2",
            Triple(VoteDialogHost.VoteAction.SETTLE, 4242, "1,3") to
                "__lib=vote&raw=3&lite=js&__act=settle&tid=4242&voteid=1,3",
        )
        validCases.forEach { (input, expected) ->
            assertEquals(expected, VoteDialogHost.buildVoteRequestBody(input.first, input.second, input.third))
        }

        val invalidVoteIds = listOf(
            null,
            "",
            "   ",
            "1&__lib=ucp&__act=set_avatar",
            "__lib=ucp&__act=del&tid=1",
            "1&tid=9999",
            "1,2&__act=settle",
            "1,",
            ",1",
            "1,,2",
            "-1",
            "1,-2",
            "abc",
            "1,2a",
            "1 2",
        )
        invalidVoteIds.forEach { badIds ->
            assertNull("Expected rejection for voteIds=$badIds", VoteDialogHost.buildVoteRequestBody(VoteDialogHost.VoteAction.VOTE, 4242, badIds))
            assertNull("Expected rejection for settle voteIds=$badIds", VoteDialogHost.buildVoteRequestBody(VoteDialogHost.VoteAction.SETTLE, 4242, badIds))
        }

        listOf(0, -1, -999).forEach { badTid ->
            assertNull(VoteDialogHost.buildVoteRequestBody(VoteDialogHost.VoteAction.VOTE, badTid, "1"))
            assertNull(VoteDialogHost.buildVoteRequestBody(VoteDialogHost.VoteAction.SETTLE, badTid, "1"))
        }
    }

    @Test
    fun applyMiuixVoteThemeInjectsStyleIntoBuildVoteHtml() {
        val row = ThreadRowInfo().apply {
            tid = 100
            vote = "1~Option A~_1~5,0,5~max_select~1"
        }
        val raw = VoteDialogHost.buildVoteHtml(row, "E6E6E6", "222224")
        val themed = VoteDialogHost.applyMiuixVoteTheme(raw, "E6E6E6", "222224", dark = true)
        assertTrue(themed.contains("<style id=\"miuix-vote-theme\">"))
        assertTrue(themed.contains("color-scheme:dark"))
        assertTrue(themed.contains("<script>vote(100,"))
    }
}
