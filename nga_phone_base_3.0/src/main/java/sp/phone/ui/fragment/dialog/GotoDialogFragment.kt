package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.DialogFragment
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import gov.anzong.androidnga.R

class GotoDialogFragment : DialogFragment() {

    private lateinit var jump: ReaderJump
    private var isMiuix = false
    private val session = MiuixInputDialogState()

    override fun onCreate(savedInstanceState: Bundle?) {
        val bundle = arguments ?: Bundle.EMPTY
        val maxPage = bundle.getInt("page", 1)
        val maxFloor = bundle.getInt("floor_max", maxOf(0, bundle.getInt("floor", 0) - 1))
        val canPage = bundle.getBoolean("can_page", maxPage > 0)
        jump = ReaderJump(
            current = bundle.getInt("current_page", 1), lastPage = maxPage, lastFloor = maxFloor,
            canPage = canPage, canFloor = bundle.getBoolean("can_floor", maxFloor > 0),
            pageMode = savedInstanceState?.getBoolean(STATE_PAGE_MODE, canPage) ?: canPage,
            pageDraft = savedInstanceState?.getString(STATE_PAGE_DRAFT),
            floorDraft = savedInstanceState?.getString(STATE_FLOOR_DRAFT),
        )
        super.onCreate(savedInstanceState)
        isCancelable = true
        isMiuix = MiuixInputDialogHost.isMiuixHost(this)
        if (isMiuix) {
            showsDialog = false
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (!isMiuix) return super.onCreateView(inflater, container, savedInstanceState)
        return MiuixInputDialogHost.createGotoView(this, session, jump, ::submit)
    }

    private fun submit() {
        session.performAction(true) { jump.submit(::dispatchJumpResult) }
    }

    override fun onStart() {
        super.onStart()
        if (isMiuix) {
            MiuixInputDialogHost.attach(this, session)
        } else {
            dialog?.setCanceledOnTouchOutside(true)
        }
    }

    override fun onDestroyView() {
        if (isMiuix) MiuixInputDialogHost.detach(view)
        super.onDestroyView()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        ClassicComposeDialogHost.createDialog(fragment = this, cancelable = true, softInputResize = true) { dismiss ->
            val confirm = {
                submit()
                if (!session.show) dismiss()
            }
            ClassicDialogSurface(
                title = stringResource(R.string.goto_floor),
                confirmText = stringResource(R.string.jump_submit),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = confirm,
                onDismiss = dismiss,
            ) {
                ReaderJumpContent(jump, miuix = false, submit = confirm)
            }
        }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_PAGE_MODE, jump.page)
        outState.putString(STATE_PAGE_DRAFT, jump.pageInput.text.toString())
        outState.putString(STATE_FLOOR_DRAFT, jump.floorInput.text.toString())
        super.onSaveInstanceState(outState)
    }

    private fun dispatchJumpResult(page: Boolean, value: Int): Boolean {
        val key = arguments?.getString(RESULT_KEY_ARGUMENT) ?: return false
        val result = Bundle().apply {
            if (page) {
                putInt("page", value)
            } else {
                putInt("floor", value)
            }
        }
        parentFragmentManager.setFragmentResult(key, result)
        return true
    }

    companion object {
        const val RESULT_KEY_ARGUMENT = "goto_result_key"
        private const val STATE_PAGE_MODE = "goto_page_mode"
        private const val STATE_PAGE_DRAFT = "goto_page_draft"
        private const val STATE_FLOOR_DRAFT = "goto_floor_draft"
    }
}
