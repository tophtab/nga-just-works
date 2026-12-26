package gov.anzong.androidnga.update

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import gov.anzong.androidnga.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Track resumed windows from app startup, even when no update is in flight. */
internal class UpdateForegroundHosts<T : Any> {
    private val resumed = LinkedHashSet<T>()
    fun onResumed(host: T) { resumed.remove(host); resumed.add(host) }
    fun onPaused(host: T): Boolean {
        val latest = resumed.lastOrNull() === host
        resumed.remove(host)
        return latest
    }

    fun isLatest(host: T): Boolean = resumed.lastOrNull() === host

    fun latest(isGone: (T) -> Boolean): T? {
        val value = resumed.lastOrNull { !isGone(it) }
        resumed.removeAll(isGone)
        return value
    }
}

internal class UpdateSettingsReturnOwner<T : Any> {
    var current: T? = null
        private set
    fun begin(owner: T) { current = owner }
    fun claim(owner: T): Boolean = (current === owner).also { if (it) current = null }
    fun clear(owner: T): Boolean = claim(owner)
}

internal object BackgroundUpdate : Application.ActivityLifecycleCallbacks {
    private var current: GithubInstallSession? = null
    // In split screen, closing the latest pane need not resume the other pane again.
    private val resumed = UpdateForegroundHosts<FragmentActivity>()
    private var delivery: Job? = null
    private val settingsOwner = UpdateSettingsReturnOwner<UpdateSettingsOwner>()
    val release get() = current?.release

    fun canAttach(candidate: GithubRelease): Boolean {
        if (settingsOwner.current != null) return false
        val active = release ?: return true
        return active.apkUrl == candidate.apkUrl && active.apkSize == candidate.apkSize &&
            active.apkDigest == candidate.apkDigest
    }

    fun keep(host: FragmentActivity, session: GithubInstallSession) {
        if (current != null) {
            // An older restored sheet cannot replace a different live transfer.
            if (current !== session) session.close()
            return
        }
        current = session
        if (session.ui.value.phase.transferring) {
            Toast.makeText(host, R.string.github_updater_background_download, Toast.LENGTH_SHORT).show()
        }
        if (host.lifecycle.currentState == Lifecycle.State.RESUMED) observe(host)
        else resumeRemainingHost()
    }

    fun reclaim(release: GithubRelease, saved: SavedStateHandle): GithubInstallSession? {
        val session = current ?: return null
        if (!canAttach(release)) return null
        releaseOwner()
        session.moveTo(saved)
        return session
    }

    private fun releaseOwner() {
        current = null
        settingsOwner.current?.let { settingsOwner.clear(it) }
        delivery?.cancel()
        delivery = null
    }

    private fun resumeRemainingHost() {
        resumed.latest { it.isFinishing || it.isDestroyed }?.let(::observe)
    }

    private fun observe(host: FragmentActivity) {
        resumed.onResumed(host)
        val session = current ?: return
        val owner = settingsOwner.current
        if (owner != null && owner !== host.settingsOwner) return
        delivery?.cancel()
        // Dispatch after resume/dismiss callbacks and after assigning the cancellable job.
        delivery = host.lifecycleScope.launch(Dispatchers.Main) {
            host.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val presenter = AndroidUpdateHost(host)
                if (current !== session || !presenter.canPresent) return@repeatOnLifecycle
                if (owner != null) {
                    if (!settingsOwner.claim(owner)) return@repeatOnLifecycle
                    session.returnedFromSettings(host.canInstallUpdate())
                }
                val phase = session.ui.first { !it.phase.transferring }.phase
                if (current !== session || !resumed.isLatest(host) || !presenter.canPresent) return@repeatOnLifecycle
                when (phase) {
                    InstallPhase.READY -> {
                        // Reuse the sheet's saved-state / result launcher for a first-time permission grant.
                        // If another modal prevents attaching it, still handle the system return on resume.
                        if (!host.canInstallUpdate()) {
                            presenter.show(session.release)
                            if (current !== session) return@repeatOnLifecycle
                        }
                        session.launchInstaller(host) {
                            val requester = host.settingsOwner
                            settingsOwner.begin(requester)
                            host.startActivity(it)
                        }
                        if (session.ui.value.phase == InstallPhase.SETTINGS) return@repeatOnLifecycle
                        if (session.ui.value.phase == InstallPhase.LAUNCH_ERROR) host.notify(R.string.github_updater_launch_error)
                    }
                    InstallPhase.BROWSER_READY -> session.launchBrowser(host)
                    InstallPhase.INVALID_APK -> host.notify(R.string.github_updater_invalid_apk)
                    InstallPhase.STORAGE_ERROR -> host.notify(R.string.github_updater_storage_error)
                    InstallPhase.DENIED -> host.notify(R.string.github_updater_permission)
                    else -> host.notify(R.string.github_updater_download_error)
                }
                releaseOwner()
                session.close()
            }
        }
    }

    private fun Activity.notify(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onActivityResumed(activity: Activity) {
        if (activity is FragmentActivity) observe(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        if (activity !is FragmentActivity) return
        val wasLatest = resumed.onPaused(activity)
        if (!wasLatest) return
        delivery?.cancel()
        delivery = null
        if (current != null && settingsOwner.current == null) resumeRemainingHost()
    }

    // A real finish (not rotation) cannot deliver a settings result. Do not strand this transfer.
    fun settingsOwnerCleared(owner: UpdateSettingsOwner) {
        if (!settingsOwner.clear(owner)) return
        val session = current ?: return
        session.returnedFromSettings(owner.getApplication<Application>().canInstallUpdate())
        resumeRemainingHost()
    }

    override fun onActivityDestroyed(activity: Activity) = onActivityPaused(activity)
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}

// Only the pane that requested permission can complete a pending settings round-trip.
// Its ViewModel survives recreation without keeping the paused Activity alive.
internal class UpdateSettingsOwner(application: Application) : AndroidViewModel(application) {
    override fun onCleared() = BackgroundUpdate.settingsOwnerCleared(this)
}

private val FragmentActivity.settingsOwner get() = ViewModelProvider(this)[UpdateSettingsOwner::class.java]

internal fun Context.canInstallUpdate() = try {
    packageManager.canRequestPackageInstalls()
} catch (_: SecurityException) {
    false
}

internal fun GithubInstallSession.launchInstaller(host: Activity, requestPermission: (Intent) -> Unit) {
    val allowed = host.canInstallUpdate()
    val file = takeReady(allowed) ?: return
    try {
        val intent = updateIntent(host, file, allowed)
        if (allowed) host.startActivity(intent) else requestPermission(intent)
    } catch (e: RuntimeException) {
        if (e !is ActivityNotFoundException && e !is SecurityException && e !is IllegalArgumentException) throw e
        launchFailed()
    }
}

internal fun GithubInstallSession.launchBrowser(host: Activity): Boolean {
    val url = takeBrowserUrl() ?: return false
    Toast.makeText(host, R.string.github_updater_browser_download, Toast.LENGTH_LONG).show()
    // Resolve a browser, not GitHub deep links. Only pass the original official asset URL.
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).apply {
        selector = Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    }
    return host.launchUpdateLink(intent)
}

internal fun Activity.launchUpdateLink(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: RuntimeException) {
    if (e !is ActivityNotFoundException && e !is SecurityException) throw e
    Toast.makeText(this, R.string.github_updater_open_failed, Toast.LENGTH_SHORT).show()
    false
}
