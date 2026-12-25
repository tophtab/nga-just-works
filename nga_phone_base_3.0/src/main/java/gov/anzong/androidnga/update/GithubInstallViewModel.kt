package gov.anzong.androidnga.update

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okio.ByteString.Companion.toByteString
import java.io.File

internal enum class InstallPhase {
    NOTES, DOWNLOADING, CHECKING, READY, BROWSER_READY, SETTINGS, DENIED, HANDED_OFF,
    NETWORK_ERROR, INVALID_APK, STORAGE_ERROR, LAUNCH_ERROR;

    val busy get() = this == DOWNLOADING || this == CHECKING || this == READY || this == BROWSER_READY || this == SETTINGS
}

internal data class InstallUi(val phase: InstallPhase, val progress: ApkProgress? = null)

/** One dialog owns one download. Only the verified cache basename survives a process restart. */
internal class GithubInstallViewModel(
    private val saved: SavedStateHandle,
    private val release: GithubRelease,
    private val downloader: GithubApkDownloader,
) : ViewModel() {
    private val state = MutableStateFlow(InstallUi(when {
        saved.get<Boolean>(AWAITING_PERMISSION) == true -> InstallPhase.SETTINGS
        saved.contains(FILE) -> InstallPhase.HANDED_OFF
        else -> InstallPhase.NOTES
    }))
    val ui = state.asStateFlow()
    private var work: Job? = null
    private var verified: File? = null
    private var closed = false

    fun start() {
        if (closed || state.value.phase.busy) return
        val cached = saved.get<String>(FILE)
        state.value = InstallUi(if (cached == null) InstallPhase.DOWNLOADING else InstallPhase.CHECKING)
        work = viewModelScope.launch {
            val result = suspendRunCatching {
                downloader.obtain(release, cached) { sample ->
                    if (isActive) state.value = if (sample == null) InstallUi(InstallPhase.CHECKING)
                        else InstallUi(InstallPhase.DOWNLOADING, sample)
                }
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
        work?.cancel()
    }

    companion object {
        private const val LAST_HOST = "last_verified_download_host"
        private const val FILE = "verified_update_apk"
        private const val AWAITING_PERMISSION = "update_settings_open"

        fun factory(app: Context, release: GithubRelease) = viewModelFactory {
            initializer {
                val preferences = app.getSharedPreferences("github_updater", Context.MODE_PRIVATE)
                GithubInstallViewModel(createSavedStateHandle(), release, GithubApkDownloader(
                    directory = { File(app.cacheDir, "github-updates") },
                    accepts = { file, target -> acceptsUpdate(app, file, target) },
                    preferredHost = { preferences.getString(LAST_HOST, null) },
                    rememberHost = { host -> preferences.edit { putString(LAST_HOST, host) } },
                ))
            }
        }
    }
}

private const val RELEASE_ID = "com.github.tophtab.ngajustworks"
// Debug has a separate applicationId and certificate. Trust only the public upstream release signer there.
private const val UPSTREAM_CERT = "e944475ac92ee7ab99c1da790dc1bbda4332db1c3c332033f32693cc9b53993c"

@Suppress("DEPRECATION")
internal fun acceptsUpdate(context: Context, file: File, release: GithubRelease): Boolean {
    val pm = context.packageManager
    val archive = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return false
    val signer = archive.signingInfo?.apkContentsSigners?.singleOrNull()?.toByteArray() ?: return false
    val installed = pm.getPackageInfo(context.packageName, 0)
    if (archive.packageName != RELEASE_ID || archive.versionName != release.version.tag ||
        archive.longVersionCode <= installed.longVersionCode) return false
    return if (context.packageName == RELEASE_ID) {
        pm.hasSigningCertificate(RELEASE_ID, signer, PackageManager.CERT_INPUT_RAW_X509)
    } else {
        context.packageName == "$RELEASE_ID.debug" && signer.toByteString().sha256().hex() == UPSTREAM_CERT
    }
}

internal fun updateIntent(context: Context, file: File, allowed: Boolean): Intent {
    if (!allowed) return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
    val uri = FileProvider.getUriForFile(context, context.packageName, file)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Never hand the read grant to a third-party APK viewer or a generic file manager.
    val pm = context.packageManager
    val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
    val target = pm.queryIntentActivities(intent, flags).firstOrNull {
        it.activityInfo.exported && pm.checkPermission(Manifest.permission.INSTALL_PACKAGES,
            it.activityInfo.packageName) == PackageManager.PERMISSION_GRANTED
    }?.activityInfo ?: throw ActivityNotFoundException()
    return intent.setClassName(target.packageName, target.name)
}
