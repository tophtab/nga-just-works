package gov.anzong.androidnga.update

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GithubUpdateIntentTest {
    @Test fun verifiedApkIsOpenedByAndroidsImplicitDefaultInstallerRoute() {
        val uri = Uri.parse("content://com.github.tophtab.ngajustworks/github_updates/update.apk")
        val intent = packageInstallIntent(uri)

        assertNull("Android must resolve the user's default APK installer", intent.component)
        assertNull(intent.`package`)
        assertNull(intent.selector)
        assertEquals(uri, intent.data)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals(Intent.CATEGORY_DEFAULT, intent.categories?.single())
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
    }
}
