package gov.anzong.androidnga.common.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NgaImageHostTest {

    @Test
    fun pageValuesAreNotCachedAndValidServerFormsNormalize() {
        NgaImageHost.invalidate()
        assertEquals("https://page-a.example/attachments", NgaImageHost.attachmentsPrefix("page-a.example"))
        assertEquals("https://page-b.example/attachments", NgaImageHost.attachmentsPrefix("page-b.example/attachments/"))

        val valid = listOf(
            "img.nga.cn" to "https://img.nga.cn/attachments",
            "img.nga.cn/" to "https://img.nga.cn/attachments",
            "img.nga.cn/attachments" to "https://img.nga.cn/attachments",
            "https://img.nga.cn" to "https://img.nga.cn/attachments",
            "https://img.nga.cn/attachments/" to "https://img.nga.cn/attachments",
            "//img.nga.cn/attachments" to "https://img.nga.cn/attachments",
            "http://img9.nga.cn" to "http://img9.nga.cn/attachments",
        )
        for ((input, expected) in valid) {
            assertEquals(input, expected, NgaImageHost.sanitizeServerAttachmentBaseView(input))
        }

        val invalid = listOf(
            null, "", "   ", "ftp://img.nga.cn", "https://user@img.nga.cn/attachments",
            "https://img.nga.cn/other", "https://img.nga.cn/attachments?x=1", "https://img.nga.cn/attachments#x",
            "https://空格 域名", "null", "null:8080", "https://undefined/attachments", "https://undefined:443/attachments",
        )
        for (input in invalid) {
            assertNull(input, NgaImageHost.sanitizeServerAttachmentBaseView(input))
        }
    }

    @Test
    fun resolvesAutoAndManualModesAndRejectsRetiredHosts() {
        assertEquals(NgaImageHost.DEFAULT_ATTACHMENTS_PREFIX, NgaImageHost.resolveAttachmentsPrefix(NgaImageHost.MODE_AUTO, null, null))
        assertEquals(NgaImageHost.DEFAULT_ATTACHMENTS_PREFIX, NgaImageHost.resolveAttachmentsPrefix(NgaImageHost.MODE_AUTO, null, "https://img.nga.cn/other"))
        assertEquals("https://server.example/attachments", NgaImageHost.resolveAttachmentsPrefix(NgaImageHost.MODE_AUTO, null, "server.example"))
        assertEquals("https://server.example/attachments", NgaImageHost.resolveAttachmentsPrefix(99, null, "server.example"))

        for (retired in listOf("img.nga.178.com", "http://img7.nga.178.com/", "https://IMG2.NGACN.CC/attachments/", "//img9.ngacn.cc/attachments")) {
            assertEquals(retired, NgaImageHost.DEFAULT_ATTACHMENTS_PREFIX, NgaImageHost.resolveAttachmentsPrefix(NgaImageHost.MODE_AUTO, null, retired))
        }

        val server = "https://server.example/attachments"
        assertEquals(NgaImageHost.DEFAULT_ATTACHMENTS_PREFIX, NgaImageHost.resolveAttachmentsPrefix(NgaImageHost.MODE_DEFAULT, null, server))
        assertEquals("http://img9.nga.cn/attachments", NgaImageHost.resolveAttachmentsPrefix(NgaImageHost.MODE_IMG9, null, server))
        assertEquals("https://custom.example/attachments", NgaImageHost.resolveAttachmentsPrefix(NgaImageHost.MODE_CUSTOM, "custom.example", server))
        assertEquals(NgaImageHost.DEFAULT_ATTACHMENTS_PREFIX, NgaImageHost.resolveAttachmentsPrefix(NgaImageHost.MODE_CUSTOM, "", server))
    }

    @Test
    fun sanitizesBaseUrlInputAndNormalizesLegacyHosts() {
        assertEquals("https://img.nga.cn", NgaImageHost.sanitizeBaseUrlInput("  img.nga.cn/attachments  "))
        assertEquals("https://img.nga.cn", NgaImageHost.sanitizeBaseUrlInput("img.nga.cn?a=1"))
        assertEquals("https://img.nga.cn", NgaImageHost.sanitizeBaseUrlInput("img.nga.cn#x"))
        assertEquals("https://img.nga.cn:8080", NgaImageHost.sanitizeBaseUrlInput("img.nga.cn:8080"))
        for (bad in listOf(null, "", "   ", "乱码//", "//", "ftp://img.nga.cn", "https://", "http://空格 域名", "null:8080", "https://undefined:443")) {
            assertNull(bad, NgaImageHost.sanitizeBaseUrlInput(bad))
        }

        val mixed = "<img src='http://img6.nga.178.com/attachments/a.jpg.thumb.jpg?x=1'>" +
            "<img src='https://img4.nga.178.com/ngabbs/post/smile/ac0.png'>"
        assertEquals(
            "<img src='https://page.example/attachments/a.jpg.thumb.jpg?x=1'><img src='https://img4.nga.cn/ngabbs/post/smile/ac0.png'>",
            NgaImageHost.normalizeLegacyHosts(mixed, "https://page.example/attachments"),
        )

        NgaImageHost.invalidate()
        assertEquals("https://img.nga.cn/ngabbs/other/x.png", NgaImageHost.normalizeLegacyHosts("http://img.ngacn.cc/ngabbs/other/x.png"))
        val forum = "<a href='https://nga.178.com/read.php?tid=1'>x</a><a href='https://bbs.ngacn.cc/thread.php?fid=7'>y</a><a href='https://bbs.nga.cn/read.php?tid=2'>z</a>"
        assertEquals(forum, NgaImageHost.normalizeLegacyHosts(forum))
        assertEquals(
            "<img src='https://img.nga.cn/attachments/a.jpg'><img src='https://img.nga.cn/attachments/b.jpg'><img src='https://img4.nga.cn/ngabbs/post/smile/ac0.png'>",
            NgaImageHost.normalizeLegacyHosts(
                "<img src='http://img.nga.178.com/attachments/a.jpg'><img src='http://img6.nga.178.com/attachments/b.jpg'><img src='https://img4.nga.178.com/ngabbs/post/smile/ac0.png'>",
            ),
        )
    }
}
