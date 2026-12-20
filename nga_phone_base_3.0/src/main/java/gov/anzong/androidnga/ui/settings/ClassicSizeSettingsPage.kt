package gov.anzong.androidnga.ui.settings

import android.app.Activity
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.SizeSettingsContent
import gov.anzong.androidnga.ui.miuix.SizeSettingsVisuals

/**
 * Material 3 Compose wrapper over the shared [SizeSettingsContent].
 */
fun classicSizeSettingsView(activity: Activity, items: List<MiuixSizeItem>): View =
    ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            AppM3Theme {
                val colors = MaterialTheme.colorScheme
                val typography = MaterialTheme.typography
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = colors.background,
                ) {
                    SizeSettingsContent(
                        items = items,
                        visuals = SizeSettingsVisuals(
                            bodyStyle = typography.bodyLarge,
                            authorStyle = typography.bodyMedium,
                            valueStyle = typography.bodyMedium,
                            metaStyle = typography.bodySmall,
                            onSurface = colors.onSurface,
                            onSurfaceMuted = colors.onSurfaceVariant,
                            primary = colors.primary,
                            sectionGap = 12.dp,
                            previewMaxHeight = 320.dp,
                            previewHeightFraction = 0.50f,
                            rowVerticalPadding = 8.dp,
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        section = { title, content -> ClassicSettingsSection(title = title) { content() } },
                        slider = { value, range, onChange, onFinish, sliderModifier ->
                            Slider(
                                modifier = sliderModifier,
                                value = value,
                                onValueChange = onChange,
                                valueRange = range,
                                onValueChangeFinished = onFinish,
                            )
                        },
                    )
                }
            }
        }
    }
