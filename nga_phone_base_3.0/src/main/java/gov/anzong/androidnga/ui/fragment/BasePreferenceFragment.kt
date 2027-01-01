package gov.anzong.androidnga.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.ui.miuix.MiuixPreferenceHost
import gov.anzong.androidnga.ui.settings.ClassicPreferenceHost
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSearchBarState
import gov.anzong.androidnga.ui.settings.SettingsSection

abstract class BasePreferenceFragment : Fragment(), MiuixFragment {

    private var miuixHost: MiuixPreferenceHost? = null
    private var classicHost: ClassicPreferenceHost? = null

    protected abstract fun buildSections(): List<SettingsSection>

    protected open val enlargeMiuixMainTitle: Boolean = false

    protected open fun buildSearchBar(): SettingsSearchBarState? = null

    protected open fun currentPageKey(): String = "default"

    fun currentSections(): List<SettingsSection> = buildSections()

    open fun findSettingItem(key: String): SettingsItem? =
        buildSections().asSequence().flatMap { it.items.asSequence() }.firstOrNull { it.key == key }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        if (isMiuixHost(activity)) {
            val host = MiuixPreferenceHost(
                this,
                ::buildSections,
                enlargeMiuixMainTitle,
                ::buildSearchBar,
                ::currentPageKey,
            )
            miuixHost = host
            return host.createView()
        }
        val host = ClassicPreferenceHost(this, ::buildSections, ::buildSearchBar, ::currentPageKey)
        classicHost = host
        return host.createView()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        miuixHost?.attach()
        classicHost?.attach()
    }

    override fun onDestroyView() {
        miuixHost?.detach()
        miuixHost = null
        classicHost?.detach()
        classicHost = null
        super.onDestroyView()
    }

    /** Re-reads every row of the active Compose settings surface after preference state changed in code. */
    protected open fun refreshRows() {
        miuixHost?.refresh()
        classicHost?.refresh()
    }

    protected fun refreshMiuixRows() {
        refreshRows()
    }

    protected fun setTitle(title: CharSequence) {
        activity?.title = title
    }
}
