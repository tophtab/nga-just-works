package sp.phone.replycontext

import java.util.Collections
import java.util.WeakHashMap

/** Only exclusion facts, no credentials/body cache; follows an actual response through reader handoff. */
object ReplyContextOrigin {
    private val UNVERIFIED: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())

    @JvmStatic
    @Synchronized
    fun unverified(response: Any?) {
        if (response != null) {
            UNVERIFIED.add(response)
        }
    }

    @JvmStatic
    @Synchronized
    fun canLoadExternally(response: Any?): Boolean =
        response != null && !UNVERIFIED.contains(response)
}
