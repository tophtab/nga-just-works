package gov.anzong.androidnga.activity

import androidx.activity.OnBackPressedCallback

/** Shared system-back boundary for the two legacy fragment-hosting activities. */
internal class FragmentBackCallback(
    private val available: () -> Boolean,
    private val consume: () -> Boolean,
    private val fallback: Runnable,
) : OnBackPressedCallback(true) {
    override fun handleOnBackPressed() {
        if (available() && consume()) return
        val wasEnabled = isEnabled
        isEnabled = false
        try {
            fallback.run()
        } finally {
            isEnabled = wasEnabled
        }
    }
}
