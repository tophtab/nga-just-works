package gov.anzong.androidnga.ui.miuix

import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixHostMenuActions
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSearchBarState
import gov.anzong.androidnga.ui.settings.SettingsSection
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Shared Compose host for settings [Fragment] screens backed by [SettingsSection] models.
 * Re-renders whenever [refresh] is called after preference state changes.
 */
abstract class ComposePreferenceHost(
    protected val fragment: Fragment,
    private val buildSections: () -> List<SettingsSection>,
    private val buildSearchBar: () -> SettingsSearchBarState? = { null },
    private val currentPageKey: () -> String = { "default" },
) {

    private var revision by mutableIntStateOf(0)
    protected var attached = false
        private set

    protected fun bump() {
        revision++
    }

    @Composable
    protected abstract fun Content(
        sections: List<SettingsSection>,
        searchBar: SettingsSearchBarState?,
        pageKey: String,
    )

    fun createView(): View {
        val context = fragment.requireContext()
        return ComposeView(context).apply {
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                @Suppress("UNUSED_VARIABLE")
                val observed = revision
                Content(
                    sections = buildSections(),
                    searchBar = buildSearchBar(),
                    pageKey = currentPageKey(),
                )
            }
        }
    }

    open fun attach() {
        attached = true
        bump()
    }

    fun refresh() = bump()

    open fun detach() {
        attached = false
    }
}

/**
 * Hosts a Compose Miuix settings screen for a [Fragment] backed by [SettingsSection] models.
 */
internal class MiuixPreferenceHost(
    fragment: Fragment,
    buildSections: () -> List<SettingsSection>,
    private val enlargeTitle: Boolean,
    buildSearchBar: () -> SettingsSearchBarState? = { null },
    currentPageKey: () -> String = { "default" },
) : ComposePreferenceHost(fragment, buildSections, buildSearchBar, currentPageKey) {

    private var dialogRequest by mutableStateOf<MiuixSettingsDialogSpec?>(null)
    private var secureWindow: Window? = null
    private var secureWasAlreadySet = false
    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            clearSettingsDialog()
        }
    }

    init {
        hosts[fragment] = WeakReference(this)
    }

    @Composable
    override fun Content(
        sections: List<SettingsSection>,
        searchBar: SettingsSearchBarState?,
        pageKey: String,
    ) {
        NgaMiuixTheme {
            val activity = fragment.activity
            val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
            val menu = rememberHostOptionsMenu(activity)
            key(pageKey) {
                MiuixPage(
                    title = chrome?.title.orEmpty(),
                    enlargeTitle = enlargeTitle,
                    onNavigationClick = { activity?.onBackPressedDispatcher?.onBackPressed() },
                    navIcon = MiuixNavIcon.Back,
                    actions = { MiuixHostMenuActions(activity, menu) },
                    topBarExtra = searchBar?.let { bar ->
                        { MiuixSettingsSearchBar(searchBar = bar) }
                    },
                ) { page ->
                    MiuixPreferenceScreen(
                        sections = sections,
                        page = page,
                        searchBar = searchBar,
                        pageKey = pageKey,
                        onEditText = ::openTextDialog,
                    )
                }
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

    private fun openTextDialog(item: SettingsItem.TextInput) {
        if (!item.enabled) return
        if (!item.useCustomDialog) {
            showSettingsDialog(
                MiuixSettingsDialogSpec(
                    item.dialogTitle,
                    item.currentValue,
                    "",
                    false,
                    false,
                    emptyList(),
                    -1,
                    -1,
                    false,
                    { text, _ ->
                        item.onValueCommitted(text)
                        refresh()
                        true
                    },
                    Runnable {},
                ).apply { status = item.dialogMessage.orEmpty() },
            )
        } else {
            item.onClick?.invoke()
        }
    }

    companion object {
        private val hosts = WeakHashMap<Fragment, WeakReference<MiuixPreferenceHost>>()

        internal fun forFragment(fragment: Fragment): MiuixPreferenceHost? =
            generateSequence(fragment) { it.parentFragment }
                .mapNotNull { owner -> hosts[owner]?.get() }
                .firstOrNull()
    }
}
