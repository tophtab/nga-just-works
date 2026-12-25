package gov.anzong.androidnga.update

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.sp
import androidx.fragment.app.DialogFragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.justwen.androidnga.ui.compose.classic.ClassicBottomSheetSurface
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowDropdownMenu
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowMenuItem
import com.justwen.androidnga.ui.compose.classic.ClassicPrimaryButton
import com.justwen.androidnga.ui.compose.classic.ClassicSecondaryButton
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentOnAttachListener
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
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
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

object GithubUpdateDialog {
    fun attach(activity: MainActivity) { GithubUpdateHostBinding.bind(activity, triggerAutomaticCheck = true) }

    fun checkManually(activity: FragmentActivity) {
        if (activity.isFinishing || activity.isDestroyed) return
        ViewModelProvider(activity)[GithubUpdateViewModel::class.java].controller.requestManually()
        if (GithubUpdateHostBinding.bind(activity, triggerAutomaticCheck = false) == null) {
            activity.lifecycle.addObserver(object : LifecycleEventObserver {
                override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                    if (event == Lifecycle.Event.ON_RESUME) {
                        GithubUpdateHostBinding.bind(activity, triggerAutomaticCheck = false)
                        activity.lifecycle.removeObserver(this)
                    } else if (event == Lifecycle.Event.ON_DESTROY) {
                        activity.lifecycle.removeObserver(this)
                    }
                }
            })
        }
    }
}

class GithubUpdateViewModel(application: android.app.Application) : AndroidViewModel(application) {
    private val repository = GithubReleaseRepository()
    private val skipped = PreferenceSkippedTagStore(application)
    val changes = MutableStateFlow(0)
    val controller = GithubUpdateController(
        installedVersion = application.packageManager.getPackageInfo(application.packageName, 0).versionName.orEmpty(),
        loader = repository,
        store = skipped,
        shown = GithubShownTagsProcess.instance,
        dispatch = { task -> Handler(Looper.getMainLooper()).post(task) },
        onChanged = { changes.value++ },
    )
    override fun onCleared() = controller.close()
}

private object GithubShownTagsProcess { val instance = GithubShownTags() }

internal fun isAllowedGithubUpdateUrl(release: GithubRelease, candidate: String): Boolean =
    candidate == release.releasePageUrl

private class PreferenceSkippedTagStore(private val context: Context) : GithubSkippedTagStore {
    private val preferences get() = context.getSharedPreferences("github_updater", Context.MODE_PRIVATE)
    override fun read(): String? = preferences.getString(KEY_LAST_SKIPPED, null)
    override fun write(tag: String): Boolean = preferences.edit().putString(KEY_LAST_SKIPPED, tag).commit()
    companion object { const val KEY_LAST_SKIPPED = "last_skipped_stable_tag" }
}

internal class GithubUpdateHostBinding(
    private val activity: FragmentActivity,
    private val triggerAutomaticCheck: Boolean,
) : FragmentManager.FragmentLifecycleCallbacks() {
    private val closed = AtomicBoolean(false)
    internal val owner = ViewModelProvider(activity)[GithubUpdateViewModel::class.java]
    private val host = AndroidUpdateHost(activity)
    private val dialogManager get() = activity.supportFragmentManager
    private val preferences get() = PreferenceUtils.getDefaultPreferences()
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES) syncAutoPreference()
    }
    private val fragmentListener = FragmentOnAttachListener { _, fragment ->
        if (fragment is DialogFragment && fragment !is GithubUpdateSheetFragment && owner.controller.pending != null) {
            owner.changes.value++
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
        dialogManager.findFragmentByTag(GithubUpdateSheetFragment.TAG)?.arguments
            ?.getString(GithubUpdateSheetFragment.visibleTagKey())?.let {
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
        if (closed.get()) return
        owner.controller.setAutoEnabled(PreferenceUtils.getData(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true))
        if (triggerAutomaticCheck) owner.controller.requestAutomaticOnce()
    }

    private fun consumePendingResult() {
        if (closed.get() || !host.canPresent) return
        owner.controller.present(host)
        owner.controller.takeFeedback()?.let(host::showFeedback)
    }

    override fun onFragmentDetached(fm: FragmentManager, f: Fragment) {
        if (f is GithubUpdateSheetFragment) f.visibleTag()?.let(GithubShownTagsProcess.instance::dismiss)
        if (owner.controller.pending != null) owner.changes.value++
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
            fm.findFragmentByTag(TAG)?.let { return (it as? GithubUpdateBindingFragment)?.binding }
            return try {
                fm.beginTransaction().add(GithubUpdateBindingFragment.newInstance(triggerAutomaticCheck), TAG).commitNow()
                (fm.findFragmentByTag(TAG) as? GithubUpdateBindingFragment)?.binding
            } catch (_: IllegalStateException) {
                null
            }
        }
    }
}

