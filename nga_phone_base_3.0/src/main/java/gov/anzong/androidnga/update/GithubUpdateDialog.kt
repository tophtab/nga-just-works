package gov.anzong.androidnga.update

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentOnAttachListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

/** Minimal MainActivity integration hook. Parent calls this after MainActivity.onCreate completes. */
object GithubUpdateDialog {
    /** Kept for the existing home-screen integration. */
    @JvmStatic fun attach(activity: MainActivity) { GithubUpdateHostBinding.bind(activity, triggerAutomaticCheck = true) }

    /** Settings owns no automatic check; its retained binding services explicit user actions only. */
    @JvmStatic fun checkManually(activity: FragmentActivity) {
        if (activity.isFinishing || activity.isDestroyed) return
        // Start the explicit request even if FragmentManager is briefly state-saved;
        // the retained ViewModel keeps it until the host binding can be reinstalled.
        val owner = ViewModelProvider(activity).get(GithubUpdateViewModel::class.java)
        owner.controller.requestManually()
        if (GithubUpdateHostBinding.bind(activity, triggerAutomaticCheck = false) == null) {
            val retry = object : LifecycleEventObserver {
                override fun onStateChanged(source: androidx.lifecycle.LifecycleOwner, event: Lifecycle.Event) {
                    if (event == Lifecycle.Event.ON_RESUME) {
                        GithubUpdateHostBinding.bind(activity, triggerAutomaticCheck = false)
                        activity.lifecycle.removeObserver(this)
                    } else if (event == Lifecycle.Event.ON_DESTROY) activity.lifecycle.removeObserver(this)
                }
            }
            activity.lifecycle.addObserver(retry)
        }
    }
}

/** Activity-retained request owner. Holds only application-scoped dependencies, never an Activity. */
class GithubUpdateViewModel(application: android.app.Application) : AndroidViewModel(application) {
    private val repository = GithubReleaseRepository()
    private val skipped = PreferenceSkippedTagStore(application)
    val changes = MutableStateFlow(0)
    val controller = GithubUpdateController(
        installedVersion = application.packageManager.getPackageInfo(application.packageName, 0).versionName.orEmpty(),
        loader = repository,
        store = skipped,
        shown = GithubShownTagsProcess.instance,
        dispatch = { task -> android.os.Handler(android.os.Looper.getMainLooper()).post(task) },
        onChanged = { changes.value++ },
    )
    override fun onCleared() = controller.close()
}

/** No Activity references: this gate lasts exactly as long as the process. */
private object GithubShownTagsProcess { val instance = GithubShownTags() }

internal fun isAllowedGithubUpdateUrl(release: GithubRelease, candidate: String): Boolean =
    candidate == release.apkUrl || candidate == release.releasePageUrl

private class PreferenceSkippedTagStore(private val context: android.content.Context) : GithubSkippedTagStore {
    private val preferences get() = context.getSharedPreferences("github_updater", android.content.Context.MODE_PRIVATE)
    override fun read(): String? = preferences.getString(KEY_LAST_SKIPPED, null)
    override fun write(tag: String): Boolean = preferences.edit().putString(KEY_LAST_SKIPPED, tag).commit()
    companion object { const val KEY_LAST_SKIPPED = "last_skipped_stable_tag" }
}

