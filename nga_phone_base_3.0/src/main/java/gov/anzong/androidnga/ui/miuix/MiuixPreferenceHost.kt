package gov.anzong.androidnga.ui.miuix

import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.AnimationUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixHostMenuActions
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixTopBarBlur
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSearchBarState
import gov.anzong.androidnga.ui.settings.SettingsSection
import sp.phone.ui.fragment.SettingsAiFragment
import sp.phone.ui.fragment.SettingsFragment
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlinx.coroutines.flow.filterNotNull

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

/** A departing page keeps its own title, rows and search UI until AnimatedContent disposes it. */
private data class PreferencePageSnapshot(
    val key: String,
    val title: String,
    val sections: List<SettingsSection>,
    val searchBar: SettingsSearchBarState?,
)

/** Refresh the current page in place without retargeting its slide or changing the outgoing page. */
private class PreferencePage(initial: PreferencePageSnapshot) {
    val key = initial.key
    var snapshot by mutableStateOf(initial)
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
            // The departing page is still composed during the slide. Release its input now.
            if (searchBar != null) {
                val focusManager = LocalFocusManager.current
                DisposableEffect(focusManager) { onDispose { focusManager.clearFocus() } }
            }
            val context = LocalContext.current
            // Match the Activity motion without introducing a second navigation stack.
            val easing = remember(context) {
                val interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.miuix_nav_easing)
                Easing(interpolator::getInterpolation)
            }
            val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
            val requestedPage = PreferencePageSnapshot(
                key = pageKey,
                title = chrome?.title.orEmpty(),
                sections = sections,
                searchBar = searchBar,
            )
            val latestPage by rememberUpdatedState(requestedPage)
            val route = remember { MutableTransitionState(PreferencePage(requestedPage)) }
            val transition = rememberTransition(route, label = "settingsPage")
            // Wait for the real slide, not a separate timer. During a slide, only the latest
            // route request survives; a title or row refresh must not interrupt the animation.
            LaunchedEffect(route) {
                snapshotFlow {
                    latestPage.takeIf { it.key == route.targetState.key || route.isIdle }
                }.filterNotNull().collect { next ->
                    val target = route.targetState
                    if (next.key == target.key) target.snapshot = next
                    else route.targetState = PreferencePage(next)
                }
            }
            transition.AnimatedContent(
                contentKey = { it.key },
                modifier = Modifier.fillMaxSize().clipToBounds(),
                transitionSpec = {
                    val returning = targetState.snapshot.searchBar != null
                    val motion = tween<IntOffset>(500, easing = easing)
                    val enter = slideInHorizontally(motion) { direction * if (returning) -it / 4 else it }
                    val exit = slideOutHorizontally(motion) { direction * if (returning) it else -it / 4 }
                    (enter togetherWith exit)
                        .apply { targetContentZIndex = if (returning) -1f else 1f }
                        .using(null)
                },
            ) { pageState ->
                val snapshot = pageState.snapshot
                // The hub is the covered layer in both directions. Its visibility transition
                // shares the slide's clock, including queued navigation and duration scaling.
                val covered = if (snapshot.searchBar != null) {
                    val scrim = this.transition.animateFloat(
                        transitionSpec = { tween(500, easing = easing) },
                        label = "coveredSettingsDim",
                    ) { if (it == EnterExitState.Visible) 0f else 0.5f }
                    Modifier.drawWithContent {
                        drawContent()
                        if (scrim.value > 0f) drawRect(Color.Black, alpha = scrim.value)
                    }
                } else Modifier
                val about = fragment is SettingsFragment && snapshot.key == SettingsFragment.CATEGORY_ABOUT
                MiuixPage(
                    largeTitle = !about,
                    topBarBlur = MiuixTopBarBlur.Settings,
                    modifier = covered,
                    title = snapshot.title,
                    enlargeTitle = enlargeTitle,
                    onNavigationClick = { activity?.onBackPressedDispatcher?.onBackPressed() },
                    navIcon = MiuixNavIcon.Back,
                    actions = {
                        if (fragment is SettingsAiFragment) {
                            MiuixHostMenuActions(activity, menu, iconFor = { item ->
                                if (item.itemId == R.id.menu_ai_settings_save) aiSaveIcon else null
                            })
                        } else MiuixHostMenuActions(activity, menu)
                    },
                    topBarExtra = snapshot.searchBar?.let { bar ->
                        { MiuixSettingsSearchBar(searchBar = bar) }
                    },
                ) { page ->
                    if (fragment is SettingsAiFragment) {
                        MiuixAiSettingsPage(page, snapshot.sections)
                    } else if (about && activity != null) {
                        MiuixAboutPage(page, activity, snapshot.sections.flatMap { it.items })
                    } else {
                        MiuixPreferenceScreen(
                            sections = snapshot.sections,
                            page = page,
                            searchBar = snapshot.searchBar,
                            pageKey = snapshot.key,
                            onEditText = ::openTextDialog,
                        )
                    }
                }
            }
            dialogRequest?.let { request ->
                MiuixSettingsDialog(request, aiEditor = fragment is SettingsAiFragment) {
                    finishSettingsDialog(request)
                }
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
