package gov.anzong.androidnga.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.preference.PreferenceFragmentCompat
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.ui.miuix.ComposePreferenceHost

/**
 * Classic Material 3 Compose counterpart of [gov.anzong.androidnga.ui.miuix.MiuixPreferenceHost].
 */
class ClassicPreferenceHost(fragment: PreferenceFragmentCompat) : ComposePreferenceHost(fragment) {

    @Composable
    override fun Content() {
        AppM3Theme {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                ClassicPreferenceScreen(
                    screen = fragment.preferenceScreen,
                    revision = revision,
                    onClick = ::clickPreference,
                )
            }
        }
    }
}