/** Arbitrates against the restored legacy upgrade DialogFragment; listener is removed on teardown. */
internal class GithubUpdateHostBinding(
    private val activity: FragmentActivity,
    private val triggerAutomaticCheck: Boolean,
) : FragmentManager.FragmentLifecycleCallbacks() {
    private val closed = AtomicBoolean(false)
    internal val owner = ViewModelProvider(activity).get(GithubUpdateViewModel::class.java)
    private val host = AndroidUpdateHost(activity)
    private val dialogManager get() = activity.supportFragmentManager
    private val preferences get() = PreferenceUtils.getDefaultPreferences()
    private val preferenceListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES) syncAutoPreference()
    }
    private val fragmentListener = FragmentOnAttachListener { _, fragment ->
        if (fragment is androidx.fragment.app.DialogFragment && fragment !is GithubUpdateSheetFragment && owner.controller.pending != null) {
            // Retry arbitration after a blocking dialog is attached; never dismiss the old UI.
            owner.changes.value = owner.changes.value + 1
        }
    }
    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_RESUME -> {
                syncAutoPreference()
                if (triggerAutomaticCheck) owner.controller.requestAutomaticOnce()
            activity.window.decorView.post { consumePendingResult() }
            }
            Lifecycle.Event.ON_DESTROY -> close()
            else -> Unit
        }
    }

    init {
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        activity.lifecycle.addObserver(lifecycleObserver)
        syncAutoPreference()
        dialogManager.addFragmentOnAttachListener(fragmentListener)
        dialogManager.registerFragmentLifecycleCallbacks(this, true)
        dialogManager.findFragmentByTag(GithubUpdateSheetFragment.TAG)?.arguments?.getString(GithubUpdateSheetFragment.visibleTagKey())?.let {
            owner.controller.rememberVisible(it)
            GithubShownTagsProcess.instance.activate(it)
        }
        activity.lifecycleScope.launch {
            activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                owner.changes.collect { activity.window.decorView.post { consumePendingResult() } }
            }
        }
        if (triggerAutomaticCheck) owner.controller.requestAutomaticOnce()
    }

    private fun syncAutoPreference() {
        if (!closed.get()) owner.controller.setAutoEnabled(PreferenceUtils.getData(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true))
        if (!closed.get() && triggerAutomaticCheck) owner.controller.requestAutomaticOnce()
    }

    private fun consumePendingResult() {
        if (!closed.get() && host.canPresent) {
            owner.controller.present(host)
            when (owner.controller.takeFeedback()) {
                GithubUpdateFeedback.LATEST -> host.showFeedback(GithubUpdateFeedback.LATEST)
                GithubUpdateFeedback.CHECK_FAILED -> host.showFeedback(GithubUpdateFeedback.CHECK_FAILED)
                null -> Unit
            }
        }
    }

    override fun onFragmentDetached(fm: FragmentManager, f: Fragment) {
        if (f is GithubUpdateSheetFragment) f.visibleTag()?.let(GithubShownTagsProcess.instance::dismiss)
        if (owner.controller.pending != null) owner.changes.value = owner.changes.value + 1
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        activity.lifecycle.removeObserver(lifecycleObserver)
        preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        dialogManager.removeFragmentOnAttachListener(fragmentListener)
        dialogManager.unregisterFragmentLifecycleCallbacks(this)
    }

    companion object {
        private const val TAG = "GithubUpdateHostBinding"
        fun bind(activity: FragmentActivity, triggerAutomaticCheck: Boolean): GithubUpdateHostBinding? {
            if (activity.isFinishing || activity.isDestroyed) return null
            val fm = activity.supportFragmentManager
            val existingFragment = fm.findFragmentByTag(TAG)
            if (existingFragment != null) return (existingFragment as? GithubUpdateBindingFragment)?.binding
            // Settings clicks may happen after state save: don't install listeners or transact UI.
            return try {
                fm.beginTransaction().add(GithubUpdateBindingFragment.newInstance(triggerAutomaticCheck), TAG).commitNow()
                (fm.findFragmentByTag(TAG) as? GithubUpdateBindingFragment)?.binding
            } catch (_: IllegalStateException) {
                null
            }
        }
    }

}

