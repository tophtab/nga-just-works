package gov.anzong.androidnga.update

import java.util.concurrent.atomic.AtomicBoolean

fun interface GithubUpdateRequest { fun cancel() }
fun interface GithubReleaseLoader { fun load(callback: (GithubRelease?) -> Unit): GithubUpdateRequest }
interface GithubSkippedTagStore { fun read(): String?; fun write(tag: String): Boolean }

enum class GithubUpdateFeedback { LATEST, CHECK_FAILED }

interface GithubUpdateHost {
    val canPresent: Boolean
    val hasBlockingDialog: Boolean
    fun show(release: GithubRelease): Boolean
    fun showFeedback(feedback: GithubUpdateFeedback) {}
}

/** Process-local idempotency so recreation or another tab cannot show one tag twice. */
class GithubShownTags {
    private val shown = LinkedHashSet<String>()
    private val reserved = HashSet<String>()
    private val active = HashSet<String>()
    @Synchronized fun contains(tag: String): Boolean = shown.contains(tag) || reserved.contains(tag)
    @Synchronized fun isActive(tag: String): Boolean = tag in active
    @Synchronized fun hasActive(): Boolean = active.isNotEmpty()
    @Synchronized fun reserve(tag: String): Boolean = if (tag in shown || !reserved.add(tag)) false else true
    @Synchronized fun commit(tag: String) { reserved.remove(tag); shown.add(tag); active.add(tag) }
    @Synchronized fun rollback(tag: String) { reserved.remove(tag) }
    @Synchronized fun remember(tag: String) { if (GithubStableVersion.parse(tag) != null) shown.add(tag) }
    @Synchronized fun activate(tag: String) { if (GithubStableVersion.parse(tag) != null) { shown.add(tag); active.add(tag) } }
    @Synchronized fun dismiss(tag: String) { if (GithubStableVersion.parse(tag) != null) { active.remove(tag); shown.add(tag) } }
}

/** Only the known local preview label may supply a stable comparison base. Remote tags stay strict. */
internal fun installedStableVersion(versionName: String): GithubStableVersion? {
    GithubStableVersion.parse(versionName)?.let { return it }
    if (versionName.length > 128) return null
    val preview = Regex("(.+)-debug\\.[1-9][0-9]*").matchEntire(versionName) ?: return null
    return GithubStableVersion.parse(preview.groupValues[1])
}

