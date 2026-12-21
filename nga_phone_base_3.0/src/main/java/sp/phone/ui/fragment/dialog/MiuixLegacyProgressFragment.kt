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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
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

/** Presentation-only base for ActivityUtils' existing spinner / horizontal fragment classes. */
abstract class MiuixLegacyProgressFragment : DialogFragment() {
    private var mMiuix = false
    private var mClosed = false
    private var mProgress = 0
    private val progressState = mutableIntStateOf(0)
    private var mMiuixHost: MiuixLegacyDialogSurface? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mMiuix = LegacyMiuixDialog.isMiuix(requireContext())
        if (savedInstanceState != null) {
            mProgress = savedInstanceState.getInt(KEY_PROGRESS, mProgress)
            progressState.intValue = mProgress
            mClosed = savedInstanceState.getBoolean(KEY_CLOSED, false)
        }
        if (mMiuix) showsDialog = false
    }

    protected open fun isHorizontalProgress(): Boolean = false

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
            isHorizontalProgress(),
            { mClosed = true },
            { dismissAllowingStateLoss() },
        )
        host.setProgress(getMiuixProgress())
        mMiuixHost = host
        return host.view
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = arguments
        val title = args?.getString("title")
        val content = args?.getString("content")
        val horizontal = isHorizontalProgress()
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
                if (horizontal) {
                    val progress = progressState.intValue
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        color = colors.accent,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.miuix_remaining_progress, progress),
                        style = ClassicTextStyles.caption,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = ClassicDimens.spaceSM),
                    )
                } else {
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

    fun setMiuixProgress(progress: Int) {
        mProgress = LegacyDialogCompletion.clampProgress(progress)
        progressState.intValue = mProgress
        mMiuixHost?.setProgress(mProgress)
    }

    protected fun getMiuixProgress(): Int = mProgress

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_PROGRESS, getMiuixProgress())
        outState.putBoolean(KEY_CLOSED, mClosed)
    }

    override fun onDestroyView() {
        mMiuixHost?.disposeView()
        mMiuixHost = null
        super.onDestroyView()
    }

    private companion object {
        private const val KEY_PROGRESS = "miuix_remaining_progress"
        private const val KEY_CLOSED = "miuix_remaining_closed"
    }
}
