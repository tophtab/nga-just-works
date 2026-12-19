package sp.phone.task

import gov.anzong.androidnga.base.util.PreferenceUtils
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.SubBoard
import java.lang.ref.WeakReference
import java.util.Objects

/**
 * UID + parent identity order preferences, independent of subscription confirmation/network writes.
 * Call the shared instance on the UI thread, like the existing subscription registry.
 */
class SubBoardOrderStore(
    private val persistence: Persistence,
    private val currentUser: SessionGuard,
) {
    interface Persistence {
        fun read(scopeKey: String): List<String>?
        fun write(scopeKey: String, order: List<String>)
    }

    fun interface SessionGuard {
        fun matches(expectedUid: String, expectedSessionToken: String): Boolean
    }

    fun interface Observer {
        fun onOrderChanged()
    }

    class Scope(
        @JvmField val uid: String?,
        @JvmField val parentFid: Int,
        @JvmField val parentStid: Int,
    ) {
        fun isValid(): Boolean = !uid.isNullOrEmpty() && (parentFid != 0 || parentStid != 0)

        internal fun preferenceKey(): String =
            "sub_board_order_v1:${uid!!.length}:$uid:$parentFid:$parentStid"

        override fun equals(other: Any?): Boolean {
            if (other !is Scope) return false
            return uid == other.uid && parentFid == other.parentFid && parentStid == other.parentStid
        }

        override fun hashCode(): Int = Objects.hash(uid, parentFid, parentStid)
    }

    private class Registration(
        val scope: Scope,
        val sessionToken: String,
        observer: Observer,
    ) {
        val observer: WeakReference<Observer> = WeakReference(observer)
    }

    private object Holder {
        val INSTANCE = SubBoardOrderStore(
            object : Persistence {
                override fun read(scopeKey: String): List<String>? =
                    PreferenceUtils.getData(scopeKey, String::class.java)

                override fun write(scopeKey: String, order: List<String>) {
                    PreferenceUtils.putData(scopeKey, order)
                }
            },
            SessionGuard { uid, expectedToken ->
                val current = SubBoardSubscriptionOperations.session()
                uid == UserManagerImpl.getInstance().userId &&
                    expectedToken == current.resultToken() &&
                    SubBoardSubscriptionOperations.isCurrent(current)
            },
        )
    }

    private val observers = ArrayList<Registration>()

    fun load(scope: Scope?): MutableList<String> {
        if (scope == null || !scope.isValid()) return ArrayList()
        return try {
            val order = persistence.read(scope.preferenceKey())
            if (order == null) ArrayList() else ArrayList(order)
        } catch (_: RuntimeException) {
            // A corrupt local order never removes rows or repairs/writes subscription data.
            ArrayList()
        }
    }

    fun load(uid: String?, parentFid: Int, parentStid: Int): MutableList<String> =
        load(Scope(uid, parentFid, parentStid))

    fun project(scope: Scope?, currentMetadata: List<SubBoard?>?): MutableList<SubBoard> =
        SubBoardOrderResolver.project(currentMetadata, load(scope))

    fun project(
        uid: String?,
        parentFid: Int,
        parentStid: Int,
        currentMetadata: List<SubBoard?>?,
    ): MutableList<SubBoard> = project(Scope(uid, parentFid, parentStid), currentMetadata)

    /** Both the captured gesture scope and the CURRENT screen scope are required. */
    fun matches(
        expectedScope: Scope?,
        expectedSessionToken: String?,
        currentScope: Scope?,
    ): Boolean = expectedScope != null && expectedScope.isValid() && expectedScope == currentScope &&
        !expectedSessionToken.isNullOrEmpty() &&
        currentUser.matches(expectedScope.uid!!, expectedSessionToken)

    /** Invalid accounts/epochs/parents return false without writing. Only stable key strings persist. */
    fun save(
        expectedScope: Scope?,
        expectedSessionToken: String?,
        currentScope: Scope?,
        order: List<SubBoard?>?,
    ): Boolean {
        if (!matches(expectedScope, expectedSessionToken, currentScope) || order == null) return false
        val stableKeys = SubBoardOrderResolver.keys(order)
        if (!matches(expectedScope, expectedSessionToken, currentScope)) return false
        try {
            persistence.write(expectedScope!!.preferenceKey(), stableKeys)
        } catch (_: RuntimeException) {
            return false
        }
        for (registration in ArrayList(observers)) {
            val observer = registration.observer.get()
            if (observer != null && expectedScope == registration.scope &&
                matches(registration.scope, registration.sessionToken, currentScope)
            ) {
                try {
                    observer.onOrderChanged()
                } catch (_: RuntimeException) {
                    // The order is already persisted. Retire only the failing UI observer;
                    // notification cannot roll back the save or suppress other live screens.
                    observers.remove(registration)
                }
            }
        }
        observers.removeAll { it.observer.get() == null }
        return true
    }

    /** Callback has no bean snapshot: consumers re-project their own current metadata and checked state. */
    fun observe(scope: Scope?, expectedSessionToken: String?, observer: Observer?) {
        unobserve(observer)
        if (observer != null && scope != null && expectedSessionToken != null &&
            matches(scope, expectedSessionToken, scope)
        ) {
            observers.add(Registration(scope, expectedSessionToken, observer))
        }
    }

    fun unobserve(observer: Observer?) {
        observers.removeAll { it.observer.get() == null || it.observer.get() === observer }
    }

    companion object {
        @JvmStatic
        fun getInstance(): SubBoardOrderStore = Holder.INSTANCE
    }
}
