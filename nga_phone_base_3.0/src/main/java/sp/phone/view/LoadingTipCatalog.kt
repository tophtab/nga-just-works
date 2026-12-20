package sp.phone.view

import gov.anzong.androidnga.R
import sp.phone.ui.fragment.SettingsFragment

object LoadingTipCatalog {

    private val BASE_TIPS: List<Int> = listOf(
        R.string.loading_tip_thread_page_gestures,
        R.string.loading_tip_bottom_button_refresh,
        R.string.loading_tip_long_press_reorder,
    )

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
}
