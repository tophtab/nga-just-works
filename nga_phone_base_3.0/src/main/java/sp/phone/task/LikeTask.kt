package sp.phone.task

import com.alibaba.fastjson2.JSON

object LikeTask {
    const val SUPPORT = 1
    const val OPPOSE = -1
    const val STATE_NONE = 0
    const val STATE_UP = 1
    const val STATE_DOWN = -1

    private val DELTA_REGEX = Regex("-?[12]")

    /** Missing/zero/malformed/error deltas are not successful vote observations. */
    fun decodeDelta(payload: String?): Int? = try {
        val root = JSON.parseObject(payload)
        if (root == null || root.containsKey("error") || root.containsKey("__error")) null
        else {
            val raw = root.getJSONObject("data")?.get("1")
            if (raw !is String && raw !is Int && raw !is Long) null
            else raw.toString().trim().takeIf(DELTA_REGEX::matches)?.toInt()
        }
    } catch (_: RuntimeException) {
        null
    }

    fun expectedState(current: Int, like: Int): Int {
        val target = if (like == SUPPORT) STATE_UP else STATE_DOWN
        return if (current == target) STATE_NONE else target
    }

    fun stateAfter(like: Int, delta: Int): Int = when {
        like == SUPPORT && delta > 0 -> STATE_UP
        like == OPPOSE && delta < 0 -> STATE_DOWN
        else -> STATE_NONE
    }

    fun decodeResult(payload: String?): String? =
        JSON.parseObject(payload).getJSONObject("data").getString("0")
}
