package sp.phone.ui.profile

import java.util.Comparator

/** Presentation only: callers retain action availability, identity and guarded execution. */
object ProfileActionOrder {
    private val SELF = listOf(
        "TOPICS", "REPLIES", "AVATAR", "REFRESH", "BROWSER", "COPY", "AI", "BLACKLIST",
    )
    private val OTHER = listOf(
        "TOPICS", "REPLIES", "MESSAGE", "AI", "BROWSER", "COPY", "REFRESH", "BLACKLIST",
    )

    @JvmStatic
    fun rank(key: String?, selfProfile: Boolean): Int {
        val order = if (selfProfile) SELF else OTHER
        val index = if (key == null) -1 else order.indexOf(key)
        return if (index >= 0) index else order.size
    }

    @JvmStatic
    fun <T> ordered(available: List<T>, selfProfile: Boolean, key: (T) -> String?): List<T> {
        val result = ArrayList(available)
        result.sortWith(Comparator.comparingInt { value -> rank(key(value), selfProfile) })
        return result
    }
}