/** Activity-retained owner of automatic and user-initiated checks. */
class GithubUpdateController(
    installedVersion: String,
    private val loader: GithubReleaseLoader,
    private val store: GithubSkippedTagStore,
    private val shown: GithubShownTags,
    private val dispatch: ((() -> Unit) -> Unit) = { task -> task() },
    private val onChanged: () -> Unit = {},
) {
    private val installed = installedStableVersion(installedVersion)
    @Volatile private var _pending: GithubRelease? = null
    val pending: GithubRelease? get() = _pending
    @Volatile private var _loading = false
    val loading: Boolean get() = _loading
    @Volatile private var _autoEnabled = true
    val autoEnabled: Boolean get() = _autoEnabled
    private var autoAttempted = false
    private var autoTerminal = false
    private var closed = false
    private var generation = 0
    private var request: GithubUpdateRequest? = null
    private var requestIsManual = false
    private var requestIncludesAuto = false
    private var pendingIsManual = false
    private var restoredVisibleTag: String? = null
    private var feedback: GithubUpdateFeedback? = null

    /** Compatibility entry point for the original one-shot automatic check. */
    fun requestOnce() = requestAutomaticOnce()

    fun requestAutomaticOnce() {
        if (closed || !_autoEnabled || autoAttempted || autoTerminal || _loading || _pending != null || installed == null || restoredVisibleTag != null) return
        autoAttempted = true
        startRequest(isManual = false)
    }

    /** Manual checks are repeatable; duplicate taps join whichever request is already in flight. */
    fun requestManually() {
        if (closed) return
        if (_loading) {
            if (!requestIsManual) {
                // A user action takes ownership of a shared automatic request and its result.
                requestIsManual = true
                requestIncludesAuto = true
                _pending = null
                pendingIsManual = false
                feedback = null
                onChanged()
            }
            return
        }
        feedback = null
        _pending = null
        pendingIsManual = false
        if (installed == null) {
            feedback = GithubUpdateFeedback.CHECK_FAILED
            onChanged()
            return
        }
        startRequest(isManual = true)
    }

    /** Turning auto off cancels only auto-owned work and removes its unshown result. */
    fun setAutoEnabled(enabled: Boolean) {
        if (closed || _autoEnabled == enabled) return
        _autoEnabled = enabled
        if (!enabled) {
            if (_loading && !requestIsManual) {
                cancelCurrentRequest()
                // A cancelled network request did not complete this launch's one-shot check.
                autoAttempted = false
            }
            if (!pendingIsManual) _pending = null
        }
        onChanged()
    }

    private fun startRequest(isManual: Boolean) {
        _loading = true
        requestIsManual = isManual
        requestIncludesAuto = !isManual
        feedback = null
        val requestGeneration = ++generation
        onChanged()
        val delivered = AtomicBoolean(false)
        val handle = try {
            loader.load { release ->
                if (!delivered.compareAndSet(false, true)) return@load
                dispatch task@{
                    if (closed || requestGeneration != generation) return@task
                    _loading = false
                    request = null
                    val wasManual = requestIsManual
                    if (requestIncludesAuto) autoTerminal = true
                    requestIsManual = false
                    requestIncludesAuto = false
                    if (wasManual) {
                        if (release == null) {
                            feedback = GithubUpdateFeedback.CHECK_FAILED
                            _pending = null
                            pendingIsManual = false
                        } else if (installed != null && release.version > installed) {
                            // A copy is already visible: don't duplicate it or misreport it as latest.
                            if (shown.isActive(release.version.tag)) {
                                _pending = null
                                pendingIsManual = false
                            } else {
                                // Manual checks deliberately ignore persisted skip and shown history.
                                _pending = release
                                pendingIsManual = true
                            }
                        } else {
                            feedback = GithubUpdateFeedback.LATEST
                            _pending = null
                            pendingIsManual = false
                        }
                    } else {
                        _pending = release?.takeIf { candidate ->
                            installed != null && candidate.version > installed &&
                                candidate.version.tag != store.read() && !shown.contains(candidate.version.tag)
                        }
                        pendingIsManual = false
                    }
                    onChanged()
                }
            }
        } catch (_: Exception) {
            if (!closed && requestGeneration == generation) {
                _loading = false
                request = null
                val wasManual = requestIsManual
                if (requestIncludesAuto) autoTerminal = true
                requestIsManual = false
                requestIncludesAuto = false
                if (wasManual) feedback = GithubUpdateFeedback.CHECK_FAILED
                onChanged()
            }
            return
        }
        if (_loading && requestGeneration == generation && !delivered.get() && !closed) {
            request = handle
        }
    }

    private fun cancelCurrentRequest() {
        generation++
        _loading = false
        requestIsManual = false
        requestIncludesAuto = false
        val current = request
        request = null
        current?.cancel()
    }

    fun present(host: GithubUpdateHost): Boolean {
        val release = _pending ?: return false
        if (closed || !host.canPresent || host.hasBlockingDialog || shown.hasActive()) return false
        val manual = pendingIsManual
        if (!manual && !shown.reserve(release.version.tag)) return false
        val rendered = try { host.show(release) } catch (_: RuntimeException) { false }
        if (!rendered) {
            if (!manual) shown.rollback(release.version.tag)
            return false
        }
        if (!manual) shown.commit(release.version.tag) else shown.activate(release.version.tag)
        _pending = null
        pendingIsManual = false
        onChanged()
        return true
    }

    /** Consume a terminal manual result only after the currently resumed host displays it. */
    fun takeFeedback(): GithubUpdateFeedback? = feedback.also { feedback = null }

    fun skip(tag: String): Boolean {
        if (GithubStableVersion.parse(tag) == null || (_pending?.version?.tag != tag && !shown.contains(tag))) return false
        return try {
            if (!store.write(tag)) false else { _pending = null; pendingIsManual = false; onChanged(); true }
        } catch (_: Exception) { false }
    }

    fun rememberVisible(tag: String) {
        if (GithubStableVersion.parse(tag) == null) return
        restoredVisibleTag = tag
        shown.activate(tag)
        if (_pending?.version?.tag == tag) {
            _pending = null
            pendingIsManual = false
        }
        autoTerminal = true
    }

    fun close() {
        if (closed) return
        closed = true
        _pending = null
        _loading = false
        val current = request
        request = null
        current?.cancel()
    }
}
