package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R

/** Presentation-only base for ActivityUtils' existing spinner fragment class. */
abstract class MiuixLegacyProgressFragment : DialogFragment() {
    private var mMiuix = false
    private var mClosed = false
    private var mMiuixHost: MiuixLegacyDialogSurface? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mMiuix = LegacyMiuixDialog.isMiuix(requireContext())
        if (savedInstanceState != null) {
            mClosed = savedInstanceState.getBoolean(KEY_CLOSED, false)
        }
        if (mMiuix) showsDialog = false
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState)
        if (mClosed) return View(requireContext())
        val args = arguments
        val host = MiuixLegacyDialogUi.createProgressFragment(
            requireActivity(),
            args?.getString("title"),
            args?.getString("content"),
            { mClosed = true },
            { dismissAllowingStateLoss() },
        )
        mMiuixHost = host
        return host.view
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = arguments
        val title = args?.getString("title")
        val content = args?.getString("content")
        return ClassicComposeDialogHost.createDialog(this) {
            ClassicDialogSurface(title = title) {
                val colors = LocalClassicColors.current
                if (!content.isNullOrBlank()) {
                    ClassicDialogBodyText(
                        text = content,
                        style = ClassicTextStyles.subtitle,
                    )
                    Spacer(modifier = Modifier.height(ClassicDimens.spaceLG))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(ClassicDimens.spaceXXL),
                        color = colors.accent,
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(modifier = Modifier.width(ClassicDimens.spaceMD))
                    Text(
                        text = stringResource(R.string.miuix_remaining_loading),
                        style = ClassicTextStyles.subtitle,
                        color = colors.textPrimary,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!mMiuix) return
        if (mClosed || mMiuixHost == null) {
            dismissAllowingStateLoss()
        } else {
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

    private companion object {
        private const val KEY_CLOSED = "miuix_remaining_closed"
    }
}
