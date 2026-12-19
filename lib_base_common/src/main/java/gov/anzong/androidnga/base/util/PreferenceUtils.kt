package gov.anzong.androidnga.base.util

import android.content.Context
import android.content.SharedPreferences
import android.text.TextUtils
import com.alibaba.fastjson2.JSON

/**
 * @author Justwen
 */
object PreferenceUtils {

    @Deprecated("")
    private const val PREFERENCE_DEPRECATED = "perference"

    private val sPreferences: SharedPreferences = ContextUtils.getDefaultSharedPreferences()

    @JvmStatic
    fun getDefaultPreferences(): SharedPreferences {
        return sPreferences
    }

    @Suppress("UNCHECKED_CAST", "DEPRECATION")
    @JvmStatic
    fun transfer(context: Context) {
        val oldPref = context.getSharedPreferences(PREFERENCE_DEPRECATED, Context.MODE_PRIVATE)
        val oldMap = oldPref.all
        if (oldMap.isNotEmpty()) {
            val editor = context.getSharedPreferences(
                "${context.packageName}_preferences",
                Context.MODE_PRIVATE,
            ).edit()
            for ((key, value) in oldMap) {
                if (TextUtils.isEmpty(key)) {
                    continue
                }
                when (value) {
                    is Int -> editor.putInt(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is String -> editor.putString(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> editor.putStringSet(key, value as Set<String>)
                }
            }
            oldPref.edit().clear().apply()
            editor.apply()
        }
    }

    @JvmStatic
    fun putData(key: String, value: String?) {
        sPreferences.edit().putString(key, value).apply()
    }

    @JvmStatic
    fun putData(key: String, value: Int) {
        sPreferences.edit().putInt(key, value).apply()
    }

    @JvmStatic
    fun putData(key: String, value: Boolean) {
        sPreferences.edit().putBoolean(key, value).apply()
    }

    @JvmStatic
    fun putData(key: String, value: Float) {
        sPreferences.edit().putFloat(key, value).apply()
    }

    @JvmStatic
    fun putData(key: String, value: Long) {
        sPreferences.edit().putLong(key, value).apply()
    }

    @JvmStatic
    fun putData(key: String, value: Set<String>?) {
        sPreferences.edit().putStringSet(key, value).apply()
    }

    @JvmStatic
    fun getData(key: String, defValue: String): String {
        return sPreferences.getString(key, defValue) ?: defValue
    }

    @JvmStatic
    fun getData(key: String, defValue: Boolean): Boolean {
        return sPreferences.getBoolean(key, defValue)
    }

    @JvmStatic
    fun getData(key: String, defValue: Float): Float {
        return sPreferences.getFloat(key, defValue)
    }

    @JvmStatic
    fun getData(key: String, defValue: Long): Long {
        return sPreferences.getLong(key, defValue)
    }

    @JvmStatic
    fun getData(key: String, defValue: Int): Int {
        return sPreferences.getInt(key, defValue)
    }

    @JvmStatic
    fun getData(key: String, defValue: Set<String>?): Set<String>? {
        return sPreferences.getStringSet(key, defValue)
    }

    @JvmStatic
    fun putData(key: String, list: List<*>?) {
        sPreferences.edit().putString(key, JSON.toJSONString(list)).apply()
    }

    @JvmStatic
    fun <T> getData(key: String, clz: Class<T>): MutableList<T> {
        return try {
            val value = sPreferences.getString(key, null)
            if (value == null) {
                ArrayList()
            } else {
                JSON.parseArray(value, clz) ?: ArrayList()
            }
        } catch (e: NullPointerException) {
            ArrayList()
        }
    }

    @JvmStatic
    fun edit(): SharedPreferences.Editor {
        return sPreferences.edit()
    }
}
