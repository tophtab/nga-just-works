package gov.anzong.androidnga.clipboard

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.DialogInterface
import android.content.Intent
import android.view.ViewTreeObserver
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.fragment.app.FragmentManager
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.BaseActivity
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.navigation.NgaDeepLinkParser
import gov.anzong.androidnga.navigation.NgaRoute
import gov.anzong.androidnga.navigation.NgaRouteDispatcher
import sp.phone.param.ArticleLinkParser

/** Reads one user-visible, single-item plain-text clip only after an app foreground entry. */
internal object ClipboardNgaLinkPolicy {
    private const val MAX_URL_LENGTH = 4096

    fun shouldInspect(action: String?, hasData: Boolean): Boolean =
        !hasData || action == Intent.ACTION_MAIN

    fun routeFromClip(clip: ClipData?, enabled: Boolean): NgaRoute? {
        if (!enabled || clip == null || clip.itemCount != 1 ||
            !clip.description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)
        ) return null
        val raw = clip.getItemAt(0).text ?: return null
        if (raw.length !in 1..MAX_URL_LENGTH || '\n' in raw || '\r' in raw) return null
        val value = raw.toString().trim()
        val route = NgaDeepLinkParser.parse(value) ?: return null
        // Do not accept conflicting or negative post IDs from the more permissive web parser.
        if (route is NgaRoute.ArticleReader && ArticleLinkParser.parse(value) == null) return null
        return route
    }
}

/** Configuration changes and internal navigation keep the same foreground session. */
internal class ClipboardForegroundEntryGate {
    private var startedActivities = 0
    private var foreground = false
    private var pending = false
    private var generation = 0L

    val pendingEntry: Long? get() = generation.takeIf { pending }

    fun activityStarted(): Boolean {
        val newEntry = startedActivities == 0 && !foreground
        startedActivities++
        if (newEntry) {
            foreground = true
            pending = true
            generation++
        }
        return newEntry
    }

    fun activityStopped(changingConfigurations: Boolean): Boolean {
        if (startedActivities > 0) startedActivities--
        if (startedActivities != 0 || changingConfigurations) return false
        foreground = false
        pending = false
        return true
    }

    fun claimEntry(): Long? {
        if (!pending) return null
        pending = false
        return generation
    }

    fun isCurrentForegroundEntry(entry: Long): Boolean = foreground && generation == entry
}

/** Arm only the resumed window; never listen for changes to clipboard contents. */
internal class ClipboardNgaLinkPromptController : Application.ActivityLifecycleCallbacks {
    private val gate = ClipboardForegroundEntryGate()
    private val waiting = mutableMapOf<BaseActivity, FocusCheck>()
    private var prompt: AlertDialog? = null
    private var promptOwner: BaseActivity? = null

    private fun enabled() = PreferenceUtils.getData(
        PreferenceKey.KEY_CLIPBOARD_NGA_LINK, PreferenceKey.DEFAULT_CLIPBOARD_NGA_LINK,
    )

    override fun onActivityStarted(activity: Activity) {
        gate.activityStarted()
    }

    override fun onActivityResumed(activity: Activity) {
        val entry = gate.pendingEntry ?: return
        if (activity !is BaseActivity || activity in waiting) return
        if (activity is MainActivity && activity.showingWelcome) {
            consume(entry)
            return
        }
        if (!eligibleIntent(activity) || !enabled()) {
            consume(entry)
            return
        }
        val check = FocusCheck(activity, entry)
        waiting[activity] = check
        check.attach()
    }

    override fun onActivityPaused(activity: Activity) {
        if (activity is BaseActivity) waiting.remove(activity)?.detach()
    }

    override fun onActivityStopped(activity: Activity) {
        if (gate.activityStopped(activity.isChangingConfigurations)) clearChecks()
        release(activity)
    }

    override fun onActivityDestroyed(activity: Activity) = release(activity)
    override fun onActivityCreated(activity: Activity, state: android.os.Bundle?) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit

    private fun release(activity: Activity) {
        if (activity is BaseActivity) waiting.remove(activity)?.detach()
        if (promptOwner === activity) {
            promptOwner = null
            prompt?.dismiss()
            prompt = null
        }
    }

