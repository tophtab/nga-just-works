package gov.anzong.androidnga.update

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import gov.anzong.androidnga.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GithubUpdateCopyTest {
    @Test
    fun chinesePreferredOverEnglishUsesChineseTitleAndActions() {
        assertCopy("zh-CN,en-US", "发现新版本 v7.1.0", "取消", "更新")
    }

    @Test
    fun englishUsesEnglishTitleAndActions() {
        assertCopy("en-US", "New version v7.1.0 available", "Cancel", "Update")
    }

    private fun assertCopy(languages: String, title: String, cancel: String, update: String) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configuration = Configuration(app.resources.configuration)
        configuration.setLocales(LocaleList.forLanguageTags(languages))
        val localized = app.createConfigurationContext(configuration)
        assertEquals(title, localized.getString(R.string.github_updater_title, "v7.1.0"))
        assertEquals(cancel, localized.getString(R.string.github_updater_cancel))
        assertEquals(update, localized.getString(R.string.github_updater_update))
    }
}