class GithubUpdateBindingFragment : Fragment() {
    internal var binding: GithubUpdateHostBinding? = null
    override fun onAttach(context: Context) {
        super.onAttach(context)
        val triggerAutomaticCheck = arguments?.getBoolean(ARG_AUTO, false) ?: false
        binding = activity?.let { GithubUpdateHostBinding(it, triggerAutomaticCheck) }
    }
    override fun onDetach() { binding?.close(); binding = null; super.onDetach() }
    override fun onDestroy() { binding?.close(); binding = null; super.onDestroy() }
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

    private fun hasBlockingDialogs(manager: FragmentManager): Boolean = manager.fragments.any { f ->
        f.isAdded && ((f is DialogFragment && f !is GithubUpdateSheetFragment) || hasBlockingDialogs(f.childFragmentManager))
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
        val message = if (feedback == GithubUpdateFeedback.LATEST) R.string.github_updater_latest else R.string.github_updater_check_failed
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}

class GithubUpdateSheetFragment : DialogFragment() {
    private lateinit var presentation: GithubUpdatePresentation
    private var miuixHostParent: ViewGroup? = null
    private var dismissedNotified = false
    private var miuixSheetState = GithubUpdateSheetState()
    private var release: GithubRelease? = null
    private lateinit var install: GithubInstallViewModel
    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (::install.isInitialized) install.returnedFromSettings(canInstall())
    }
    private var dismissListener: (() -> Unit)? = null
    internal fun visibleTag(): String? = arguments?.getString(ARG_TAG)
    internal fun setOnDismissListener(listener: () -> Unit) { dismissListener = listener }
    override fun getTheme(): Int = R.style.Theme_GithubUpdater_BottomSheet

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val useMiuix = if (savedInstanceState?.containsKey(STATE_MIUIX) == true) savedInstanceState.getBoolean(STATE_MIUIX) else NgaUiStyle.isMiuix()
        presentation = GithubUpdatePresentation.capture(useMiuix)
        setShowsDialog(presentation.showsDialog)
        if (presentation.usesMiuix) miuixSheetState = GithubUpdateSheetState(savedInstanceState?.getBoolean(STATE_PENDING_DISMISS, false) == true)
        val tag = requireArguments().getString(ARG_TAG) ?: return
        release = GithubReleaseParser.parse(requireArguments().getString(ARG_JSON).orEmpty())?.takeIf { it.version.tag == tag }
        val current = release ?: return dismissAllowingStateLoss()
        val factory = GithubInstallViewModel.factory(requireContext().applicationContext, current)
        install = ViewModelProvider(this, factory)[GithubInstallViewModel::class.java]
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                install.ui.collect { state ->
                    when (state.phase) {
                        InstallPhase.READY -> if (canHandOff()) launchInstaller()
                        InstallPhase.BROWSER_READY -> if (canHandOff()) launchBrowserDownload()
                        else -> Unit
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_MIUIX, presentation.usesMiuix)
        if (presentation.usesMiuix) outState.putBoolean(STATE_PENDING_DISMISS, miuixSheetState.pendingDismiss)
    }

    private fun canInstall() = try {
        requireContext().packageManager.canRequestPackageInstalls()
    } catch (_: SecurityException) {
        false
    }

    override fun onResume() {
        super.onResume()
        // Also recover when an OEM settings screen returns without delivering a result.
        if (::install.isInitialized && install.ui.value.phase == InstallPhase.SETTINGS) {
            install.returnedFromSettings(canInstall())
        }
    }

    private fun canHandOff() = !dismissedNotified && !isRemoving && !isStateSaved &&
        !miuixSheetState.pendingDismiss && activity?.isFinishing == false &&
        (!presentation.showsDialog || dialog?.isShowing == true)

