package gov.anzong.androidnga.update

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Live main-repository request and manual-check flow under the installed application UID. */
@RunWith(AndroidJUnit4::class)
class GithubLatestReleaseDeviceTest {
    @Test fun installedAppCanManuallyCheckTheOriginalLatestVersionedApk() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertEquals("com.github.tophtab.ngajustworks", context.packageName)
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        val completed = CountDownLatch(1)
        val response = AtomicReference<GithubRelease?>()
        val loader = GithubReleaseLoader { callback ->
            GithubReleaseRepository().load { release ->
                response.set(release)
                callback(release)
                completed.countDown()
            }
        }
        val controller = GithubUpdateController(
            installed,
            loader,
            object : GithubSkippedTagStore {
                override fun read(): String? = null
                override fun write(tag: String): Boolean = error("A live check must not change skip preferences")
            },
            GithubShownTags(),
            { task -> instrumentation.runOnMainSync(task) },
            {},
        )
        try {
            controller.requestManually()
            assertTrue("Installed app UID must complete the GitHub request", completed.await(20, TimeUnit.SECONDS))
            val release = requireNotNull(response.get()) { "Live latest-release request or asset parsing failed" }
            assertTrue(release.apkUrl.startsWith("${GithubRelease.MAIN_REPOSITORY}/releases/download/"))
            assertTrue(release.apkUrl.endsWith(".apk"))
            val suffix = installed.indexOf("-debug.")
            assertTrue("Installed preview must contain a stable version prefix", suffix > 0)
            val base = installed.substring(0, suffix)
            val latestStable = requireNotNull(GithubStableVersion.parse(release.version.tag))
            val localStable = requireNotNull(GithubStableVersion.parse(base))
            if (latestStable > localStable) {
                assertEquals(latestStable.tag, controller.pending?.version?.tag)
            } else {
                assertEquals(GithubUpdateFeedback.LATEST, controller.takeFeedback())
            }
        } finally {
            controller.close()
        }
    }
}