    private fun eligibleIntent(activity: Activity) =
        ClipboardNgaLinkPolicy.shouldInspect(activity.intent?.action, activity.intent?.data != null)

    private fun consume(entry: Long) {
        if (gate.pendingEntry != entry) return
        gate.claimEntry()
        clearChecks()
    }

    private fun clearChecks() {
        waiting.values.forEach { it.detach() }
        waiting.clear()
    }

    private inner class FocusCheck(private val activity: BaseActivity, private val entry: Long) :
        FragmentManager.FragmentLifecycleCallbacks(), ViewTreeObserver.OnWindowFocusChangeListener, Runnable {
        private val decor = activity.window.decorView
        private val manager = activity.supportFragmentManager
        private var deferred = false

        fun attach() {
            decor.viewTreeObserver.addOnWindowFocusChangeListener(this)
            if (decor.hasWindowFocus()) schedule()
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            if (hasFocus) schedule()
        }

        override fun onFragmentDetached(fm: FragmentManager, f: Fragment) = schedule()

        private fun schedule() {
            decor.removeCallbacks(this)
            decor.post(this)
        }

        override fun run() {
            if (waiting[activity] !== this || gate.pendingEntry != entry || !resumed(activity) ||
                !decor.hasWindowFocus() || manager.isStateSaved
            ) return
            if (!eligibleIntent(activity) || !enabled()) {
                consume(entry)
                return
            }
            // Wait for a startup sheet to leave before reading. No raw text or pending route
            // survives a host switch, and a transient focus loss leaves this check armed.
            if (hasBlockingDialog(manager)) {
                if (!deferred) {
                    deferred = true
                    manager.registerFragmentLifecycleCallbacks(this, true)
                }
                return
            }
            consume(entry)
            val clipboard = activity.getSystemService(ClipboardManager::class.java) ?: return
            val clip = try {
                clipboard.primaryClip
            } catch (_: SecurityException) {
                return // Some ROMs deny clipboard access even with window focus.
            }
            val route = ClipboardNgaLinkPolicy.routeFromClip(clip, enabled = true) ?: return
            present(activity, route, entry)
        }

        fun detach() {
            decor.removeCallbacks(this)
            if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnWindowFocusChangeListener(this)
            if (deferred) manager.unregisterFragmentLifecycleCallbacks(this)
        }
    }

    private fun resumed(activity: BaseActivity) = !activity.isFinishing && !activity.isDestroyed &&
        activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private fun hasBlockingDialog(manager: FragmentManager): Boolean = manager.fragments.any { fragment ->
        fragment.isAdded && (fragment is DialogFragment || hasBlockingDialog(fragment.childFragmentManager))
    }

    private fun present(activity: BaseActivity, route: NgaRoute, entry: Long) {
        val positive = DialogInterface.OnClickListener { _, _ ->
            if (gate.isCurrentForegroundEntry(entry) && resumed(activity) && enabled() &&
                eligibleIntent(activity) && !activity.supportFragmentManager.isStateSaved
            ) NgaRouteDispatcher.open(activity, route)
        }
        val host = activity.supportFragmentManager.fragments.firstOrNull { it.isAdded && it.view != null }
        if (host != null && MiuixConfirmationDialogs.show(
                fragment = host, owner = activity,
                title = activity.getString(R.string.clipboard_nga_link_dialog_title),
                message = activity.getString(R.string.clipboard_nga_link_dialog_message),
                positiveText = activity.getString(R.string.clipboard_nga_link_open),
                negativeText = activity.getString(R.string.clipboard_nga_link_cancel),
                positive = positive, negative = null,
            )
        ) return
        promptOwner = activity
        prompt = AlertDialog.Builder(activity)
            .setTitle(R.string.clipboard_nga_link_dialog_title)
            .setMessage(R.string.clipboard_nga_link_dialog_message)
            .setNegativeButton(R.string.clipboard_nga_link_cancel, null)
            .setPositiveButton(R.string.clipboard_nga_link_open, positive)
            .setOnDismissListener { dialog ->
                if (prompt === dialog) {
                    prompt = null
                    promptOwner = null
                }
            }
            .show()
    }
}
