package sp.phone.vote

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.justwent.androidnga.bu.UserManager
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleAccounts
import java.util.concurrent.CopyOnWriteArrayList

/** App-scoped persistence/single-flight; views only observe choice changes for their own lifetime. */
class PostVoteService private constructor(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("post-vote-v1", Context.MODE_PRIVATE)
    private val repository = PostVoteRepository(object : PostVoteRepository.Store {
        override fun get(key: String): Int? = try {
            if (preferences.contains(key)) preferences.getInt(key, 0) else null
        } catch (_: ClassCastException) {
            null
        }

        override fun put(key: String, choice: Int) {
            require(choice in -1..1)
            preferences.edit().putInt(key, choice).apply()
        }
    })
    private val main = Handler(Looper.getMainLooper())
    private val changeListeners = CopyOnWriteArrayList<(Long) -> Unit>()
    private var version = 0L
    private var owner: String? = null
    private var sessionPending = false
    private val observedAccounts = mutableListOf<ArticleAccount?>()
    private val settleSession = Runnable {
        // Preserve each immutable snapshot so A -> B -> A within one main turn
        // cannot be collapsed into a spurious unchanged A.
        observedAccounts.forEach(::adoptAccount)
        observedAccounts.clear()
        adoptAccount(captureAccount())
        sessionPending = false
        publish()
    }

    init {
        refreshSession()
        // A notification is not a session change: reselecting an index and editing another account
        // also emit. Read the final activeUser after assignment; only different owner/Cookie advance.
        UserManager.observeActiveIndex { observeSession() }
        UserManager.observeUserList { observeSession() }
    }

    private fun observeSession() {
        observedAccounts.add(captureAccount())
        sessionPending = true
        main.removeCallbacks(settleSession)
        main.post(settleSession)
    }

    private fun captureAccount(): ArticleAccount? = runCatching { ArticleAccounts.capture() }.getOrNull()
        ?.takeUnless { it.owner == "guest" }

    private fun adoptAccount(account: ArticleAccount?) {
        owner = account?.owner
        // Snapshot/validation is shared with thread reads; no Cookie or fingerprint is persisted.
        repository.setAccount(account?.let { PostVoteRepository.Account(it.owner, it.cookieHeader()) })
    }

    private fun refreshSession() {
        if (!sessionPending) adoptAccount(captureAccount())
    }

    private fun publish() {
        val nextVersion = ++version
        for (listener in changeListeners) {
            listener(nextVersion)
        }
    }

    fun observe(lifecycle: LifecycleOwner, onChange: Runnable) {
        val hostLifecycle = lifecycle.lifecycle
        if (hostLifecycle.currentState == Lifecycle.State.DESTROYED) return
        var lastDelivered = -1L
        fun deliverIfNeeded(current: Long) {
            if (current != lastDelivered && hostLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                lastDelivered = current
                onChange.run()
            }
        }
        val listener: (Long) -> Unit = { current -> deliverIfNeeded(current) }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> deliverIfNeeded(version)
                Lifecycle.Event.ON_DESTROY -> {
                    changeListeners.remove(listener)
                }
                else -> Unit
            }
        }
        changeListeners.add(listener)
        hostLifecycle.addObserver(lifecycleObserver)
        deliverIfNeeded(version)
    }

    fun merge(rows: List<ThreadRowInfo>?): List<ThreadRowInfo> {
        refreshSession()
        return PostVoteRows.merge(repository, owner, rows)
    }

    fun begin(row: ThreadRowInfo, command: Int): PostVoteRepository.Request? {
        if (sessionPending) return null
        refreshSession()
        val request = repository.begin(PostVoteRows.key(owner, row), command) ?: return null
        PostVoteRows.optimistic(row, request)
        publish()
        return request
    }

    fun interface Completion {
        fun onComplete(result: PostVoteRepository.Result?)
    }

    fun complete(request: PostVoteRepository.Request, delta: Int?, completion: Completion) {
        if (sessionPending) {
            // A callback can run inside the raw index notification, before activeUser assignment.
            // Queue it instead of discarding a valid success or authorizing it against the old user.
            main.post { complete(request, delta, completion) }
            return
        }
        // Also catches credential changes which arrived without an index event.
        refreshSession()
        val result = repository.complete(request, delta)
        if (result != null) publish()
        completion.onComplete(result)
    }

    companion object {
        @Volatile private var instance: PostVoteService? = null
        @JvmStatic fun get(context: Context): PostVoteService = instance ?: synchronized(this) {
            instance ?: PostVoteService(context).also { instance = it }
        }
    }
}
