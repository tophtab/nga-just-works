package sp.phone.theme

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.util.TypedValue
import androidx.annotation.ColorInt
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import gov.anzong.androidnga.R
import gov.anzong.androidnga.appearance.AppearanceExitController
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsReporter
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.ThreadUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.TabletSplit
import sp.phone.common.Constants

class ThemeManager private constructor() : SharedPreferences.OnSharedPreferenceChangeListener {

    private val mAppThemes = intArrayOf(
        R.style.AppThemeDayNightBrown_NoActionBar,
        R.style.AppThemeDayNightGreen_NoActionBar,
        R.style.AppThemeDayNightBlack_NoActionBar,
    )

    private val mAppThemesActionBar = intArrayOf(
        R.style.AppThemeDayNightBrown,
        R.style.AppThemeDayNightGreen,
        R.style.AppThemeDayNightBlack,
    )

    // Field name preserved for instrumented tests reflecting on mMiuixStyle.
    private var mMiuixStyle: Boolean = false

    private var mUiStyle: String = Constants.UI_STYLE_DEFAULT

    private var mExpressiveDynamicColor: Boolean = Constants.EXPRESSIVE_DYNAMIC_COLOR_DEFAULT

    private var expressiveColorScheme: String = Constants.EXPRESSIVE_COLOR_SCHEME_DEFAULT

    private var mThemeIndex: Int = 0

    private var mNightMode: Boolean = false

    private val mContext: Context = ContextUtils.getContext()

    private val mTypedValue = TypedValue()

    private var mNightModeFollowSystem: Boolean = false