/** Public no-arg Fragment class so FragmentManager can restore the host after process recreation. */
class GithubUpdateBindingFragment : Fragment() {
    internal var binding: GithubUpdateHostBinding? = null
    private var triggerAutomaticCheck = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        triggerAutomaticCheck = arguments?.getBoolean(ARG_AUTO, false) ?: false
    }
    override fun onAttach(context: android.content.Context) {
        super.onAttach(context)
        triggerAutomaticCheck = arguments?.getBoolean(ARG_AUTO, false) ?: false
        binding = (activity as? FragmentActivity)?.let { GithubUpdateHostBinding(it, triggerAutomaticCheck) }
    }
    override fun onDetach() {
        binding?.close()
        binding = null
        super.onDetach()
    }
    override fun onDestroy() {
        binding?.close()
        binding = null
        super.onDestroy()
    }
    companion object {
        private const val ARG_AUTO = "github_auto_check_binding"
        fun newInstance(triggerAutomaticCheck: Boolean) = GithubUpdateBindingFragment().apply {
            arguments = Bundle().apply { putBoolean(ARG_AUTO, triggerAutomaticCheck) }
        }
    }
}

private class AndroidUpdateHost(private val activity: FragmentActivity) : GithubUpdateHost {
    override val canPresent: Boolean
        get() = !activity.isFinishing && !activity.isDestroyed &&
            activity.lifecycle.currentState == Lifecycle.State.RESUMED &&
            !activity.supportFragmentManager.isDestroyed && !activity.supportFragmentManager.isStateSaved
    override val hasBlockingDialog: Boolean
        get() = GithubShownTagsProcess.instance.hasActive() || hasBlockingDialogs(activity.supportFragmentManager)