    private fun launchBrowserDownload() {
        val url = install.takeBrowserUrl() ?: return
        Toast.makeText(requireContext(), R.string.github_updater_browser_download, Toast.LENGTH_LONG).show()
        // Resolve generic HTTPS browsers, not the GitHub app's verified deep links. Keep the
        // original asset as the data actually delivered to the browser, never a mirror/redirect.
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).apply {
            selector = Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        }
        if (launchExternal(intent)) {
            markDismissed()
            dismiss()
        }
    }

    private fun launchInstaller() {
        val allowed = canInstall()
        val file = install.takeReady(allowed) ?: return
        try {
            val intent = updateIntent(requireContext(), file, allowed)
            if (allowed) startActivity(intent) else settingsLauncher.launch(intent)
        } catch (e: RuntimeException) {
            if (e !is ActivityNotFoundException && e !is SecurityException && e !is IllegalArgumentException) throw e
            install.launchFailed()
        }
    }

    override fun onCancel(dialog: DialogInterface) {
        if (::install.isInitialized) install.close()
        super.onCancel(dialog)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val current = release ?: return super.onCreateDialog(savedInstanceState)
        val activity = requireActivity()
        val publishedDate = DateFormat.getMediumDateFormat(activity).format(Date.from(current.publishedAt))
        val dialog = BottomSheetDialog(activity, theme)
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                ClassicTheme {
                    ClassicGithubUpdateDialogContent(
                        release = current,
                        publishedDate = publishedDate,
                        transfer = install.ui.collectAsStateWithLifecycle(this@GithubUpdateSheetFragment).value,
                        onUpdate = install::start,
                        onOpenReleasePage = { open(current.releasePageUrl) { dismiss() } },
                        onSkip = { if (skipRelease(current)) { markDismissed(); dismiss() } },
                        onCancel = { install.close(); markDismissed(); dismiss() },
                    )
                }
            }
        }
        dialog.setContentView(composeView)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            dialog.behavior.apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View? {
        if (!presentation.usesMiuix) return null
        dismissedNotified = false
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            if (miuixSheetState.pendingDismiss) return@apply
            setContent {
                val current = release ?: return@setContent
                NgaMiuixTheme {
                    MiuixGithubUpdateSheet(
                        release = current,
                        state = miuixSheetState,
                        publishedDate = DateFormat.getMediumDateFormat(context).format(Date.from(current.publishedAt)),
                        transfer = install.ui.collectAsStateWithLifecycle(this@GithubUpdateSheetFragment).value,
                        onUpdate = install::start,
                        onCancelDownload = install::close,
                        onOpen = ::openExternal,
                        onSkip = { skipRelease(current) },
                        onDismissFinished = ::finishMiuixDismiss,
                    )
                }
            }
        }
    }

    private fun skipRelease(current: GithubRelease): Boolean {
        val saved = ViewModelProvider(requireActivity())[GithubUpdateViewModel::class.java].controller.skip(current.version.tag)
        if (!saved) Toast.makeText(requireContext(), R.string.github_updater_skip_failed, Toast.LENGTH_SHORT).show()
        return saved
    }

    override fun onDestroyView() {
        miuixHostParent?.let { decor -> if (view?.parent === decor) decor.removeView(view) }
        miuixHostParent = null
        if (this::presentation.isInitialized && presentation.usesMiuix && (isRemoving || activity?.isFinishing == true)) markDismissed()
        super.onDestroyView()
    }

    private fun markDismissed() {
        if (dismissedNotified) return
        dismissedNotified = true
        release?.let { GithubShownTagsProcess.instance.dismiss(it.version.tag); dismissListener?.invoke() }
    }

    private fun finishMiuixDismiss() { miuixSheetState.finishDismiss { markDismissed(); dismissAllowingStateLoss() } }
    override fun onDismiss(dialog: DialogInterface) { markDismissed(); super.onDismiss(dialog) }

    private fun open(url: String, onDismissAction: () -> Unit): Boolean {
        if (!openExternal(url)) return false
        markDismissed()
        onDismissAction()
        return true
    }

    private fun openExternal(url: String): Boolean {
        if (release?.let { isAllowedGithubUpdateUrl(it, url) } != true) return false
        return launchExternal(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
    }

    private fun launchExternal(intent: Intent): Boolean {
        return try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            if (e !is ActivityNotFoundException && e !is SecurityException) throw e
            Toast.makeText(requireContext(), R.string.github_updater_open_failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    override fun onStart() {
        super.onStart()
        if (!presentation.usesMiuix) return
        if (miuixSheetState.pendingDismiss && miuixHostParent == null) { finishMiuixDismiss(); return }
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
    transfer: InstallUi,
    onUpdate: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onSkip: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalClassicColors.current
    var moreExpanded by remember { mutableStateOf(false) }
    val emptyNotes = stringResource(R.string.github_updater_empty_notes)
    val lines = remember(release.notes, emptyNotes) { GithubReleaseNotes.parse(release.notes.ifBlank { emptyNotes }) }

    ClassicBottomSheetSurface {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.github_updater_title, release.version.tag),
                style = ClassicTextStyles.sheetTitle,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (transfer.phase == InstallPhase.NOTES) Box {
                IconButton(onClick = { moreExpanded = true }, modifier = Modifier.size(ClassicDimens.touchTargetSize)) {
                    Icon(
                        painterResource(R.drawable.ic_github_updater_more),
                        stringResource(R.string.github_updater_more_actions),
                        tint = colors.textPrimary,
                    )
                }
                ClassicOverflowDropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false },
                    overlapAnchor = false,
                ) {
                    ClassicOverflowMenuItem(
                        text = stringResource(R.string.github_updater_view_release),
                        onClick = { moreExpanded = false; onOpenReleasePage() },
                    )
                    ClassicOverflowMenuItem(
                        text = stringResource(R.string.github_updater_skip),
                        onClick = { moreExpanded = false; onSkip() },
                    )
                }
            }
        }
        if (transfer.phase != InstallPhase.NOTES) {
            GithubDownloadContent(transfer, miuix = false, modifier = Modifier.weight(1f, fill = false))
        } else {
            ClassicUpdateNotes(publishedDate, lines)
        }
        ClassicDivider(Modifier.padding(vertical = 14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ClassicDimens.spaceLG),
        ) {
            ClassicSecondaryButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f).height(ClassicDimens.bottomSheetActionHeight),
            ) {
                Text(stringResource(transfer.dismissLabel), style = ClassicTextStyles.body)
            }
            ClassicPrimaryButton(
                onClick = onUpdate,
                enabled = !transfer.phase.busy,
                modifier = Modifier.weight(1f).height(ClassicDimens.bottomSheetActionHeight),
            ) {
                Text(stringResource(transfer.confirmLabel), style = ClassicTextStyles.bodyMedium)
            }
        }
    }
}

