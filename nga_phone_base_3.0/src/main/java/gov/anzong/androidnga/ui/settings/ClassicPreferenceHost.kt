package gov.anzong.androidnga.ui.settings

import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import com.justwen.androidnga.ui.compose.theme.AppM3Theme

/**
 * Classic Material 3 Compose counterpart of [gov.anzong.androidnga.ui.miuix.MiuixPreferenceHost].
 * Renders [SettingsSection] models directly with Material 3 Compose components.
 */
class ClassicPreferenceHost(
    private val fragment: Fragment,
    private val buildSections: () -> List<SettingsSection>,
) {

    private var revision by mutableIntStateOf(0)

    private fun bump() {
        revision++
    }

    fun createView(): View {
        val context = fragment.requireContext()
        return ComposeView(context).apply {
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppM3Theme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        @Suppress("UNUSED_VARIABLE")
                        val observed = revision
                        val sections = buildSections()
                        ClassicPreferenceScreen(sections = sections)
                    }
                }
            }
        }
    }

    fun attach() {
        bump()
    }

    fun refresh() = bump()

    fun detach() = Unit
}
