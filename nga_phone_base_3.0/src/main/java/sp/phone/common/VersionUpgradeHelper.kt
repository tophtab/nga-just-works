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

    fun upgrade() {
        upgradeSettings()
    }

    private fun upgradeSettings() {
        val sp = PreferenceUtils.getDefaultPreferences()
        upgradeImageDomainMode(sp)

        val hasAvatarLegacy = sp.contains(PreferenceKey.DOWNLOAD_AVATAR_NO_WIFI)
        val hasImgLegacy = sp.contains(PreferenceKey.DOWNLOAD_IMG_NO_WIFI)
        if (!hasAvatarLegacy && !hasImgLegacy) {
            return
        }
        val editor = sp.edit()
        if (hasAvatarLegacy) {
            val value = sp.getBoolean(PreferenceKey.DOWNLOAD_AVATAR_NO_WIFI, true)
            val newValue = if (value) "0" else "2"
            editor.putString(
                ContextUtils.getString(gov.anzong.androidnga.common.R.string.pref_load_avatar_strategy),
                newValue,
            ).remove(PreferenceKey.DOWNLOAD_AVATAR_NO_WIFI)
        }

        if (hasImgLegacy) {
            val value = sp.getBoolean(PreferenceKey.DOWNLOAD_IMG_NO_WIFI, true)
            val newValue = if (value) "0" else "2"
            editor.putString(
                ContextUtils.getString(gov.anzong.androidnga.common.R.string.pref_load_pic_strategy),
                newValue,
            ).remove(PreferenceKey.DOWNLOAD_IMG_NO_WIFI)
        }
        editor.apply()
    }

    private fun upgradeImageDomainMode(preferences: SharedPreferences) {
        val migrationComplete = try {
            preferences.getBoolean(PreferenceKey.KEY_IMAGE_DOMAIN_MODE_MIGRATED, false)
        } catch (_: ClassCastException) {
            false
        }
        if (migrationComplete) {
            return
        }

        val storedValue = if (!preferences.contains(PreferenceKey.KEY_IMAGE_DOMAIN)) {
            null
        } else {
            try {
                preferences.getString(PreferenceKey.KEY_IMAGE_DOMAIN, null)
            } catch (_: ClassCastException) {
                ""
            }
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