    init {
        val sp = mContext.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE)
        sp.registerOnSharedPreferenceChangeListener(this)
        mNightMode = sp.getBoolean(PreferenceKey.NIGHT_MODE, false)
        mThemeIndex = (sp.getString(PreferenceKey.MATERIAL_THEME, Constants.MATERIAL_THEME_DEFAULT)
            ?: Constants.MATERIAL_THEME_DEFAULT).toInt()
        mNightModeFollowSystem = sp.getBoolean(
            PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM,
            Constants.NIGHT_MODE_FOLLOW_SYSTEM_DEFAULT,
        )
        mExpressiveDynamicColor = sp.getBoolean(
            PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR,
            Constants.EXPRESSIVE_DYNAMIC_COLOR_DEFAULT,
        )
        expressiveColorScheme = sp.getString(
            PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME,
            Constants.EXPRESSIVE_COLOR_SCHEME_DEFAULT,
        ) ?: Constants.EXPRESSIVE_COLOR_SCHEME_DEFAULT
        mUiStyle = readUiStyle(sp)
        mMiuixStyle = mUiStyle == Constants.UI_STYLE_MIUIX
        applyDayNightDelay(0)
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences, key: String?) {
        when (key) {
            PreferenceKey.NIGHT_MODE -> {
                mNightMode = sp.getBoolean(key, false)
                applyDayNight()
            }
            PreferenceKey.MATERIAL_THEME -> {
                mThemeIndex = (sp.getString(key, Constants.MATERIAL_THEME_DEFAULT)
                    ?: Constants.MATERIAL_THEME_DEFAULT).toInt()
            }
            PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM -> {
                mNightModeFollowSystem = sp.getBoolean(key, Constants.NIGHT_MODE_FOLLOW_SYSTEM_DEFAULT)
                applyDayNight()
            }
            PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR -> {
                mExpressiveDynamicColor = sp.getBoolean(key, Constants.EXPRESSIVE_DYNAMIC_COLOR_DEFAULT)
            }
            PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME -> {
                expressiveColorScheme = sp.getString(key, Constants.EXPRESSIVE_COLOR_SCHEME_DEFAULT)
                    ?: Constants.EXPRESSIVE_COLOR_SCHEME_DEFAULT
            }
            PreferenceKey.KEY_UI_STYLE -> {
                val desired = readUiStyle(sp)
                if (desired != mUiStyle) {
                    // Keep the rendered appearance stable while its task exits. Changing the
                    // launcher alias here can make ActivityTaskManager remove the task first.
                    AppearanceExitController.request()
                }
                return
            }
        }
    }

    /** Initial and replayed onboarding both rebuild home after confirmation. Publish its style
     * before the preference listener runs; ordinary settings still use the task-exit sequence. */
    @androidx.annotation.MainThread
    internal fun applyWelcomePreferences(style: String, changes: SharedPreferences.Editor) {
        val changed = mUiStyle != style
        mUiStyle = style
        mMiuixStyle = style == Constants.UI_STYLE_MIUIX
        changes.putString(PreferenceKey.KEY_UI_STYLE, style).apply()
        if (changed) notifyAppearanceChanged()
        // Launcher aliases reconcile on process start. Don't disable the running task's alias.
    }

    /** Called after the old UI has left, or reconciled on the next process start. */
    fun applySavedAppearance() {
        mUiStyle = readUiStyle(
            mContext.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE),
        )
        mMiuixStyle = mUiStyle == Constants.UI_STYLE_MIUIX
        notifyAppearanceChanged()
    }

    private fun notifyAppearanceChanged() {
        TabletSplit.apply(mContext)
        AppearanceStatisticsReporter.onEffectiveAppearanceChanged()
    }

    private fun applyDayNightDelay(delay: Long) {
        ThreadUtils.postOnMainThreadDelay({
            when {
                mNightModeFollowSystem ->
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                mNightMode ->
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                else ->
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
        }, delay)
    }

    private fun applyDayNight() {
        applyDayNightDelay(200)
    }

    fun isNightModeFollowSystem(): Boolean = mNightModeFollowSystem

    val foregroundColor: Int
        get() = R.color.foreground_color

    val backgroundColor: Int
        get() = getBackgroundColor(0)

    fun getBackgroundColor(position: Int): Int =
        if (position % 2 == 1) R.color.background_color2 else R.color.background_color

    fun isNightMode(): Boolean =
        if (mNightModeFollowSystem) {
            ContextUtils.getResources().getBoolean(R.bool.night_mode)
        } else {
            mNightMode
        }

    fun setNightMode(isNightMode: Boolean) {
        val sp = ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE)
        sp.edit().putBoolean(PreferenceKey.NIGHT_MODE, isNightMode).apply()
    }

    @ColorInt
    fun getPrimaryColor(context: Context): Int =
        resolveThemeColor(context, android.R.attr.colorPrimary)

    @ColorInt
    fun getAccentColor(context: Context): Int =
        resolveThemeColor(context, android.R.attr.colorAccent)

    @ColorInt
    private fun resolveThemeColor(context: Context, attr: Int): Int {
        if (!context.theme.resolveAttribute(attr, mTypedValue, true)) return 0
        return if (mTypedValue.resourceId != 0) {
            ContextCompat.getColor(context, mTypedValue.resourceId)
        } else {
            mTypedValue.data
        }
    }

    /**
     * 外观为 Miuix 时，所有页面改用 Miuix 组件绘制；经典外观保持原有界面不变。
     */
    @get:JvmSynthetic
    @get:JvmName("_isMiuixStyle")
    val isMiuixStyle: Boolean
        get() = mMiuixStyle

    /**
     * 外观为 Miuix 时，所有页面改用 Miuix 组件绘制；经典外观保持原有界面不变。
     */
    fun isMiuixStyle(): Boolean = mMiuixStyle

    fun isExpressiveStyle(): Boolean = mUiStyle == Constants.UI_STYLE_EXPRESSIVE

    fun getUiStyle(): String = mUiStyle

    fun isExpressiveDynamicColor(): Boolean = mExpressiveDynamicColor

    fun getExpressiveColorScheme(): String = expressiveColorScheme

    @StyleRes
    fun getTheme(toolbarEnabled: Boolean): Int {
        if (mMiuixStyle) {
            // Miuix pages draw their own top app bar; a window ActionBar would add a second one.
            return R.style.AppThemeDayNightMiuix_NoActionBar
        }
        if (isExpressiveStyle()) {
            return R.style.AppThemeDayNightExpressive_NoActionBar
        }
        val index = if (isNightMode()) 0 else mThemeIndex
        return if (toolbarEnabled) mAppThemes[index] else mAppThemesActionBar[index]
    }

    fun getThemeIndex(): Int = mThemeIndex

    fun applyTheme(activity: Activity?) {
    }

    private object ThemeManagerHolder {
        val sInstance: ThemeManager = ThemeManager()
    }

    companion object {
        private fun readUiStyle(sp: SharedPreferences): String =
            Constants.normalizeUiStyle(sp.getString(PreferenceKey.KEY_UI_STYLE, Constants.UI_STYLE_DEFAULT))

        fun getInstance(): ThemeManager = ThemeManagerHolder.sInstance
    }
}
