package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.NgaClientApp
import gov.anzong.androidnga.R

/** Only the existing version-keyed tip; never a second GitHub update UI or fabricated release note. */
open class VersionUpgradeDialogFragment : BaseDialogFragment() {
    private var mMiuix = false
    private var mClosed = false
    private var mSkip = false
    private var mTip: String? = null
    private var mMiuixHost: MiuixLegacyDialogSurface? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mMiuix = LegacyMiuixDialog.isMiuix(requireContext())
        mClosed = savedInstanceState != null && savedInstanceState.getBoolean(KEY_CLOSED, false)
        mTip = getUpgradeTip()
        mSkip = mTip == null
        // No matching legacy tip means no window in either appearance, as the old dismiss intended.
        if (mMiuix || mSkip) showsDialog = false
    }

    override fun onPositiveClick(): Boolean {
        return true
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (mSkip || mClosed) return View(requireContext())
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState)
        val host = MiuixLegacyDialogUi.createFragment(
            requireActivity(),
            getString(R.string.prompt),
            mTip,
            null,
            getString(android.R.string.ok),
            { mClosed = true },
            { dismissAllowingStateLoss() },
        )
        mMiuixHost = host
        return host.view
    }

    override fun onStart() {
        super.onStart()
        if (mSkip || mClosed) {
            dismissAllowingStateLoss()
        } else if (mMiuix && mMiuixHost != null) {
            mMiuixHost?.attachFragmentView()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_CLOSED, mClosed)
    }

    override fun onDestroyView() {
        mMiuixHost?.disposeView()
        mMiuixHost = null
        super.onDestroyView()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val tip = mTip
        return ClassicComposeDialogHost.createDialog(this) { dismiss ->
            ClassicM3DialogCard(
                title = stringResource(R.string.prompt),
                confirmText = stringResource(android.R.string.ok),
                onConfirm = {
                    if (onPositiveClick()) {
                        dismiss()
                    }
                },
            ) {
                if (!tip.isNullOrEmpty()) {
                    Text(
                        text = tip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalClassicColors.current.textPrimary,
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        NgaClientApp.setNewVersion(false)
        super.onDestroy()
    }

    @Suppress("DiscouragedApi")
    private fun getUpgradeTip(): String? {
        try {
            val ctx = context ?: return null
            val id = ctx.resources.getIdentifier(
                "tip_${BuildConfig.VERSION_CODE}",
                "string",
                ctx.packageName,
            )
            return if (id > 0) getString(id) else null
        } catch (e: Throwable) {
            e.printStackTrace()
        }
        return null
    }

    private companion object {
        private const val KEY_CLOSED = "miuix_remaining_version_closed"
    }
}
