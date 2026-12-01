package sp.phone.theme;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.TypedValue;

import androidx.annotation.ColorInt;
import androidx.annotation.StyleRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.base.util.ThreadUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import sp.phone.common.Constants;

public class ThemeManager implements SharedPreferences.OnSharedPreferenceChangeListener {

    private int[] mAppThemes = {
            R.style.AppThemeDayNightBrown_NoActionBar,
            R.style.AppThemeDayNightGreen_NoActionBar,
            R.style.AppThemeDayNightBlack_NoActionBar,
    };

    private int[] mAppThemesActionBar = {
            R.style.AppThemeDayNightBrown,
            R.style.AppThemeDayNightGreen,
            R.style.AppThemeDayNightBlack,
    };

    private boolean mMiuixStyle;

    private int mThemeIndex;

    private boolean mNightMode;

    private Context mContext;

    private WebViewTheme mWebViewTheme;

    private TypedValue mTypedValue = new TypedValue();

    private boolean mNightModeFollowSystem;

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (key.equals(PreferenceKey.NIGHT_MODE)) {
            mNightMode = sp.getBoolean(key, false);
            applyDayNight();
        } else if (key.equals(PreferenceKey.MATERIAL_THEME)) {
            mThemeIndex = Integer.parseInt(sp.getString(key, Constants.MATERIAL_THEME_DEFAULT));
        } else if (key.equals(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM)) {
            mNightModeFollowSystem = sp.getBoolean(key, Constants.NIGHT_MODE_FOLLOW_SYSTEM_DEFAULT);
            applyDayNight();
        } else if (key.equals(PreferenceKey.KEY_UI_STYLE)) {
            boolean desired = readMiuixStyle(sp);
            if (desired != mMiuixStyle) {
                // Keep the rendered appearance stable while its task exits. Changing the
                // launcher alias here can make ActivityTaskManager remove the task first.
                gov.anzong.androidnga.appearance.AppearanceExitController.request();
            }
            return;
        }
        mWebViewTheme = null;
    }

    private static class ThemeManagerHolder {

        private static ThemeManager sInstance = new ThemeManager();
    }

    private ThemeManager() {
        mContext = ContextUtils.getContext();
        SharedPreferences sp = mContext.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE);
        sp.registerOnSharedPreferenceChangeListener(this);
        mNightMode = sp.getBoolean(PreferenceKey.NIGHT_MODE, false);
        mThemeIndex = Integer.parseInt(sp.getString(PreferenceKey.MATERIAL_THEME, Constants.MATERIAL_THEME_DEFAULT));
        mNightModeFollowSystem = sp.getBoolean(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, Constants.NIGHT_MODE_FOLLOW_SYSTEM_DEFAULT);
        mMiuixStyle = readMiuixStyle(sp);
        applyDayNightDelay(0);
    }

    private static boolean readMiuixStyle(SharedPreferences sp) {
        return Constants.UI_STYLE_MIUIX.equals(sp.getString(PreferenceKey.KEY_UI_STYLE, Constants.UI_STYLE_DEFAULT));
    }

    /** Called after the old UI has left, or reconciled on the next process start. */
    public void applySavedAppearance() {
        mMiuixStyle = readMiuixStyle(mContext.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE));
        mWebViewTheme = null;
        gov.anzong.androidnga.ui.TabletSplit.apply(mContext);
        gov.anzong.androidnga.appearance.stats.AppearanceStatisticsReporter.onEffectiveAppearanceChanged();
    }

    public static ThemeManager getInstance() {
        return ThemeManagerHolder.sInstance;
    }

    private void applyDayNightDelay(long delay) {
        ThreadUtils.postOnMainThreadDelay(() -> {
            if (mNightModeFollowSystem) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            } else if (mNightMode) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
            } else {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
            }
        }, delay);
    }

    private void applyDayNight() {
        applyDayNightDelay(200);
    }

    public boolean isNightModeFollowSystem() {
        return mNightModeFollowSystem;
    }

    public void initializeWebTheme(Context context) {
        if (mWebViewTheme == null) {
            mWebViewTheme = new WebViewTheme(context);
        }
    }

    public int getForegroundColor() {
        return R.color.foreground_color;
    }

    public int getBackgroundColor() {
        return getBackgroundColor(0);
    }

    public int getBackgroundColor(int position) {
        return position % 2 == 1 ? R.color.background_color2 : R.color.background_color;
    }

    public boolean isNightMode() {
        return mNightModeFollowSystem ? ContextUtils.getResources().getBoolean(R.bool.night_mode) : mNightMode;
    }

    public void setNightMode(boolean isNightMode) {
        SharedPreferences sp = ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE);
        sp.edit().putBoolean(PreferenceKey.NIGHT_MODE, isNightMode).apply();
    }

    @ColorInt
    public int getPrimaryColor(Context context) {
        context.getTheme().resolveAttribute(android.R.attr.colorPrimary, mTypedValue, true);
        return ContextCompat.getColor(context, mTypedValue.resourceId);
    }

    @ColorInt
    public int getAccentColor(Context context) {
        context.getTheme().resolveAttribute(android.R.attr.colorAccent, mTypedValue, true);
        return ContextCompat.getColor(context, mTypedValue.resourceId);
    }


    @ColorInt
    public int getWebTextColor() {
        return mWebViewTheme.getWebTextColor();
    }

    @ColorInt
    public int getWebQuoteBackgroundColor() {
        return mWebViewTheme.getQuoteBackgroundColor();
    }

    /**
     * 外观为 Miuix 时，所有页面改用 Miuix 组件绘制；经典外观保持原有界面不变。
     */
    public boolean isMiuixStyle() {
        return mMiuixStyle;
    }

    @StyleRes
    public int getTheme(boolean toolbarEnabled) {
        if (mMiuixStyle) {
            // Miuix pages draw their own top app bar; a window ActionBar would add a second one.
            return R.style.AppThemeDayNightMiuix_NoActionBar;
        }
        int index = isNightMode() ? 0 : mThemeIndex;
        return toolbarEnabled ? mAppThemes[index] : mAppThemesActionBar[index];
    }

    public int getThemeIndex() {
        return mThemeIndex;
    }

    public void applyAboutTheme(AppCompatActivity activity) {
        activity.setTheme(ThemeConstants.THEME_ACTIVITY_ABOUT[isNightMode() ? 0 : mThemeIndex]);
        activity.getDelegate().setLocalNightMode(isNightMode() ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
    }

    public void applyTheme(Activity activity) {

    }
}
