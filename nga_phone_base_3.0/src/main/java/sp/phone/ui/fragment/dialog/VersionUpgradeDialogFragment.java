package sp.phone.ui.fragment.dialog;

import androidx.appcompat.app.AlertDialog;
import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import gov.anzong.androidnga.BuildConfig;
import gov.anzong.androidnga.NgaClientApp;
import gov.anzong.androidnga.R;

/** Only the existing version-keyed tip; never a second GitHub update UI or fabricated release note. */
public class VersionUpgradeDialogFragment extends BaseDialogFragment {
    private static final String KEY_CLOSED = "miuix_remaining_version_closed";
    private boolean mMiuix;
    private boolean mClosed;
    private boolean mSkip;
    private String mTip;
    private MiuixLegacyDialogSurface mMiuixHost;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mMiuix = LegacyMiuixDialog.isMiuix(requireContext());
        mClosed = savedInstanceState != null && savedInstanceState.getBoolean(KEY_CLOSED, false);
        mTip = getUpgradeTip();
        mSkip = mTip == null;
        // No matching legacy tip means no window in either appearance, as the old dismiss intended.
        if (mMiuix || mSkip) setShowsDialog(false);
    }

    @Override
    protected boolean onPositiveClick() {
        return true;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        if (mSkip || mClosed) return new View(requireContext());
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState);
        mMiuixHost = MiuixLegacyDialogUi.createFragment(requireActivity(), getString(R.string.prompt),
                mTip, null, getString(android.R.string.ok), () -> mClosed = true,
                this::dismissAllowingStateLoss);
        return mMiuixHost.getView();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (mSkip || mClosed) {
            dismissAllowingStateLoss();
        } else if (mMiuix && mMiuixHost != null) {
            mMiuixHost.attachFragmentView();
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_CLOSED, mClosed);
    }

    @Override
    public void onDestroyView() {
        if (mMiuixHost != null) mMiuixHost.disposeView();
        mMiuixHost = null;
        super.onDestroyView();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        builder.setPositiveButton(android.R.string.ok, null)
                .setTitle(R.string.prompt)
                .setMessage(mTip);
        return builder.create();
    }

    @Override
    public void onDestroy() {
        NgaClientApp.setNewVersion(false);
        super.onDestroy();
    }

    private String getUpgradeTip() {
        try {
            int id  = getContext().getResources().getIdentifier("tip_" + BuildConfig.VERSION_CODE, "string", getContext().getPackageName());
            if (id > 0) {
                return getString(id);
            } else {
                return null;
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
        return null;
    }
}