@Composable
private fun ColumnScope.ClassicUpdateNotes(
    publishedDate: String,
    lines: List<GithubReleaseNoteLine>,
) {
    val colors = LocalClassicColors.current
    Spacer(Modifier.height(ClassicDimens.spaceSM))
    Text(
        stringResource(R.string.github_updater_date, publishedDate),
        style = ClassicTextStyles.meta,
        color = colors.textSecondary,
    )
    Spacer(Modifier.height(ClassicDimens.spaceXL))
    Text(
        text = stringResource(R.string.github_updater_notes_heading),
        style = ClassicTextStyles.bodyBold,
        color = colors.textPrimary,
        modifier = Modifier.semantics { heading() },
    )
    Spacer(Modifier.height(ClassicDimens.spaceSM))
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
    ) {
        lines.forEach { line ->
            when (line.kind) {
                GithubReleaseNoteKind.HEADING -> Text(
                    text = line.text,
                    style = ClassicTextStyles.bodyBold.copy(fontSize = 15.5.sp),
                    color = colors.textPrimary,
                    modifier = Modifier.padding(top = 6.dp, bottom = ClassicDimens.spaceXS).semantics { heading() },
                )
                GithubReleaseNoteKind.BULLET -> Row(Modifier.fillMaxWidth().padding(vertical = ClassicDimens.spaceXXS)) {
                    Text("•", style = ClassicTextStyles.subtitle, color = colors.textPrimary)
                    Spacer(Modifier.width(ClassicDimens.spaceSM))
                    Text(line.text, style = ClassicTextStyles.subtitle, color = colors.textPrimary)
                }
                GithubReleaseNoteKind.TEXT -> Text(
                    line.text,
                    style = ClassicTextStyles.subtitle,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(vertical = ClassicDimens.spaceXXS),
                )
            }
        }
    }
}
