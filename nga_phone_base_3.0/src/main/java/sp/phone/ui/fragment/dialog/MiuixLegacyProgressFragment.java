package sp.phone.ui.fragment.dialog;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

/** Presentation-only base for ActivityUtils' existing spinner / horizontal fragment classes. */
public abstract class MiuixLegacyProgressFragment extends DialogFragment {
    private static final String KEY_PROGRESS = "miuix_remaining_progress";
    private static final String KEY_CLOSED = "miuix_remaining_closed";
    private boolean mMiuix;
    private boolean mClosed;
    private int mProgress;
    private MiuixLegacyDialogSurface mMiuixHost;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mMiuix = LegacyMiuixDialog.isMiuix(requireContext());
        if (savedInstanceState != null) {
            mProgress = savedInstanceState.getInt(KEY_PROGRESS, mProgress);
            mClosed = savedInstanceState.getBoolean(KEY_CLOSED, false);
        }
        if (mMiuix) setShowsDialog(false);
    }

    protected boolean isHorizontalProgress() {
        return false;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState);
        if (mClosed) return new View(requireContext());
        Bundle args = getArguments();
        mMiuixHost = MiuixLegacyDialogUi.createProgressFragment(requireActivity(),
                args == null ? null : args.getString("title"),
                args == null ? null : args.getString("content"), isHorizontalProgress(),
                () -> mClosed = true, this::dismissAllowingStateLoss);
        mMiuixHost.setProgress(getMiuixProgress());
        return mMiuixHost.getView();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!mMiuix) return;
        if (mClosed || mMiuixHost == null) {
            dismissAllowingStateLoss();
        } else {
            mMiuixHost.attachFragmentView();
        }
    }

    public final void setMiuixProgress(int progress) {
        mProgress = LegacyDialogCompletion.clampProgress(progress);
        if (mMiuixHost != null) mMiuixHost.setProgress(mProgress);
    }

    protected final int getMiuixProgress() {
        return mProgress;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_PROGRESS, getMiuixProgress());
        outState.putBoolean(KEY_CLOSED, mClosed);
    }

    @Override
    public void onDestroyView() {
        if (mMiuixHost != null) mMiuixHost.disposeView();
        mMiuixHost = null;
        super.onDestroyView();
    }
}
