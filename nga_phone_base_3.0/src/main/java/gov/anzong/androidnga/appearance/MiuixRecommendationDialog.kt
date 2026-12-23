package gov.anzong.androidnga.appearance

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import sp.phone.common.Constants
import sp.phone.theme.ThemeManager
import java.util.function.BooleanSupplier

/** A classic-only, non-restorable recommendation rendered by the official Miuix window. */
class MiuixRecommendationDialog : DialogFragment() {

    private val mSheetState = MiuixRecommendationSheetState()
    private var mHostParent: ViewGroup? = null
    private var mSkip = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // WindowDialog owns the only window/scrim, including on a classic Activity.
        showsDialog = false
        mSkip = savedInstanceState != null || !isEligible()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        if (mSkip) return View(requireContext())
        return MiuixRecommendationUi.createView(
            requireActivity(),
            mSheetState,
            BooleanSupplier { dontRemind() },
            BooleanSupplier { confirmMiuix() },
            Runnable { dismissAllowingStateLoss() },
        )
    }

    override fun onStart() {
        super.onStart()
        if (mSkip || (!mSheetState.show && mHostParent == null)) {
            // A restored/closing host has no popup whose animation could finish cleanup.
            dismissAllowingStateLoss()
            return
        }
        val host = requireView()
        if (host.parent == null) {
            // Fragment view owners exist now; never attach earlier in onCreateView.
            requireActivity().initializeViewTreeOwners()
            val decor = requireActivity().window.decorView as ViewGroup
            mHostParent = decor
            decor.addView(
                host,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isEligible()) mSheetState.requestDismiss()
    }

    override fun onDestroyView() {
        val host = view
        val parent = mHostParent
        if (parent != null && host != null && host.parent === parent) {
            parent.removeView(host)
        }
        mHostParent = null
        super.onDestroyView()
    }

    private fun dontRemind(): Boolean {
        val saved = PreferenceUtils.getDefaultPreferences().edit()
            .putBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, true)
            .commit()
        return onPreferenceSaved(saved)
    }

    private fun confirmMiuix(): Boolean {
        if (!isEligible()) return true
        // The existing ThemeManager preference listener remains the only appearance-switch owner.
        val saved = PreferenceUtils.getDefaultPreferences().edit()
            .putString(PreferenceKey.KEY_UI_STYLE, Constants.UI_STYLE_MIUIX)
            .commit()
        return onPreferenceSaved(saved)
    }

    private fun onPreferenceSaved(saved: Boolean): Boolean {
        if (!saved) {
            Toast.makeText(
                requireContext(),
                R.string.miuix_recommendation_save_failed,
                Toast.LENGTH_SHORT,
            ).show()
        }
        return saved
    }

    companion object {
        const val TAG = "miuix_recommendation"

        private fun isEligible(): Boolean {
            val tm = ThemeManager.getInstance()
            return MiuixRecommendationPolicy.isEligible(
                tm.isMiuixStyle() || tm.isExpressiveStyle(),
                PreferenceUtils.getData(MiuixRecommendationPolicy.KEY_DONT_REMIND, false),
                NgaUiStyle.appearanceExitInProgress,
            )
        }
    }
}