    private fun hasBlockingDialogs(manager: FragmentManager): Boolean = manager.fragments.any { fragment ->
        fragment.isAdded && ((fragment is androidx.fragment.app.DialogFragment && fragment !is GithubUpdateSheetFragment) ||
            hasBlockingDialogs(fragment.childFragmentManager))
    }
    override fun show(release: GithubRelease): Boolean {
        if (!canPresent || hasBlockingDialog) return false
        val manager = activity.supportFragmentManager
        if (manager.findFragmentByTag(GithubUpdateSheetFragment.TAG) != null) return true
        return try {
            val fragment = GithubUpdateSheetFragment.newInstance(release)
            fragment.showNow(manager, GithubUpdateSheetFragment.TAG)
            val shown = manager.findFragmentByTag(GithubUpdateSheetFragment.TAG) != null
            if (shown) {
                GithubShownTagsProcess.instance.activate(release.version.tag)
                fragment.setOnDismissListener { GithubShownTagsProcess.instance.dismiss(release.version.tag) }
            }
            shown
        } catch (_: IllegalStateException) { false }
    }
    override fun showFeedback(feedback: GithubUpdateFeedback) {
        if (!canPresent) return
        val message = when (feedback) {
            GithubUpdateFeedback.LATEST -> R.string.github_updater_latest
            GithubUpdateFeedback.CHECK_FAILED -> R.string.github_updater_check_failed
        }
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}

class GithubUpdateSheetFragment : BottomSheetDialogFragment() {
    private lateinit var presentation: GithubUpdatePresentation
    private var miuixHostParent: ViewGroup? = null
    private var miuixDismissed = false
    private var miuixSheetState = GithubUpdateSheetState()
    private var release: GithubRelease? = null
    private var popupMenu: androidx.appcompat.widget.PopupMenu? = null
    private var sheetSurface: View? = null
    private var sheetContainer: View? = null
    private val sheetLayoutListener = View.OnLayoutChangeListener { parent, _, _, _, _, _, _, _, _ ->
        sizeSheetToWindow(parent)
    }
    private var dismissListener: (() -> Unit)? = null
    internal fun visibleTag(): String? = arguments?.getString(ARG_TAG)
    internal fun setOnDismissListener(listener: () -> Unit) { dismissListener = listener }
    override fun getTheme(): Int = R.style.Theme_GithubUpdater_BottomSheet

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        presentation = GithubUpdatePresentation.capture(
            if (savedInstanceState?.containsKey(STATE_MIUIX) == true) {
                savedInstanceState.getBoolean(STATE_MIUIX)
            } else NgaUiStyle.isMiuix(),
        )
        // The official sheet owns the only sheet window; never nest it in Material's dialog.
        setShowsDialog(presentation.showsDialog)
        if (presentation.usesMiuix) {
            miuixSheetState = GithubUpdateSheetState(savedInstanceState?.getBoolean(STATE_PENDING_DISMISS, false) == true)
        }
        val tag = requireArguments().getString(ARG_TAG) ?: return
        release = GithubReleaseParser.parse(requireArguments().getString(ARG_JSON).orEmpty())
            ?.takeIf { it.version.tag == tag }
        if (release == null) dismissAllowingStateLoss()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_MIUIX, presentation.usesMiuix)
        if (presentation.usesMiuix) outState.putBoolean(STATE_PENDING_DISMISS, miuixSheetState.pendingDismiss)
    }

    override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
        if (!presentation.usesMiuix) return inflater.inflate(R.layout.dialog_github_update, parent, false)
        miuixDismissed = false
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            // Freeze this decision per view: normal exit recomposition must keep the popup mounted.
            if (miuixSheetState.pendingDismiss) return@apply
            setContent {
                val current = release ?: return@setContent
                NgaMiuixTheme {
                    MiuixGithubUpdateSheet(
                        release = current,
                        state = miuixSheetState,
                        publishedDate = DateFormat.getMediumDateFormat(context).format(Date.from(current.publishedAt)),
                        onOpen = { openExternal(it) },
                        onSkip = {
                            val saved = ViewModelProvider(requireActivity()).get(GithubUpdateViewModel::class.java).controller.skip(current.version.tag)
                            if (!saved) Toast.makeText(context, R.string.github_updater_skip_failed, Toast.LENGTH_SHORT).show()
                            saved
                        },
                        onDismissFinished = ::finishMiuixDismiss,
                    )
                }
            }
        }
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        if (presentation.usesMiuix) return
        val current = release ?: return
        view.findViewById<TextView>(R.id.updater_title).text = getString(R.string.github_updater_title, current.version.tag)
        view.findViewById<TextView>(R.id.updater_version).text = getString(R.string.github_updater_version, current.version.tag)
        view.findViewById<TextView>(R.id.updater_date).text = getString(R.string.github_updater_date, DateFormat.getMediumDateFormat(requireContext()).format(Date.from(current.publishedAt)))
        view.findViewById<TextView>(R.id.updater_notes).setGithubReleaseNotes(current.notes.ifBlank { getString(R.string.github_updater_empty_notes) })
        GithubClassicUpdateStyle.apply(requireActivity(), view)
        view.findViewById<ImageButton>(R.id.updater_more).setOnClickListener { showMoreActions(current) }
        view.findViewById<Button>(R.id.updater_cancel).setOnClickListener { markDismissed(); dismiss() }
        view.findViewById<Button>(R.id.updater_update).setOnClickListener { open(current.apkUrl) }
    }

    private fun showMoreActions(current: GithubRelease) {
        popupMenu?.dismiss()
        val menu = androidx.appcompat.widget.PopupMenu(requireActivity(), requireView().findViewById(R.id.updater_more))
        popupMenu = menu
        menu.menu.add(0, MENU_RELEASE, 0, R.string.github_updater_view_release)
        menu.menu.add(0, MENU_SKIP, 1, R.string.github_updater_skip)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_RELEASE -> open(current.releasePageUrl)
                MENU_SKIP -> {
                    val saved = ViewModelProvider(requireActivity()).get(GithubUpdateViewModel::class.java).controller.skip(current.version.tag)
                    if (!saved) {
                        Toast.makeText(requireContext(), R.string.github_updater_skip_failed, Toast.LENGTH_SHORT).show()
                        return@setOnMenuItemClickListener false
                    }
                    markDismissed()
                    dismiss()
                    true
                }
                else -> false
            }
        }
        menu.show()
    }

    override fun onDestroyView() {
        miuixHostParent?.let { decor ->
            if (view?.parent === decor) decor.removeView(view)
        }
        miuixHostParent = null
        // Non-dialog Fragments do not receive DialogFragment.onDismiss on view destruction.
        if (this::presentation.isInitialized && presentation.usesMiuix &&
            (isRemoving || activity?.isFinishing == true)
        ) markMiuixDismissed()
        popupMenu?.setOnMenuItemClickListener(null)
        popupMenu?.dismiss()
        popupMenu = null
        sheetContainer?.removeOnLayoutChangeListener(sheetLayoutListener)
        sheetContainer = null
        sheetSurface = null
        super.onDestroyView()
    }

    private fun markDismissed() {
        release?.let { current ->
            GithubShownTagsProcess.instance.dismiss(current.version.tag)
            dismissListener?.invoke()
        }
    }

    private fun markMiuixDismissed() {
        if (miuixDismissed) return
        miuixDismissed = true
        markDismissed()
    }

    private fun finishMiuixDismiss() {
        miuixSheetState.finishDismiss {
            markMiuixDismissed()
            dismissAllowingStateLoss()
        }
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        markDismissed()
        super.onDismiss(dialog)
    }

    private fun open(url: String): Boolean {
        if (!openExternal(url)) return false
        markDismissed()
        dismiss()
        return true
    }

    private fun openExternal(url: String): Boolean {
        val allowed = release?.let { isAllowedGithubUpdateUrl(it, url) } == true
        if (!allowed) return false
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.github_updater_open_failed, Toast.LENGTH_SHORT).show()
            false
        } catch (_: SecurityException) {
            Toast.makeText(requireContext(), R.string.github_updater_open_failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    override fun onStart() {
        super.onStart()
        if (presentation.usesMiuix) {
            if (miuixSheetState.pendingDismiss && miuixHostParent == null) {
                // A recreated view has no popup/animation; a still-mounted normal exit keeps waiting.
                finishMiuixDismiss()
                return
            }
            // Fragment has installed lifecycle/saved-state/ViewModel owners by onStart.
            // NgaMiuixTheme supplies NavigationEventDispatcherOwner to the official popup.
            val host = requireView()
            if (host.parent == null) {
                requireActivity().initializeViewTreeOwners()
                val decor = requireActivity().window.decorView as ViewGroup
                decor.addView(host, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                miuixHostParent = decor
            }
            return
        }
        dialog?.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            val sheet = window.decorView.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return@let
            val parent = sheet.parent as? View ?: return@let
            sheetContainer?.removeOnLayoutChangeListener(sheetLayoutListener)
            sheetSurface = sheet
            sheetContainer = parent
            // Material owns the surface and its interpolation; do not replace its drawable.
            BottomSheetBehavior.from(sheet).apply {
                setShouldRemoveExpandedCorners(false)
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
            parent.addOnLayoutChangeListener(sheetLayoutListener)
            parent.doOnLayout { sizeSheetToWindow(it) }
        }
    }

    private fun sizeSheetToWindow(parent: View) {
        val sheet = sheetSurface ?: return
        if (parent.height <= 0) return
        // The laid-out Coordinator is the actual dialog viewport, including multi-window resize.
        val maxHeight = (parent.height - (24 * parent.resources.displayMetrics.density).toInt()).coerceAtLeast(1)
        val height = minOf((parent.height * 0.86f).toInt(), maxHeight)
        if (sheet.layoutParams.height != height) {
            sheet.layoutParams = sheet.layoutParams.apply { this.height = height }
        }
    }

    companion object {
        const val TAG = "GithubUpdateSheetFragment"
        private const val STATE_MIUIX = "github_update_miuix_presentation"
        private const val STATE_PENDING_DISMISS = "github_update_pending_dismiss"
        private const val ARG_TAG = "github_update_tag"
        private const val ARG_JSON = "github_update_json"
        private const val ARG_VISIBLE_TAG = "github_update_visible_tag"
        internal fun visibleTagKey() = ARG_VISIBLE_TAG
        private const val MENU_RELEASE = 1
        private const val MENU_SKIP = 2
        fun newInstance(release: GithubRelease) = GithubUpdateSheetFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_TAG, release.version.tag)
                putString(ARG_VISIBLE_TAG, release.version.tag)
                putString(ARG_JSON, GithubReleaseSavedJson.serialize(release))
            }
        }
    }
}
