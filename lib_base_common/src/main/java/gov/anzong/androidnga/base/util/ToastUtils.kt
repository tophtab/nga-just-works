package gov.anzong.androidnga.base.util

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import gov.anzong.androidnga.common.R

/**
 * Created by Justwen on 2018/8/11.
 */
object ToastUtils {

    private const val COLOR_ERROR = 0xFFD50000.toInt()
    private const val COLOR_WARNING = 0xFFFFA900.toInt()
    private const val COLOR_DEFAULT_BG = 0xFF353A3E.toInt()

    /**
     * Replaces the classic toasts while it returns true (the Miuix appearance). Set by the
     * application, since this module sits below the UI modules that know the appearance.
     */
    fun interface Override {
        /** @return true if the message was shown, false to fall back to the classic toast */
        fun show(text: String?): Boolean
    }

    @Volatile
    private var sOverride: Override? = null

    fun setOverride(override: Override?) {
        sOverride = override
    }

    /** Shows the message with the override on the main thread; false if there is none. */
    private fun overridden(text: String?): Boolean {
        val override = sOverride ?: return false
        if (!ThreadUtils.isMainThread()) {
            ThreadUtils.runOnMainThread {
                if (!override.show(text)) {
                    Toast.makeText(ContextUtils.getContext(), text ?: "", Toast.LENGTH_SHORT).show()
                }
            }
            return true
        }
        return override.show(text)
    }

    private fun showStyledToast(
        text: String?,
        @ColorInt backgroundColor: Int,
        @DrawableRes iconRes: Int = 0,
    ) {
        if (overridden(text)) {
            return
        }
        val action = Runnable {
            val context = ContextUtils.getContext()
            val density = context.resources.displayMetrics.density
            fun dp(value: Int): Int = (value * density + 0.5f).toInt()

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(12), dp(20), dp(12))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 24f * density
                    setColor(if (backgroundColor != 0) backgroundColor else COLOR_DEFAULT_BG)
                }
            }

            if (iconRes != 0) {
                ContextUtils.getDrawable(iconRes)?.let { drawable ->
                    val iconView = ImageView(context).apply {
                        setImageDrawable(drawable)
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                            marginEnd = dp(8)
                        }
                    }
                    container.addView(iconView)
                }
            }

            val textView = TextView(context).apply {
                this.text = text ?: ""
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            }
            container.addView(textView)

            @Suppress("DEPRECATION")
            Toast(context).apply {
                duration = Toast.LENGTH_SHORT
                view = container
                show()
            }
        }
        if (ThreadUtils.isMainThread()) {
            action.run()
        } else {
            ThreadUtils.runOnMainThread(action)
        }
    }

    @Deprecated("")
    fun showShortToast(text: String?) {
        info(text)
    }

    @Deprecated("")
    fun showShortToast(@StringRes strId: Int) {
        @Suppress("DEPRECATION")
        showShortToast(ContextUtils.getString(strId))
    }

    @Deprecated("")
    fun showToast(text: String?) {
        @Suppress("DEPRECATION")
        showShortToast(text)
    }

    fun show(text: String?) {
        if (overridden(text)) {
            return
        }
        ThreadUtils.runOnMainThread {
            Toast.makeText(ContextUtils.getContext(), text ?: "", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("")
    fun showToast(@StringRes strId: Int) {
        @Suppress("DEPRECATION")
        showShortToast(strId)
    }

    fun success(@StringRes id: Int) {
        success(ContextUtils.getString(id))
    }

    fun error(@StringRes id: Int) {
        error(ContextUtils.getString(id))
    }

    fun info(@StringRes id: Int) {
        info(ContextUtils.getString(id))
    }

    fun success(text: String?) {
        showStyledToast(text, ThemeUtils.getAccentColor(), R.drawable.ic_toast_check)
    }

    fun error(text: String?) {
        showStyledToast(text, COLOR_ERROR, R.drawable.ic_toast_error)
    }

    fun info(text: String?) {
        showStyledToast(text, ThemeUtils.getAccentColor())
    }

    fun warn(text: String?) {
        showStyledToast(text, COLOR_WARNING, R.drawable.ic_toast_warning)
    }
}
