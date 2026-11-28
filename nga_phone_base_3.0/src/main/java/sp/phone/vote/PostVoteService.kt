package sp.phone.vote

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.MutableLiveData
import com.justwent.androidnga.bu.UserManager
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleAccounts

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
    private val changes = MutableLiveData(0L)
    private var version = 0L
    private var owner: String? = null
    private var sessionPending = false
    private val observedAccounts = mutableListOf<ArticleAccount?>()
    private val settleSession = Runnable {
        // Each signal sees the previous *assigned* activeUser. Preserve these immutable snapshots
        // so A -> B -> A within one main turn cannot be collapsed into a spurious unchanged A.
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
        UserManager.getActiveIndexLiveData().observeForever { observeSession() }
        UserManager.getUserListLiveData().observeForever { observeSession() }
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

    private fun publish() { changes.value = ++version }

    fun observe(lifecycle: LifecycleOwner, onChange: Runnable) {
        changes.observe(lifecycle) { onChange.run() }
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
