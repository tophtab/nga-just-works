package sp.phone.task

import android.os.Handler
import android.os.Looper
import android.os.Parcel
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.http.OnHttpCallBack
import sp.phone.common.User
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.SubBoard
import java.lang.ref.WeakReference
import java.util.Objects

/** Main-thread, process-local single-write owner, not an Android service or persistent queue. */
object SubBoardSubscriptionOperations {

    fun interface Observer {
        fun onSubscriptionsChanged(saved: Boolean)
    }

    /** Immutable account identity. Credentials stay in memory, never in results or logs. */
    class Session internal constructor(
        internal val epoch: Long,
        internal val selected: Boolean,
        internal val uid: String?,
        internal val cid: String?,
    ) {
        fun resultToken(): String = epoch.toString()

        override fun toString(): String = "SubBoardSubscriptionSession(redacted)"
    }

    /** No bean, request, view, fragment, activity or callback in an entry. */
    private class Entry(var confirmed: Boolean) {
        var target: Boolean = confirmed
        var token: SubBoardSubscriptionState.Change? = null
    }

    private class Key(
        val session: Session?,
        val parent: Int,
        board: SubBoard,
    ) {
        val type: Int = board.type
        val fid: Int = board.fid
        val stid: Int = board.stid
        val tid: String? = board.tidStr
        val parentFid: String? = board.parentFidStr

        override fun equals(other: Any?): Boolean {
            if (other !is Key) return false
            return session === other.session && parent == other.parent && type == other.type &&
                fid == other.fid && stid == other.stid && tid == other.tid &&
                parentFid == other.parentFid
        }

        override fun hashCode(): Int =
            Objects.hash(System.identityHashCode(session), parent, type, fid, stid, tid, parentFid)
    }

    private class Registration(
        val session: Session?,
        val parent: Int,
        observer: Observer?,
    ) {
        val observer: WeakReference<Observer?> = WeakReference(observer)
    }

    private val entries = HashMap<Key, Entry>()
    private val observers = ArrayList<Registration>()
    private val main = Handler(Looper.getMainLooper())
    private var current: Session? = null
    private var epoch: Long = 0
    private var observingAccounts = false
    private var indexInitialized = false
    private var usersInitialized = false
    private var reconciliationPosted = false

    @JvmStatic
    fun session(): Session = captureSession()

    @JvmStatic
    fun isCurrent(session: Session?): Boolean = session != null && captureSession() === session

    private fun sameAccount(session: Session?, user: User?, selected: Boolean): Boolean =
        session != null && session.selected == selected &&
            session.uid == user?.userId &&
            session.cid == user?.cid

    private fun captureSession(): Session {
        val manager = UserManagerImpl.getInstance()
        val user = manager.activeUser
        val selected = user != null || manager.userSize > 0
        val existing = current
        if (existing == null || existing.epoch != epoch || !sameAccount(existing, user, selected)) {
            if (existing != null && existing.epoch == epoch) retireSession()
            current = Session(epoch, selected, user?.userId, user?.cid)
        }
        if (!observingAccounts) {
            observingAccounts = true
            UserManager.getActiveIndexLiveData().observeForever {
                if (!indexInitialized) {
                    indexInitialized = true
                    return@observeForever
                }
                // setActiveIndex emits BEFORE activeUser assignment: fence immediately, including
                // A -> B -> A within one main-loop turn, not just the eventual account snapshot.
                retireSession()
                reconcileAfterAssignment()
            }
            UserManager.getUserListLiveData().observeForever { users ->
                if (!usersInitialized) {
                    usersInitialized = true
                    return@observeForever
                }
                val index = UserManager.getActiveIndex()
                val selectedUser = if (users != null && index >= 0 && index < users.size) users[index] else null
                if (!sameAccount(current, selectedUser, selectedUser != null || !users.isNullOrEmpty())) {
                    retireSession()
                }
                reconcileAfterAssignment()
            }
        }
        return current!!
    }

    private fun retireSession() {
        epoch++
        // Retire masks/confirmed overlays. Actual requests finish once, but old callbacks cannot
        // publish under a new epoch, even if that epoch has the same UID/CID again.
        entries.clear()
    }

    private fun reconcileAfterAssignment() {
        if (reconciliationPosted) return
        reconciliationPosted = true
        main.post {
            reconciliationPosted = false
            captureSession()
            // Single posted convergence after the setter, not timer polling or network retry.
            for (registration in ArrayList(observers)) {
                registration.observer.get()?.onSubscriptionsChanged(false)
            }
            observers.removeAll { it.observer.get() == null || it.session !== current }
        }
    }

    @JvmStatic
    fun observe(session: Session?, parent: Int, observer: Observer?) {
        unobserve(observer)
        observers.add(Registration(session, parent, observer))
    }

