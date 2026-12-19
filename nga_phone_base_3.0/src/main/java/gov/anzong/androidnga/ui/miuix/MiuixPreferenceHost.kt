package gov.anzong.androidnga.ui.miuix

import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import com.justwen.androidnga.ui.compose.miuix.MiuixHostMenuActions
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu

/**
 * Wraps the view of a [PreferenceFragmentCompat] in a Miuix page.
 *
 * The fragment keeps its RecyclerView and PreferenceGroupAdapter (hidden): the adapter is what
 * PreferenceFragmentCompat binds to the hierarchy, so its change notifications are forwarded
 * to [revision] and recompose the Miuix rows. Clicks go through [Preference.performClick],
 * which the fragment's own onPreferenceTreeClick / dialog handling still receives.
 */
internal class MiuixPreferenceHost(private val fragment: PreferenceFragmentCompat) {

    private var revision by mutableIntStateOf(0)
    private var dialogRequest by mutableStateOf<MiuixSettingsDialogSpec?>(null)
    private var secureWindow: Window? = null
    private var secureWasAlreadySet = false
    private var attached = false
    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) { clearSettingsDialog() }
    }

    init {
        hosts[fragment] = WeakReference(this)
    }

    private val observer = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = bump()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) = bump()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = bump()
    }

    private var observedAdapter: RecyclerView.Adapter<*>? = null

    private fun bump() {
        revision++
    }

    /** Returns the root to use instead of the classic preference list. */
    fun wrap(classicView: View): View {
        val context = fragment.requireContext()
        classicView.visibility = View.GONE
        val compose = ComposeView(context).apply {
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                NgaMiuixTheme {
                    val activity = fragment.activity
                    val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
                    val menu = rememberHostOptionsMenu(activity)
                    MiuixPage(
                        title = chrome?.title.orEmpty(),
                        onNavigationClick = { activity?.onBackPressedDispatcher?.onBackPressed() },
                        navIcon = MiuixNavIcon.Back,
                        actions = { MiuixHostMenuActions(activity, menu) },
                    ) { page ->
                        MiuixPreferenceScreen(
                            screen = fragment.preferenceScreen,
                            revision = revision,
                            page = page,
                            onClick = ::clickPreference,
                        )
                    }
                    dialogRequest?.let { request ->
                        MiuixSettingsDialog(request) { finishSettingsDialog(request) }
                    }
                }
            }
        }
        return FrameLayout(context).apply {
            addView(classicView, ViewGroup.LayoutParams(0, 0))
            addView(
                compose,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
    }

    /** Call from onViewCreated, after PreferenceFragmentCompat has bound its adapter. */
    fun attach() {
        attached = true
        fragment.viewLifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        fragment.listView?.post {
            if (!attached) return@post
            val adapter = fragment.listView?.adapter ?: return@post
            if (adapter !== observedAdapter) {
                observedAdapter?.unregisterAdapterDataObserver(observer)
                adapter.registerAdapterDataObserver(observer)
                observedAdapter = adapter
            }
            bump()
        }
    }

    /** Re-reads every row, e.g. when the fragment changed preference state directly. */
    fun refresh() = bump()

    fun detach() {
        attached = false
        clearSettingsDialog()
        fragment.viewLifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        hosts.remove(fragment)
        observedAdapter?.unregisterAdapterDataObserver(observer)
        observedAdapter = null
    }

    fun showSettingsDialog(request: MiuixSettingsDialogSpec): Boolean {
        if (!attached || !request.show) return false
        if (dialogRequest === request) return true
        clearSettingsDialog()
        if (request.secret) {
            // Set before composition: Compose's default SecureFlagPolicy.Inherit covers its first frame.
            secureWindow = fragment.activity?.window
            secureWasAlreadySet = ((secureWindow?.attributes?.flags ?: 0)
                and WindowManager.LayoutParams.FLAG_SECURE) != 0
            secureWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        dialogRequest = request
        return true
    }

    fun dismissSettingsDialog(request: MiuixSettingsDialogSpec) {
        if (dialogRequest === request) request.dismiss()
    }

    private fun finishSettingsDialog(request: MiuixSettingsDialogSpec) {
        if (dialogRequest !== request) return
        dialogRequest = null
        releaseSecureWindow()
    }

    private fun clearSettingsDialog() {
        val request = dialogRequest
        dialogRequest = null
        request?.dismiss()
        releaseSecureWindow()
    }

    private fun releaseSecureWindow() {
        if (!secureWasAlreadySet) secureWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        secureWindow = null
        secureWasAlreadySet = false
    }

    private fun clickPreference(preference: Preference) {
        if (!preference.isEnabled || !preference.isSelectable) return
        if (preference is EditTextPreference && !preference.hasCustomSettingsDialog()) {
            showSettingsDialog(MiuixSettingsDialogSpec(
                preference.dialogTitle?.toString() ?: preference.title?.toString().orEmpty(),
                preference.text.orEmpty(), "", false, false, emptyList(), -1, -1, false,
                { text, _ ->
                    if (preference.callChangeListener(text)) preference.text = text
                    true
                }, Runnable {},
            ).apply { status = preference.dialogMessage?.toString().orEmpty() })
        } else preference.performClickCompat()
    }

    companion object {
        private val hosts = WeakHashMap<PreferenceFragmentCompat, WeakReference<MiuixPreferenceHost>>()

        internal fun forFragment(fragment: Fragment): MiuixPreferenceHost? =
            generateSequence(fragment) { it.parentFragment }
                .mapNotNull { owner -> (owner as? PreferenceFragmentCompat)?.let { hosts[it]?.get() } }
                .firstOrNull()
    }
}

/**
 * [Preference.performClick] is the public-in-practice entry the framework itself uses for a row
 * tap (library-group restricted); it runs onClick, the click listener and the tree listener in
 * the same order the classic RecyclerView row does.
 */
@android.annotation.SuppressLint("RestrictedApi")
internal fun Preference.performClickCompat() {
    performClick()
}
