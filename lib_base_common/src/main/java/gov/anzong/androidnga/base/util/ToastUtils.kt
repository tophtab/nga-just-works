package gov.anzong.androidnga.base.util

import android.graphics.Color
import android.widget.Toast
import androidx.annotation.StringRes
import es.dmoral.toasty.Toasty

/**
 * Created by Justwen on 2018/8/11.
 */
object ToastUtils {

    /**
     * Replaces the classic Toasty toasts while it returns true (the Miuix appearance). Set by the
     * application, since this module sits below the UI modules that know the appearance.
     */
    fun interface Override {
        /** @return true if the message was shown, false to fall back to the classic toast */
        fun show(text: String?): Boolean
    }

    @Volatile
    private var sOverride: Override? = null

    @JvmStatic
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

    @Deprecated("")
    @JvmStatic
    fun showShortToast(text: String?) {
        info(text)
    }

    @Deprecated("")
    @JvmStatic
    fun showShortToast(@StringRes strId: Int) {
        @Suppress("DEPRECATION")
        showShortToast(ContextUtils.getString(strId))
    }

    @Deprecated("")
    @JvmStatic
    fun showToast(text: String?) {
        @Suppress("DEPRECATION")
        showShortToast(text)
    }

    @JvmStatic
    fun show(text: String?) {
        if (overridden(text)) {
            return
        }
        ThreadUtils.runOnMainThread {
            Toast.makeText(ContextUtils.getContext(), text ?: "", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("")
    @JvmStatic
    fun showToast(@StringRes strId: Int) {
        @Suppress("DEPRECATION")
        showShortToast(strId)
    }

    @JvmStatic
    fun success(@StringRes id: Int) {
        success(ContextUtils.getString(id))
    }

    @JvmStatic
    fun error(@StringRes id: Int) {
        error(ContextUtils.getString(id))
    }

    @JvmStatic
    fun info(@StringRes id: Int) {
        info(ContextUtils.getString(id))
    }

    @JvmStatic
    fun success(text: String?) {
        if (overridden(text)) {
            return
        }
        if (!ThreadUtils.isMainThread()) {
            ThreadUtils.runOnMainThread { success(text) }
        } else {
            Toasty.custom(
                ContextUtils.getContext(),
                text ?: "",
                ContextUtils.getDrawable(es.dmoral.toasty.R.drawable.ic_check_white_24dp),
                ThemeUtils.getAccentColor(),
                Color.WHITE,
                Toast.LENGTH_SHORT,
                true,
                true
            ).show()
        }
    }

    @JvmStatic
    fun error(text: String?) {
        if (overridden(text)) {
            return
        }
        if (!ThreadUtils.isMainThread()) {
            ThreadUtils.runOnMainThread {
                Toasty.error(ContextUtils.getContext(), text ?: "").show()
            }
        } else {
            Toasty.error(ContextUtils.getContext(), text ?: "").show()
        }
    }

    @JvmStatic
    fun info(text: String?) {
        if (overridden(text)) {
            return
        }
        if (!ThreadUtils.isMainThread()) {
            ThreadUtils.runOnMainThread { info(text) }
        } else {
            Toasty.custom(
                ContextUtils.getContext(),
                text ?: "",
                null,
                ThemeUtils.getAccentColor(),
                Color.WHITE,
                Toast.LENGTH_SHORT,
                false,
                false
            ).show()
        }
    }

    @JvmStatic
    fun warn(text: String?) {
        if (overridden(text)) {
            return
        }
        Toasty.warning(ContextUtils.getContext(), text ?: "").show()
    }
}
