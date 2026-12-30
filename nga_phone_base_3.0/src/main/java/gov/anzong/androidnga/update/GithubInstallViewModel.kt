package gov.anzong.androidnga.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

internal enum class InstallPhase {
    NOTES, DOWNLOADING, CHECKING, READY, BROWSER_READY, SETTINGS, DENIED, HANDED_OFF,
    NETWORK_ERROR, INVALID_APK, STORAGE_ERROR, LAUNCH_ERROR;

    val transferring get() = this == DOWNLOADING || this == CHECKING
    val busy get() = transferring || this == READY || this == BROWSER_READY || this == SETTINGS
}

internal data class InstallUi(val phase: InstallPhase, val progress: ApkProgress? = null)

internal fun InstallPhase.continueOnDismiss(explicitCancel: Boolean) =
    !explicitCancel && (transferring || this == InstallPhase.READY || this == InstallPhase.BROWSER_READY)

internal class GithubInstallViewModel(val session: GithubInstallSession) : ViewModel() {
    var detached = false
        private set

    /** A passive close can race the final transfer callback. Keep pending launches too. */
    fun leave(explicitCancel: Boolean): GithubInstallSession? {
        if (detached) return null
        detached = true
        if (session.ui.value.phase.continueOnDismiss(explicitCancel)) return session
        session.close()
        return null
    }

    override fun onCleared() {
        leave(explicitCancel = true)
    }

    companion object {
        private const val LAST_HOST = "last_verified_download_host"

        fun factory(app: Context, release: GithubRelease) = viewModelFactory {
            initializer {
                val saved = createSavedStateHandle()
                val pending = BackgroundUpdate.reclaim(release, saved)
                if (pending != null) return@initializer GithubInstallViewModel(pending)
                val preferences = app.getSharedPreferences("github_updater", Context.MODE_PRIVATE)
                val downloader = GithubApkDownloader(
                    directory = { File(app.cacheDir, "github-updates") },
                    accepts = { file, target -> acceptsUpdate(app, file, target) },
                    preferredHost = { preferences.getString(LAST_HOST, null) },
                    rememberHost = { host -> preferences.edit { putString(LAST_HOST, host) } },
                )
                GithubInstallViewModel(GithubInstallSession(saved, release, downloader))
            }
        }
    }
}

/** Owned by the sheet until minimized. Never holds an Activity, Fragment or view. */
internal class GithubInstallSession(
    private var saved: SavedStateHandle,
    val release: GithubRelease,
    private val downloader: GithubApkDownloader,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    // Keep only the verified basename and permission state when a fresh sheet takes over.
    fun moveTo(target: SavedStateHandle) {
        val file = saved.get<String>(FILE)
        if (file == null) target.remove<String>(FILE) else target[FILE] = file
        target[AWAITING_PERMISSION] = saved.get<Boolean>(AWAITING_PERMISSION) == true
        saved = target
    }

    private val state = MutableStateFlow(InstallUi(when {
        saved.get<Boolean>(AWAITING_PERMISSION) == true -> InstallPhase.SETTINGS
        saved.contains(FILE) -> InstallPhase.HANDED_OFF
        else -> InstallPhase.NOTES
    }))
    val ui = state.asStateFlow()
    private var verified: File? = null
    private var closed = false
    private var transfer: Job? = null
    private val progressLock = Any()

    fun start() {
        if (closed || state.value.phase.busy) return
        begin(saved[FILE], null)
    }

    /** A selection only replaces the active request, not the sheet, permission flow or session. */
    fun selectSource(source: GithubDownloadSource) {
        synchronized(progressLock) {
            val current = state.value
            if (closed || current.phase != InstallPhase.DOWNLOADING || current.progress == null) return
            // Every explicit choice restarts the transfer, even if the host is unchanged.
            transfer?.cancel()
            begin(null, source)
        }
    }

    private fun begin(cached: String?, source: GithubDownloadSource?) {
        state.value = if (cached != null) InstallUi(InstallPhase.CHECKING)
            else InstallUi(InstallPhase.DOWNLOADING, source?.let { ApkProgress(it.host, total = release.apkSize) })
        transfer = scope.launch {
            val result = suspendRunCatching {
                downloader.obtain(release, cached, firstSource = source, progress = { sample ->
                    // OkHttp can finish an in-flight read after cancel(). Do not publish its stale bytes.
                    synchronized(progressLock) {
                        if (isActive) state.value = if (sample == null) InstallUi(InstallPhase.CHECKING)
                            else InstallUi(InstallPhase.DOWNLOADING, sample)
                    }
                })
            }
            if (!isActive || closed) return@launch
            val file = result.getOrElse { error ->
                saved.remove<String>(FILE)
                state.value = InstallUi(when (error) {
                    is GithubSourcesExhausted -> InstallPhase.BROWSER_READY
                    is InvalidApk -> InstallPhase.INVALID_APK
                    is UpdateStorageError -> InstallPhase.STORAGE_ERROR
                    else -> InstallPhase.NETWORK_ERROR
                })
                return@launch
            }
            saved[FILE] = file.name
            verified = file
            state.value = InstallUi(InstallPhase.READY)
        }
    }

    /** Consume before launching: neither a repeated emission nor returning from the installer may replay it. */
    fun takeReady(allowed: Boolean): File? {
        if (closed || state.value.phase != InstallPhase.READY) return null
        val file = verified ?: return null
        verified = null
        saved[AWAITING_PERMISSION] = !allowed
        state.value = InstallUi(if (allowed) InstallPhase.HANDED_OFF else InstallPhase.SETTINGS)
        return file
    }

    /** Only exhaustion of the allowlisted sources can hand off the original, parsed asset URL. */
    fun takeBrowserUrl(): String? {
        if (closed || state.value.phase != InstallPhase.BROWSER_READY) return null
        state.value = InstallUi(InstallPhase.NETWORK_ERROR)
        return release.apkUrl
    }

    fun returnedFromSettings(allowed: Boolean) {
        if (closed || state.value.phase != InstallPhase.SETTINGS) return
        saved[AWAITING_PERMISSION] = false
        state.value = InstallUi(InstallPhase.DENIED)
        if (allowed) start() // Revalidate the private file, never trust a result code or a saved path.
    }

    fun launchFailed() {
        saved[AWAITING_PERMISSION] = false
        state.value = InstallUi(InstallPhase.LAUNCH_ERROR)
    }

    fun close() {
        closed = true
        scope.cancel()
    }

    private companion object {
        const val FILE = "verified_update_apk"
        const val AWAITING_PERMISSION = "update_settings_open"
    }
}

private const val RELEASE_ID = "com.github.tophtab.ngajustworks"

@Suppress("DEPRECATION")
internal fun acceptsUpdate(context: Context, file: File, release: GithubRelease): Boolean {
    val pm = context.packageManager
    // Android checks signing compatibility when the user confirms the update.
    val archive = pm.getPackageArchiveInfo(file.path, 0) ?: return false
    val installed = pm.getPackageInfo(context.packageName, 0)
    return archive.packageName == RELEASE_ID && archive.versionName == release.version.tag &&
        archive.longVersionCode > installed.longVersionCode
}

internal fun packageInstallIntent(uri: Uri): Intent =
    Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
        .addCategory(Intent.CATEGORY_DEFAULT)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

internal fun updateIntent(context: Context, file: File, allowed: Boolean): Intent {
    if (!allowed) return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
    val uri = FileProvider.getUriForFile(context, context.packageName, file)
    return packageInstallIntent(uri)
}
