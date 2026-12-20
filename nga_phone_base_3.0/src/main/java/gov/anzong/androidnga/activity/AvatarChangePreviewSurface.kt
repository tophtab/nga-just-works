package gov.anzong.androidnga.activity

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatButton
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R
import sp.phone.theme.ThemeManager
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** One preview owner. Select the host appearance once; never present both dialog implementations. */
class AvatarChangePreviewSurface(
    private val activity: FragmentActivity,
    private val image: Bitmap,
    private val onConfirm: Runnable,
    private val onCancel: Runnable,
) {
    private var shown by mutableStateOf(true)
    private var busyMessage by mutableIntStateOf(0)
    private var closed = false
    private var cancelRequested = false
    private var compose: ComposeView? = null
    private var native: Dialog? = null
    private var nativeConfirm: AppCompatButton? = null
    private var nativeStatus: TextView? = null

    fun show(): Boolean {
        if (closed || activity.isFinishing || activity.isDestroyed) return false
        if (compose != null || native != null) return true
        return try {
            if (isMiuixHost(activity)) showMiuix() else showClassic()
            true
        } catch (_: RuntimeException) {
            close()
            false
        }
    }

    fun setBusy(message: Int) {
        if (closed) return
        busyMessage = message
        nativeConfirm?.isEnabled = false
        nativeStatus?.text = activity.getString(message) + "\n" + activity.getString(R.string.avatar_change_cancel_notice)
    }

    private fun confirm() {
        if (!closed && busyMessage == 0) onConfirm.run()
    }
    private fun cancel() {
        if (closed || cancelRequested) return
        cancelRequested = true
        onCancel.run()
    }

    private fun showMiuix() {
        val decor = activity.window.decorView as? ViewGroup ?: error("No preview host")
        activity.initializeViewTreeOwners()
        val host = ComposeView(activity).apply {
            id = View.generateViewId()
            isSaveEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeNavigationEventDispatcherOwner(activity)
            setContent {
                NgaMiuixTheme {
                    AvatarChangePreviewSheet(image, shown, busyMessage, ::confirm, ::cancel, ::close)
                }
            }
        }
        compose = host
        decor.addView(host, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun showClassic() {
        val density = activity.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()
        val theme = ThemeManager.getInstance()
        val isDark = theme.isNightMode()
        val foreground = if (isDark) 0xFFCFCFCF.toInt() else 0xFF21201B.toInt()
        val background = if (isDark) 0xFF424242.toInt() else 0xFFFFFFFF.toInt()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            isSaveEnabled = false
            setPadding(px(24), px(20), px(24), px(16))
            this.background = GradientDrawable().apply { cornerRadius = px(3).toFloat(); setColor(background) }
        }
        val title = TextView(activity).apply {
            setText(R.string.avatar_change_title)
            setTextColor(foreground)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            ViewCompat.setAccessibilityHeading(this, true)
        }
        panel.addView(title, LinearLayout.LayoutParams(-1, -2))
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        body.addView(ImageView(activity).apply {
            setImageBitmap(image)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = activity.getString(R.string.avatar_change_preview_description)
        }, LinearLayout.LayoutParams(-1, px(200)))
        body.addView(TextView(activity).apply {
            setText(R.string.avatar_change_preview_summary); setTextColor(foreground); textSize = 16f
        }, LinearLayout.LayoutParams(-1, -2))
        val status = TextView(activity).apply {
            setTextColor(foreground); textSize = 16f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(0, px(12), 0, 0)
        }
        nativeStatus = status
        body.addView(status, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(activity).apply { isFillViewport = false; addView(body) }
        panel.addView(scroll, LinearLayout.LayoutParams(-1, px(300)).apply { topMargin = px(16) })
        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(16), 0, 0) }
        val cancel = AppCompatButton(activity).apply {
            setText(R.string.avatar_change_cancel); minimumHeight = px(48); setOnClickListener { cancel() }
        }
        val confirm = AppCompatButton(activity).apply {
            setText(R.string.avatar_change_confirm); minimumHeight = px(48); setOnClickListener { confirm() }
            val accent = TypedValue()
            if (activity.theme.resolveAttribute(androidx.appcompat.R.attr.colorAccent, accent, true))
                backgroundTintList = ColorStateList.valueOf(accent.data)
        }
        nativeConfirm = confirm
        actions.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(confirm, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = px(12) })
        panel.addView(actions, LinearLayout.LayoutParams(-1, -2))
        val dialog = Dialog(activity).apply {
            setContentView(panel)
            setCancelable(true)
            setCanceledOnTouchOutside(true)
            setOnCancelListener { cancel() }
        }
        native = dialog
        val window = requireNotNull(dialog.window)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.attributes = window.attributes.apply { dimAmount = .32f; gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = px(12) }
        ViewCompat.setOnApplyWindowInsetsListener(panel) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(px(24) + safe.left, px(24), px(24) + safe.right, px(24) + safe.bottom)
            val available = activity.resources.displayMetrics.heightPixels - safe.top - safe.bottom - px(180)
            scroll.layoutParams = scroll.layoutParams.apply { height = available.coerceIn(px(48), px(320)) }
            insets
        }
        dialog.show()
        window.setLayout((activity.resources.displayMetrics.widthPixels - px(32)).coerceAtMost(px(640)), ViewGroup.LayoutParams.WRAP_CONTENT)
        ViewCompat.requestApplyInsets(panel)
    }

    /** Release the actual window/composition before its bitmap is recycled by the Fragment owner. */
    fun close() {
        if (closed) return
        closed = true
        shown = false
        native?.setOnCancelListener(null)
        native?.dismiss()
        native = null
        nativeConfirm = null
        nativeStatus = null
        compose?.let { view ->
            view.disposeComposition()
            (view.parent as? ViewGroup)?.removeView(view)
        }
        compose = null
    }
}

