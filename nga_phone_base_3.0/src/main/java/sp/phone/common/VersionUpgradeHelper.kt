package sp.phone.common

import android.content.SharedPreferences
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.NgaImageHost

/**
 * @author yangyihang
 */
object VersionUpgradeHelper {

    @JvmStatic
    fun upgrade() {
        upgradeBookmarkBoards()
        upgradeSettings()
    }

    private fun upgradeBookmarkBoards() {
        val sp = ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE)
        if (sp.contains(PreferenceKey.BOOKMARK_BOARD)) {
            val data = sp.getString(PreferenceKey.BOOKMARK_BOARD, "") ?: ""
            sp.edit().remove(PreferenceKey.BOOKMARK_BOARD).apply()
            PreferenceUtils.putData(PreferenceKey.BOOKMARK_BOARD, data)
        }
    }

    private fun upgradeSettings() {
        val sp = PreferenceUtils.getDefaultPreferences()
        upgradeImageDomainMode(sp)

        val editor = sp.edit()
        if (sp.contains(PreferenceKey.DOWNLOAD_AVATAR_NO_WIFI)) {
            val value = sp.getBoolean(PreferenceKey.DOWNLOAD_AVATAR_NO_WIFI, true)
            val newValue = if (value) "0" else "2"
            editor.putString(
                ContextUtils.getString(gov.anzong.androidnga.common.R.string.pref_load_avatar_strategy),
                newValue,
            )
                .remove(PreferenceKey.DOWNLOAD_AVATAR_NO_WIFI)
                .apply()
        }

        if (sp.contains(PreferenceKey.DOWNLOAD_IMG_NO_WIFI)) {
            val value = sp.getBoolean(PreferenceKey.DOWNLOAD_IMG_NO_WIFI, true)
            val newValue = if (value) "0" else "2"
            editor.putString(
                ContextUtils.getString(gov.anzong.androidnga.common.R.string.pref_load_pic_strategy),
                newValue,
            )
                .remove(PreferenceKey.DOWNLOAD_IMG_NO_WIFI)
                .apply()
        }
    }

    private fun upgradeImageDomainMode(preferences: SharedPreferences) {
        val migrationMarker = preferences.all[PreferenceKey.KEY_IMAGE_DOMAIN_MODE_MIGRATED]
        val migrationComplete = migrationMarker == true
        if (migrationComplete) {
            return
        }

        val stored = preferences.all[PreferenceKey.KEY_IMAGE_DOMAIN]
        val storedValue = when (stored) {
            null -> null
            is String -> stored
            else -> ""
        }

        val migratedValue = migrateImageDomainModeValue(storedValue, false)
        val editor = preferences.edit()
        if (migratedValue != null) {
            editor.putString(PreferenceKey.KEY_IMAGE_DOMAIN, migratedValue)
        }
        editor.putBoolean(PreferenceKey.KEY_IMAGE_DOMAIN_MODE_MIGRATED, true).apply()
        NgaImageHost.invalidate()
    }

    /** 不依赖 Android 的旧编号迁移表，供 JVM 契约测试覆盖首次与重复执行。 */
    @JvmStatic
    fun migrateImageDomainModeValue(storedValue: String?, migrationComplete: Boolean): String? {
        if (migrationComplete || storedValue == null) {
            return storedValue
        }
        return when (storedValue) {
            "0" -> "0"
            "1" -> "2"
            "2" -> "3"
            else -> "0"
        }
    }
}
