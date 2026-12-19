package sp.phone.view

import android.content.Context
import androidx.fragment.app.Fragment
import sp.phone.ui.fragment.SettingsFragment
import java.util.Random
import java.util.function.Predicate

/** Reads only bundled settings metadata; retains neither a Context nor a Fragment. */
object BundledLoadingTips {

    private val SELECTOR = LoadingTipSelector(Random())
    private var eligibleTips: List<Int>? = null

    @JvmStatic
    @Synchronized
    fun next(context: Context): Int {
        val tips = eligibleTips ?: LoadingTipCatalog.eligibleTips(hasAiSettings(context)).also {
            eligibleTips = it
        }
        return SELECTOR.next(tips)
    }

    private fun hasAiSettings(context: Context): Boolean =
        LoadingTipCatalog.isAiSettingsEntry(
            SettingsFragment.AI_SETTINGS_KEY,
            SettingsFragment.AI_SETTINGS_FRAGMENT_CLASS,
            Predicate { isBundledFragment(context, it) },
        )

    private fun isBundledFragment(context: Context, name: String): Boolean =
        try {
            val destination = Class.forName(name, false, context.classLoader)
            Fragment::class.java.isAssignableFrom(destination)
        } catch (_: ClassNotFoundException) {
            false
        } catch (_: LinkageError) {
            false
        }
}
