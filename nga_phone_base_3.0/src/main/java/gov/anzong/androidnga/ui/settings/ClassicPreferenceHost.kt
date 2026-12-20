package gov.anzong.androidnga.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.fragment.app.Fragment
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.ui.miuix.ComposePreferenceHost

/**
 * Classic Material 3 Compose counterpart of [gov.anzong.androidnga.ui.miuix.MiuixPreferenceHost].
 * Renders [SettingsSection] models directly with Material 3 Compose components.
 */
class ClassicPreferenceHost(
    fragment: Fragment,
    buildSections: () -> List<SettingsSection>,
) : ComposePreferenceHost(fragment, buildSections) {

    @Composable
    override fun Content(sections: List<SettingsSection>) {
        AppM3Theme {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                ClassicPreferenceScreen(sections = sections)
            }
        }
    }
}
