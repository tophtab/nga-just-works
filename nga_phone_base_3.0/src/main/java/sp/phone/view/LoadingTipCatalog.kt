package sp.phone.view

import gov.anzong.androidnga.R
import sp.phone.ui.fragment.SettingsFragment
import java.util.Collections
import java.util.function.Predicate

object LoadingTipCatalog {

    private val BASE_TIPS: List<Int> = Collections.unmodifiableList(
        listOf(
            R.string.loading_tip_thread_page_gestures,
            R.string.loading_tip_bottom_button_refresh,
            R.string.loading_tip_long_press_reorder,
        ),
    )

    @JvmStatic
    fun eligibleTips(aiSettingsAvailable: Boolean): List<Int> {
        if (!aiSettingsAvailable) {
            return BASE_TIPS
        }
        val tips = ArrayList<Int>(BASE_TIPS.size + 1)
        tips.addAll(BASE_TIPS)
        tips.add(R.string.loading_tip_ai_feature)
        return Collections.unmodifiableList(tips)
    }

    @JvmStatic
    fun isAiSettingsEntry(
        preferenceKey: String?,
        fragmentName: String?,
        isBundledFragment: Predicate<String>,
    ): Boolean =
        preferenceKey == SettingsFragment.AI_SETTINGS_KEY &&
            fragmentName == SettingsFragment.AI_SETTINGS_FRAGMENT_CLASS &&
            isBundledFragment.test(fragmentName)
}