    @JvmStatic
    fun unobserve(observer: Observer?) {
        observers.removeAll { it.observer.get() == null || it.observer.get() === observer }
    }

    private fun changed(key: Key, saved: Boolean) {
        for (registration in ArrayList(observers)) {
            val observer = registration.observer.get()
            if (observer != null && registration.session === key.session && registration.parent == key.parent) {
                observer.onSubscriptionsChanged(saved)
            }
        }
        observers.removeAll { it.observer.get() == null }
    }

    @JvmStatic
    fun begin(session: Session?, parent: Int, board: SubBoard): SubBoardSubscriptionState.Change? {
        if (!isCurrent(session)) return null
        val key = Key(session, parent, board)
        var entry = entries[key]
        if (entry != null && entry.token != null) return null
        if (entry == null) {
            entry = Entry(board.isChecked)
            entries[key] = entry
        }
        board.isChecked = entry.confirmed
        val change = SubBoardSubscriptionState.Change(entry.confirmed)
        entry.target = change.isTargetChecked()
        entry.token = change
        return change
    }

    @JvmStatic
    fun pending(session: Session?, parent: Int, board: SubBoard): Boolean {
        val entry = entries[Key(session, parent, board)]
        return entry != null && entry.token != null
    }

    @JvmStatic
    fun hasPending(session: Session?, parent: Int): Boolean {
        if (!isCurrent(session)) return false
        for ((key, value) in entries) {
            if (key.session === session && key.parent == parent && value.token != null) return true
        }
        return false
    }

    @JvmStatic
    fun checked(session: Session?, parent: Int, board: SubBoard): Boolean {
        if (!isCurrent(session)) return board.isChecked
        val entry = entries[Key(session, parent, board)] ?: return board.isChecked
        board.isChecked = entry.confirmed
        return if (entry.token == null) entry.confirmed else entry.target
    }

    @JvmStatic
    fun projectConfirmed(session: Session?, parent: Int, boards: List<SubBoard?>?) {
        if (boards == null || !isCurrent(session)) return
        for (board in boards) {
            if (board == null) continue
            val entry = entries[Key(session, parent, board)]
            if (entry != null) board.isChecked = entry.confirmed
        }
    }

    /** Navigation may project targets in fresh real Parcelables; RESULT_OK only gets confirmed. */
    @JvmStatic
    fun snapshot(
        session: Session?,
        parent: Int,
        boards: List<SubBoard?>?,
        targets: Boolean,
    ): ArrayList<SubBoard>? {
        if (boards == null || !isCurrent(session)) return null
        val copies = ArrayList<SubBoard>(boards.size)
        for (board in boards) {
            if (board == null) {
                @Suppress("UNCHECKED_CAST")
                (copies as ArrayList<SubBoard?>).add(null)
                continue
            }
            val parcel = Parcel.obtain()
            try {
                board.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                val copy = SubBoard.CREATOR.createFromParcel(parcel)
                val entry = entries[Key(session, parent, board)]
                if (entry != null) {
                    copy.isChecked = if (targets && entry.token != null) entry.target else entry.confirmed
                }
                copies.add(copy)
            } finally {
                parcel.recycle()
            }
        }
        return copies
    }

    @JvmStatic
    fun callback(
        session: Session?,
        parent: Int,
        board: SubBoard,
        change: SubBoardSubscriptionState.Change?,
    ): OnHttpCallBack<String> {
        val key = Key(session, parent, board)
        // Static factory: only stable key/token are captured, never the screen or a row view.
        return object : OnHttpCallBack<String> {
            override fun onError(text: String?) {
                finish(key, change, false, text)
            }

            override fun onSuccess(data: String) {
                finish(key, change, true, null)
            }
        }
    }

    @JvmStatic
    fun complete(
        session: Session?,
        parent: Int,
        board: SubBoard,
        change: SubBoardSubscriptionState.Change?,
        success: Boolean,
    ): Boolean = finish(Key(session, parent, board), change, success, null)

    private fun finish(
        key: Key,
        change: SubBoardSubscriptionState.Change?,
        success: Boolean,
        error: String?,
    ): Boolean {
        val entry = entries[key]
        if (change == null || entry == null || entry.token !== change || !isCurrent(key.session)) {
            return false
        }
        if (success) entry.confirmed = entry.target
        entry.target = entry.confirmed
        entry.token = null
        changed(key, success)
        if (!success && error != null && isCurrent(key.session)) ToastUtils.info(error)
        // Success and rollback overlays both survive until epoch retirement. A navigation parcel
        // may already contain the pending target when failure arrives before the child attaches.
        // Do not clean up after observer dispatch: reentrant saves may have confirmed a new value.
        // setData has no query-start token, so a matching read cannot prove older parcels drained.
        return true
    }
}
