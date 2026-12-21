package sp.phone.view

import androidx.annotation.StringRes
import gov.anzong.androidnga.R
import sp.phone.ui.fragment.SettingsFragment
import kotlin.random.Random

object LoadingTipCatalog {

    private val BASE_TIPS: List<Int> = listOf(
        R.string.loading_tip_thread_page_gestures,
        R.string.loading_tip_bottom_button_refresh,
        R.string.loading_tip_long_press_reorder,
    )

    private var lastPickedResId: Int = 0

    fun eligibleTips(aiSettingsAvailable: Boolean): List<Int> =
        if (aiSettingsAvailable) BASE_TIPS + R.string.loading_tip_ai_feature else BASE_TIPS

    fun isAiSettingsEntry(
        preferenceKey: String?,
        fragmentName: String?,
        isBundledFragment: (String) -> Boolean,
    ): Boolean =
        preferenceKey == SettingsFragment.AI_SETTINGS_KEY &&
            fragmentName == SettingsFragment.AI_SETTINGS_FRAGMENT_CLASS &&
            isBundledFragment(fragmentName)

    /** Non-repeating tip selector matching 6.5.1 BundledLoadingTips / LoadingTipSelector. */
    @Synchronized
    @StringRes
    fun nextTipResId(aiSettingsAvailable: Boolean = true, random: Random = Random.Default): Int {
        val tips = eligibleTips(aiSettingsAvailable)
        if (tips.isEmpty()) return 0
        if (tips.size == 1) {
            lastPickedResId = tips[0]
            return tips[0]
        }
        val candidates = tips.filter { it != lastPickedResId }.ifEmpty { tips }
        val picked = candidates[random.nextInt(candidates.size)]
        lastPickedResId = picked
        return picked
    }
}
