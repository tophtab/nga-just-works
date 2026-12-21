package gov.anzong.androidnga.ui.settings

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.view.View
import android.webkit.WebView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicSeekBar
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.ui.miuix.MiuixSizeDraft
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import kotlin.math.roundToInt

/**
 * Classic size settings page matching `9750d21f` `fragment_settings_size.xml`:
 * 4 flat `ClassicSeekBar` rows separated by 1dp dividers + `adjust_size.html` WebView preview.
 */
fun classicSizeSettingsView(activity: Activity, items: List<MiuixSizeItem>): View =
    ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            ClassicTheme {
                ClassicSizeSettingsScreen(items = items)
            }
        }
    }

@Composable
private fun ClassicSizeSettingsScreen(items: List<MiuixSizeItem>) {
    val colors = LocalClassicColors.current
    val draft = remember(items) { MiuixSizeDraft(items) }
    val bodyZoom = draft.value(MiuixSizeOption.BODY).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.windowBackground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        items.forEachIndexed { index, item ->
            if (index > 0) {
                ClassicDivider(
                    thickness = 1.dp,
                    horizontalInset = 0.dp,
                )
            }
            val currentVal = draft.value(item.option)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
            ) {
                Text(
                    text = item.title,
                    style = ClassicTextStyles.itemTitle,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(6.dp))
                ClassicIndicatorSeekBar(
                    value = currentVal,
                    onValueChange = { draft.change(item.option, it) },
                    valueRange = item.min.toFloat()..item.max.toFloat(),
                    onValueChangeFinished = { draft.finish(item.option) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (item.option == MiuixSizeOption.BODY) {
                    Spacer(Modifier.height(8.dp))
                    ClassicAdjustSizeWebPreview(
                        textZoom = bodyZoom,
                        isDark = colors.isDark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ClassicIndicatorSeekBar(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-4f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val bubbleWidth = 34.dp
    val thumbRadius = 8.dp
    val bubbleBg = colors.accent

    Column(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(28.dp)) {
            val usableWidth = (maxWidth - thumbRadius * 2).coerceAtLeast(0.dp)
            val thumbCenterX = thumbRadius + usableWidth * fraction
            val bubbleX = (thumbCenterX - bubbleWidth / 2).coerceIn(0.dp, (maxWidth - bubbleWidth).coerceAtLeast(0.dp))
            Column(
                modifier = Modifier.offset(x = bubbleX),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(min = bubbleWidth)
                        .background(bubbleBg, ClassicShapes.small)
                        .padding(horizontal = 6.dp, vertical = ClassicDimens.spaceXXS),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = value.roundToInt().toString(),
                        color = Color.White,
                        style = ClassicTextStyles.caption,
                        lineHeight = 14.sp,
                    )
                }
                Canvas(modifier = Modifier.size(width = 8.dp, height = 5.dp)) {
                    val path = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width / 2f, size.height)
                        close()
                    }
                    drawPath(path, color = bubbleBg)
                }
            }
        }
        ClassicSeekBar(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ClassicAdjustSizeWebPreview(
    textZoom: Int,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val html = remember(isDark) {
        val styleCss = if (isDark) "style_dark.css" else "style_light.css"
        """
        <!DOCTYPE html>
        <html>
        <head><meta charset="utf-8"></head>
        <link rel='stylesheet' type='text/css' href='file:///android_asset/html/style.css'/>
        <link rel='stylesheet' type='text/css' href='file:///android_asset/html/$styleCss'/>
        <body><div style="font-size:24px">主题详情页字体大小</div></body>
        </html>
        """.trimIndent()
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                settings.allowFileAccess = true
                settings.textZoom = textZoom.coerceAtLeast(1)
                tag = html
                loadDataWithBaseURL("file:///android_asset/html/", html, "text/html", "utf-8", null)
            }
        },
        update = { webView ->
            val targetZoom = textZoom.coerceAtLeast(1)
            if (webView.settings.textZoom != targetZoom) {
                webView.settings.textZoom = targetZoom
            }
            if (webView.tag != html) {
                webView.tag = html
                webView.loadDataWithBaseURL("file:///android_asset/html/", html, "text/html", "utf-8", null)
            }
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.destroy()
        },
    )
}
