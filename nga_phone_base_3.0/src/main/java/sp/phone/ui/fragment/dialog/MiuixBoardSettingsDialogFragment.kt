package sp.phone.ui.fragment.dialog

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R

/** The Fragment is an attached owner only; WindowDialog owns the sole floating window. */
class MiuixBoardSettingsDialogFragment : DialogFragment() {
    private var actionKey = ""
    private lateinit var gate: BoardSettingsActionGate
    private lateinit var state: MiuixBoardSettingsState
    private var hostParent: ViewGroup? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowsDialog(false)
        actionKey = arguments?.getString(ARG_ACTION).orEmpty()
        gate = BoardSettingsActionGate(savedInstanceState?.getBoolean(STATE_CLOSING) == true)
        state = MiuixBoardSettingsState(
            show = gate.show,
            name = savedInstanceState?.getString(STATE_NAME).orEmpty(),
            fid = savedInstanceState?.getString(STATE_FID).orEmpty(),
            stid = savedInstanceState?.getString(STATE_STID).orEmpty(),
            url = if (savedInstanceState != null) savedInstanceState.getString(STATE_URL).orEmpty()
                else if (actionKey == BoardSettingsActions.READ_URL)
                    UrlInputDialogFragment.readClipboard(requireContext()) else "",
        )
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        if (!BoardSettingsActions.isActionKey(actionKey) || !isMiuixHost(activity)) {
            requestDismiss()
            return View(requireContext())
        }
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeNavigationEventDispatcherOwner(requireActivity())
            setContent {
                NgaMiuixTheme {
                    MiuixBoardSettingsSheet(
                        actionKey = actionKey,
                        state = state,
                        onConfirm = ::confirm,
                        onDismiss = ::requestDismiss,
                        onDismissFinished = ::finishDismiss,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!gate.show && hostParent == null) {
            finishDismiss()
            return
        }
        val host = requireView()
        if (host.parent == null) {
            // Fragment view lifecycle owners exist now; never attach in onCreateView.
            requireActivity().initializeViewTreeOwners()
            val decor = requireActivity().window.decorView as ViewGroup
            hostParent = decor
            decor.addView(host, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }
    }

    private fun confirm() {
        if (!isAdded || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (!state.canConfirm(actionKey)) {
            state.error = if (actionKey == BoardSettingsActions.ADD_BY_ID)
                R.string.board_tools_invalid_add else R.string.board_tools_invalid_url
            return
        }
        val success = gate.submit {
            when (actionKey) {
                BoardSettingsActions.ADD_BY_ID -> BoardSettingsActions.addBoard(state.name, state.fid, state.stid)
                BoardSettingsActions.READ_URL -> UrlInputDialogFragment.openUrl(this, state.url)
                BoardSettingsActions.CLEAR_FAVORITES -> BoardSettingsActions.clearFavorites()
                else -> false
            }
        }
        state.show = gate.show
        state.error = if (success || !gate.show) 0 else if (actionKey == BoardSettingsActions.READ_URL)
            R.string.board_tools_navigation_failed else R.string.board_tools_write_failed
    }

    private fun requestDismiss() {
        gate.requestDismiss()
        state.show = gate.show
    }

    private fun finishDismiss() {
        gate.finishDismiss { dismissAllowingStateLoss() }
    }

    override fun onStop() {
        super.onStop()
        // URL navigation can stop settings before the window's exit animation completes.
        // Do not retain a closing overlay or replay its action when returning to settings.
        if (!gate.show) finishDismiss()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_CLOSING, !gate.show)
        outState.putString(STATE_NAME, state.name)
        outState.putString(STATE_FID, state.fid)
        outState.putString(STATE_STID, state.stid)
        outState.putString(STATE_URL, state.url)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        val host = view
        if (host != null && host.parent === hostParent) hostParent?.removeView(host)
        hostParent = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_ACTION = "board_settings_action_key"
        private const val STATE_CLOSING = "board_settings_closing"
        private const val STATE_NAME = "board_settings_name"
        private const val STATE_FID = "board_settings_fid"
        private const val STATE_STID = "board_settings_stid"
        private const val STATE_URL = "board_settings_url"

        @JvmStatic
        fun newInstance(key: String) = MiuixBoardSettingsDialogFragment().apply {
            arguments = Bundle().apply { putString(ARG_ACTION, key) }
        }
    }
}
