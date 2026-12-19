package gov.anzong.androidnga.ui.miuix

import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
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
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixHostMenuActions
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Shared adapter-observing Compose wrapper for [PreferenceFragmentCompat].
 * Keeps the hidden RecyclerView/PreferenceGroupAdapter as the change source and recomposes
 * whenever preference state changes.
 */
abstract class ComposePreferenceHost(protected val fragment: PreferenceFragmentCompat) {

    protected var revision by mutableIntStateOf(0)
        private set
    protected var attached = false
        private set
    private var observedAdapter: RecyclerView.Adapter<*>? = null

    private val observer = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = bump()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) = bump()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = bump()
    }

    protected fun bump() {
        revision++
    }

    @Composable
    protected abstract fun Content()

    fun wrap(classicView: View): View {
        val context = fragment.requireContext()
        classicView.visibility = View.GONE
        val compose = ComposeView(context).apply {
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { Content() }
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

    open fun attach() {
        attached = true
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

    fun refresh() = bump()

    open fun detach() {
        attached = false
        observedAdapter?.unregisterAdapterDataObserver(observer)
        observedAdapter = null
    }

    protected open fun clickPreference(preference: Preference) {
        if (!preference.isEnabled || !preference.isSelectable) return
        preference.performClickCompat()
    }
}

/**
 * Wraps the view of a [PreferenceFragmentCompat] in a Miuix page.
 */
internal class MiuixPreferenceHost(fragment: PreferenceFragmentCompat) : ComposePreferenceHost(fragment) {

    private var dialogRequest by mutableStateOf<MiuixSettingsDialogSpec?>(null)
    private var secureWindow: Window? = null
    private var secureWasAlreadySet = false
    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) { clearSettingsDialog() }
    }

    init {
        hosts[fragment] = WeakReference(this)
    }

    @Composable
    override fun Content() {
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

    override fun attach() {
        super.attach()
        fragment.viewLifecycleOwner.lifecycle.addObserver(lifecycleObserver)
    }

    override fun detach() {
        clearSettingsDialog()
        fragment.viewLifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        hosts.remove(fragment)
        super.detach()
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

    override fun clickPreference(preference: Preference) {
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
