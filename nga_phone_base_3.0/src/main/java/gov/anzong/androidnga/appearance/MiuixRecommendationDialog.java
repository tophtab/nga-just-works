package gov.anzong.androidnga.appearance;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import sp.phone.common.Constants;
import gov.anzong.androidnga.common.PreferenceKey;
import sp.phone.theme.ThemeManager;

/** A classic-only, non-restorable recommendation rendered by the official Miuix window. */
public final class MiuixRecommendationDialog extends DialogFragment {
    public static final String TAG = "miuix_recommendation";

    private final MiuixRecommendationSheetState mSheetState = new MiuixRecommendationSheetState();
    private ViewGroup mHostParent;
    private boolean mSkip;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // WindowDialog owns the only window/scrim, including on a classic Activity.
        setShowsDialog(false);
        mSkip = savedInstanceState != null || !isEligible();
    }

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        if (mSkip) return new View(requireContext());
        return MiuixRecommendationUi.createView(requireActivity(), mSheetState,
                this::dontRemind, this::confirmMiuix, this::dismissAllowingStateLoss);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (mSkip || (!mSheetState.getShow() && mHostParent == null)) {
            // A restored/closing host has no popup whose animation could finish cleanup.
            dismissAllowingStateLoss();
            return;
        }
        View host = requireView();
        if (host.getParent() == null) {
            // Fragment view owners exist now; never attach earlier in onCreateView.
            requireActivity().initializeViewTreeOwners();
            mHostParent = (ViewGroup) requireActivity().getWindow().getDecorView();
            mHostParent.addView(host, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isEligible()) mSheetState.requestDismiss();
    }

    @Override
    public void onDestroyView() {
        View host = getView();
        if (mHostParent != null && host != null && host.getParent() == mHostParent) {
            mHostParent.removeView(host);
        }
        mHostParent = null;
        super.onDestroyView();
    }

    private boolean dontRemind() {
        boolean saved = PreferenceUtils.getDefaultPreferences().edit()
                .putBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, true)
                .commit();
        return onPreferenceSaved(saved);
    }

    private boolean confirmMiuix() {
        if (!isEligible()) return true;
        // The existing ThemeManager preference listener remains the only appearance-switch owner.
        boolean saved = PreferenceUtils.getDefaultPreferences().edit()
                .putString(PreferenceKey.KEY_UI_STYLE, Constants.UI_STYLE_MIUIX)
                .commit();
        return onPreferenceSaved(saved);
    }

    private static boolean isEligible() {
        return MiuixRecommendationPolicy.isEligible(
                ThemeManager.getInstance().isMiuixStyle(),
                PreferenceUtils.getData(MiuixRecommendationPolicy.KEY_DONT_REMIND, false),
                NgaUiStyle.getAppearanceExitInProgress());
    }

    private boolean onPreferenceSaved(boolean saved) {
        if (!saved) {
            Toast.makeText(requireContext(), R.string.miuix_recommendation_save_failed,
                    Toast.LENGTH_SHORT).show();
        }
        return saved;
    }
}