@Composable
private fun AvatarChangePreviewSheet(image: Bitmap, show: Boolean, busyMessage: Int,
                                     onConfirm: () -> Unit, onCancel: () -> Unit, onDismissFinished: () -> Unit) {
    WindowDialog(
        show = show,
        modifier = Modifier.testTag("avatar_change_floating_surface"),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DpSize(24.dp, 24.dp),
        maxWidth = 640.dp,
        largeScreen = false,
        defaultWindowInsetsPadding = true,
        onDismissRequest = onCancel,
        onDismissFinished = onDismissFinished,
    ) {
        BoxWithConstraints {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                Text(stringResource(R.string.avatar_change_title),
                    modifier = Modifier.fillMaxWidth().semantics { heading() },
                    style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface)
                Spacer(Modifier.height(16.dp))
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                    .testTag("avatar_change_preview_scroll").verticalScroll(rememberScrollState())) {
                    Image(image.asImageBitmap(), stringResource(R.string.avatar_change_preview_description),
                        modifier = Modifier.fillMaxWidth().height(200.dp).testTag("avatar_change_preview"),
                        contentScale = ContentScale.Fit)
                    Text(stringResource(R.string.avatar_change_preview_summary),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    if (busyMessage != 0) {
                        Text(stringResource(busyMessage),
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("avatar_change_progress")
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                        Text(stringResource(R.string.avatar_change_cancel_notice),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth().testTag("avatar_change_actions")) {
                    TextButton(stringResource(R.string.avatar_change_cancel), onCancel,
                        modifier = Modifier.weight(1f).testTag("avatar_change_cancel"), minHeight = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    TextButton(stringResource(R.string.avatar_change_confirm), onConfirm,
                        modifier = Modifier.weight(1f).testTag("avatar_change_confirm"),
                        enabled = show && busyMessage == 0, minHeight = 48.dp,
                        colors = ButtonDefaults.textButtonColorsPrimary())
                }
            }
        }
    }
}
