package sp.phone.ui.fragment;

import android.Manifest;
import android.os.Bundle;
import android.text.TextUtils;
import android.webkit.WebSettings;

import androidx.preference.EditTextPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreference;
import androidx.annotation.NonNull;

import java.util.Collections;
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeKt;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.base.logger.Logger;
import gov.anzong.androidnga.base.util.PermissionUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment;
import gov.anzong.androidnga.ui.miuix.MiuixPreferencesKt;
import gov.anzong.androidnga.ui.miuix.MiuixSettingsDialogSpec;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;
import sp.phone.task.CheckInTask;

public class SettingsLabFragment extends BasePreferenceFragment {

    private MiuixSettingsDialogSpec mMiuixDialog;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.settings_lab);
        mapping(getPreferenceScreen());
        initDebugPreference();
        initWebViewSettings();
        initCheckInPreference();
    }

    private void initDebugPreference() {
        SwitchPreference preference = findPreference(getString(gov.anzong.androidnga.common.R.string.pref_local_debug_switch));
        if (preference == null) {
            return;
        }

        preference.setVisible(false);
        //preference.setChecked(Logger.getInstance().isLocalDebug());
        //preference.setOnPreferenceChangeListener((preference1, newValue1) -> {
        //    if (newValue1.equals(Boolean.TRUE)) {
        //        if (!PermissionUtils.hasPermission(getContext(), Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
        //            PermissionUtils.request(SettingsLabFragment.this, null, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        //            return false;
        //        }
        //    }
        //    Logger.getInstance().setLocalDebug(Boolean.TRUE.equals(newValue1));
        //    Logger.getInstance().updateLogger();
        //    return true;
        //});
    }

    private void initCheckInPreference() {
        Preference preference = findPreference(getString(gov.anzong.androidnga.common.R.string.pref_check_in));
        if (preference != null) {
            preference.setOnPreferenceClickListener(preference1 -> {
                CheckInTask.checkIn(false);
                return true;
            });
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        return true;
    }

    @Override
    public void onDisplayPreferenceDialog(@NonNull Preference preference) {
        if (preference instanceof EditTextPreference
                && PreferenceKey.USER_AGENT.equals(preference.getKey())
                && MiuixChromeKt.isMiuixHost(requireActivity())) {
            if (mMiuixDialog != null && mMiuixDialog.getShow()) return;
            EditTextPreference input = (EditTextPreference) preference;
            MiuixSettingsDialogSpec request = new MiuixSettingsDialogSpec(
                    input.getDialogTitle() == null ? input.getTitle().toString() : input.getDialogTitle().toString(),
                    input.getText() == null ? "" : input.getText(), "", true, false,
                    Collections.emptyList(), -1, -1, false,
                    (text, selected) -> {
                        // A false change listener may already persist a transformed value (UA does).
                        if (input.callChangeListener(text)) input.setText(text);
                        mMiuixDialog = null;
                        return true;
                    }, () -> mMiuixDialog = null);
            mMiuixDialog = request;
            if (MiuixPreferencesKt.showSettingsDialog(this, request)) return;
            request.dismiss();
        }
        super.onDisplayPreferenceDialog(preference);
    }

    @Override
    public void onPause() {
        if (mMiuixDialog != null) {
            MiuixSettingsDialogSpec request = mMiuixDialog;
            mMiuixDialog = null;
            MiuixPreferencesKt.dismissSettingsDialog(this, request);
        }
        super.onPause();
    }

    private void initWebViewSettings() {
        EditTextPreference preference = findPreference(PreferenceKey.USER_AGENT);
        if (preference != null) {
            // This fragment owns the UA transform/empty-value fallback, including in Miuix.
            preference.getExtras().putBoolean(MiuixPreferencesKt.EXTRA_CUSTOM_DIALOG, true);
            preference.setOnPreferenceChangeListener((preference1, newValue) -> {
                String ua = newValue.toString();
                if (TextUtils.isEmpty(newValue.toString())) {
                    ua = WebSettings.getDefaultUserAgent(getContext());
                }
                RetrofitHelper.getInstance().setUserAgent(ua);
                preference.setText(ua);
                return false;
            });
        }
    }

    @Override
    public void onResume() {
        setTitle("实验室");
        super.onResume();
    }
}
