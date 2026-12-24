package gov.anzong.androidnga.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.fragment.app.Fragment
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.ui.miuix.ComposePreferenceHost

/**
 * Classic Compose counterpart of [gov.anzong.androidnga.ui.miuix.MiuixPreferenceHost].
 * Renders [SettingsSection] models with Classic flat AndroidX Preference styling.
 */
class ClassicPreferenceHost(
    fragment: Fragment,
    buildSections: () -> List<SettingsSection>,
    buildSearchBar: () -> SettingsSearchBarState? = { null },
    currentPageKey: () -> String = { "default" },
) : ComposePreferenceHost(fragment, buildSections, buildSearchBar, currentPageKey) {

    @Composable
    override fun Content(
        sections: List<SettingsSection>,
        searchBar: SettingsSearchBarState?,
        pageKey: String,
    ) {
        ClassicTheme {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LocalClassicColors.current.windowBackground),
            ) {
                ClassicPreferenceScreen(
                    sections = sections,
                    searchBar = searchBar,
                    pageKey = pageKey,
                )
            }
        }
    }
}
