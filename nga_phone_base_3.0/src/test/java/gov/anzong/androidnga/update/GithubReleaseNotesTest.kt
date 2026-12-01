package gov.anzong.androidnga.update

import org.junit.Assert.*
import org.junit.Test

class GithubReleaseNotesTest {
    @Test fun nativeHeadingsAndBulletsDoNotExposeTheirMarkdownPrefix() {
        val lines = GithubReleaseNotes.parse("## 新增\n\n- 第一项\n* 第二项\n+ 第三项")
        assertEquals(listOf("新增", "", "第一项", "第二项", "第三项"), lines.map { it.text })
        assertEquals(GithubReleaseNoteKind.HEADING, lines[0].kind)
        assertEquals(GithubReleaseNoteKind.TEXT, lines[1].kind)
        assertTrue(lines.drop(2).all { it.kind == GithubReleaseNoteKind.BULLET })
    }

    @Test fun headingsDoNotDestroyIssueNumbersOrOrdinaryText() {
        val input = "# Release #42\n普通内容 C#\nnot-a-list\n#123\n## 修复 ##"
        val lines = GithubReleaseNotes.parse(input)
        assertEquals(listOf("Release #42", "普通内容 C#", "not-a-list", "#123", "修复"), lines.map { it.text })
        assertEquals(listOf(GithubReleaseNoteKind.HEADING, GithubReleaseNoteKind.TEXT,
            GithubReleaseNoteKind.TEXT, GithubReleaseNoteKind.TEXT, GithubReleaseNoteKind.HEADING), lines.map { it.kind })
    }

    @Test fun fencedCodeIsLiteralAndNeverFormattedAsATitleOrList() {
        val lines = GithubReleaseNotes.parse("```text\n## literal heading\n- literal bullet\n```\n## actual heading")
        assertEquals("## literal heading", lines[1].text)
        assertEquals("- literal bullet", lines[2].text)
        assertTrue(lines.take(4).all { it.kind == GithubReleaseNoteKind.TEXT })
        assertEquals(GithubReleaseNoteKind.HEADING, lines.last().kind)
    }

    @Test fun untrustedHtmlAndLinksRemainLiteralInertText() {
        val input = "<img src=x onerror=alert(1)>\n[download](javascript:alert(1))\n[link](https://evil.example/)"
        val lines = GithubReleaseNotes.parse(input)
        assertEquals(input, lines.joinToString("\n") { it.text })
        assertTrue(lines.all { it.kind == GithubReleaseNoteKind.TEXT })
    }

    @Test fun unicodeBlankLinesAndCrLfArePreservedWithoutTruncatingContent() {
        val lines = GithubReleaseNotes.parse("## 修复😀\r\n\r\n- 内容😀\r\n")
        assertEquals(listOf("修复😀", "", "内容😀", ""), lines.map { it.text })
        assertEquals(listOf(""), GithubReleaseNotes.parse("").map { it.text })
    }
}
