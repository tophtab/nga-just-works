package gov.anzong.androidnga.appearance.stats

import android.app.Application
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StatisticsInstallTest {
    @Test fun debugBuildNeverRegistersTheProductionReporter() {
        AppearanceStatisticsReporter.install(object : Application() {
            override fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
                fail("Debug registered a production statistics listener")
            }
        })
    }
}
