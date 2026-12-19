package gov.anzong.androidnga.ui.miuix

import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.getValue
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
import gov.anzong.androidnga.ui.settings.SettingsSection
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Hosts a Compose Miuix settings screen for a [Fragment] backed by [SettingsSection] models.
 */
internal class MiuixPreferenceHost(
    private val fragment: Fragment,
    private val buildSections: () -> List<SettingsSection>,
) {

    private var revision by mutableIntStateOf(0)
    private var dialogRequest by mutableStateOf<MiuixSettingsDialogSpec?>(null)
    private var secureWindow: Window? = null
    private var secureWasAlreadySet = false
    private var attached = false
    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            clearSettingsDialog()
        }
    }

    init {
        hosts[fragment] = WeakReference(this)
    }

    private fun bump() {
        revision++
    }

    fun createView(): View {
        val context = fragment.requireContext()
        return ComposeView(context).apply {
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                NgaMiuixTheme {
                    val activity = fragment.activity
                    val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
                    val menu = rememberHostOptionsMenu(activity)
                    @Suppress("UNUSED_VARIABLE")
                    val observed = revision
                    val sections = buildSections()
                    MiuixPage(
                        title = chrome?.title.orEmpty(),
                        onNavigationClick = { activity?.onBackPressedDispatcher?.onBackPressed() },
                        navIcon = MiuixNavIcon.Back,
                        actions = { MiuixHostMenuActions(activity, menu) },
                    ) { page ->
                        MiuixPreferenceScreen(
                            sections = sections,
                            page = page,
                            onEditText = ::openTextDialog,
                        )
                    }
                    dialogRequest?.let { request ->
                        MiuixSettingsDialog(request) { finishSettingsDialog(request) }
                    }
                }
            }
        }
    }

    fun attach() {
        attached = true
        fragment.viewLifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        bump()
    }

    /** Re-reads every row, e.g. when the fragment changed preference state directly. */
    fun refresh() = bump()

    fun detach() {
        attached = false
        clearSettingsDialog()
        fragment.viewLifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        hosts.remove(fragment)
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
