package gov.anzong.androidnga.update

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentOnAttachListener
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import sp.phone.ui.fragment.dialog.ClassicComposeDialogHost
import sp.phone.ui.fragment.dialog.ClassicM3DialogCard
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

class GithubUpdateSheetFragment : DialogFragment() {
    private lateinit var presentation: GithubUpdatePresentation
    private var miuixHostParent: ViewGroup? = null
    private var miuixDismissed = false
    private var miuixSheetState = GithubUpdateSheetState()
    private var release: GithubRelease? = null
    private var dismissListener: (() -> Unit)? = null
    internal fun visibleTag(): String? = arguments?.getString(ARG_TAG)
    internal fun setOnDismissListener(listener: () -> Unit) { dismissListener = listener }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        presentation = GithubUpdatePresentation.capture(
            if (savedInstanceState?.containsKey(STATE_MIUIX) == true) {
                savedInstanceState.getBoolean(STATE_MIUIX)
            } else NgaUiStyle.isMiuix(),
        )
        // The official sheet owns the only sheet window; never nest it in a second dialog window.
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

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val current = release ?: return super.onCreateDialog(savedInstanceState)
        val activity = requireActivity()
        val publishedDate = DateFormat.getMediumDateFormat(activity).format(Date.from(current.publishedAt))
        return ClassicComposeDialogHost.createDialog(
            context = activity,
            cancelable = true,
            onDismiss = { markDismissed() },
        ) { dismiss ->
            ClassicGithubUpdateDialogContent(
                release = current,
                publishedDate = publishedDate,
                onUpdate = { open(current.apkUrl, dismiss) },
                onOpenReleasePage = { open(current.releasePageUrl, dismiss) },
                onSkip = {
                    if (skipRelease(current)) {
                        markDismissed()
                        dismiss()
                    }
                },
                onCancel = {
                    markDismissed()
                    dismiss()
                },
            )
        }
    }

    override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View? {
        if (!presentation.usesMiuix) return null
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
                        onSkip = { skipRelease(current) },
                        onDismissFinished = ::finishMiuixDismiss,
                    )
                }
            }
        }
    }

    private fun skipRelease(current: GithubRelease): Boolean {
        val saved = ViewModelProvider(requireActivity()).get(GithubUpdateViewModel::class.java)
            .controller.skip(current.version.tag)
        if (!saved) {
            Toast.makeText(requireContext(), R.string.github_updater_skip_failed, Toast.LENGTH_SHORT).show()
        }
        return saved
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

    private fun open(url: String, onDismissAction: () -> Unit): Boolean {
        if (!openExternal(url)) return false
        markDismissed()
        onDismissAction()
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
        if (!presentation.usesMiuix) return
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
    }

    companion object {
        const val TAG = "GithubUpdateSheetFragment"
        private const val STATE_MIUIX = "github_update_miuix_presentation"
        private const val STATE_PENDING_DISMISS = "github_update_pending_dismiss"
        private const val ARG_TAG = "github_update_tag"
        private const val ARG_JSON = "github_update_json"
        private const val ARG_VISIBLE_TAG = "github_update_visible_tag"
        internal fun visibleTagKey() = ARG_VISIBLE_TAG
        fun newInstance(release: GithubRelease) = GithubUpdateSheetFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_TAG, release.version.tag)
                putString(ARG_VISIBLE_TAG, release.version.tag)
                putString(ARG_JSON, GithubReleaseSavedJson.serialize(release))
            }
        }
    }
}

@Composable
private fun ClassicGithubUpdateDialogContent(
    release: GithubRelease,
    publishedDate: String,
    onUpdate: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onSkip: () -> Unit,
    onCancel: () -> Unit,
) {
    var moreExpanded by remember { mutableStateOf(false) }
    val emptyNotes = stringResource(R.string.github_updater_empty_notes)
    val lines = remember(release.notes, emptyNotes) {
        GithubReleaseNotes.parse(release.notes.ifBlank { emptyNotes })
    }

    ClassicM3DialogCard(
        confirmText = stringResource(R.string.github_updater_update),
        dismissText = stringResource(R.string.github_updater_cancel),
        scrollableBody = false,
        onConfirm = onUpdate,
        onDismiss = onCancel,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.github_updater_title, release.version.tag),
                style = MaterialTheme.typography.headlineSmall,
                color = AlertDialogDefaults.titleContentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Box {
                IconButton(
                    onClick = { moreExpanded = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_github_updater_more),
                        contentDescription = stringResource(R.string.github_updater_more_actions),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.github_updater_view_release)) },
                        onClick = {
                            moreExpanded = false
                            onOpenReleasePage()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.github_updater_skip)) },
                        onClick = {
                            moreExpanded = false
                            onSkip()
                        },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.github_updater_date, publishedDate),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.github_updater_notes_heading),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            lines.forEach { line ->
                when (line.kind) {
                    GithubReleaseNoteKind.HEADING -> Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .semantics { heading() },
                    )
                    GithubReleaseNoteKind.BULLET -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = line.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    GithubReleaseNoteKind.TEXT -> Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        HorizontalDivider(modifier = Modifier.padding(top = 12.dp))
    }
}
