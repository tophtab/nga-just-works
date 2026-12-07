package gov.anzong.androidnga.update

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton
import gov.anzong.androidnga.R

/** Visual-only bridge: this Material sheet has a standalone theme, not the Activity's accent. */
internal object GithubClassicUpdateStyle {
    fun apply(host: Activity, view: View) {
        val value = TypedValue()
        check(host.theme.resolveAttribute(androidx.appcompat.R.attr.colorAccent, value, true)) { "Classic host must define colorAccent" }
        val accent = if (value.resourceId != 0) ContextCompat.getColor(host, value.resourceId) else value.data
        // The classic night/green accent is too light for a fixed white normal-size label.
        val onAccent = if (ColorUtils.calculateContrast(Color.WHITE, accent) >=
            ColorUtils.calculateContrast(Color.BLACK, accent)
        ) Color.WHITE else Color.BLACK
        val update = view.findViewById<MaterialButton>(R.id.updater_update)
        val cancel = view.findViewById<MaterialButton>(R.id.updater_cancel)
        update.backgroundTintList = enabledColor(update.backgroundTintList, accent)
        update.setTextColor(enabledColor(update.textColors, onAccent))
        update.rippleColor = ripple(onAccent)
        cancel.setTextColor(enabledColor(cancel.textColors, accent))
        cancel.rippleColor = ripple(accent)
        view.findViewById<TextView>(R.id.updater_version).setTextColor(accent)
        // Keep the existing non-linkifying renderer; only its link-color role follows the host.
        view.findViewById<TextView>(R.id.updater_notes).setLinkTextColor(accent)
    }

    private fun enabledColor(original: ColorStateList?, color: Int): ColorStateList {
        val disabled = intArrayOf(-android.R.attr.state_enabled)
        val disabledColor = original?.getColorForState(disabled, original.defaultColor) ?: color
        return ColorStateList(arrayOf(disabled, intArrayOf()), intArrayOf(disabledColor, color))
    }

    private fun ripple(color: Int) = ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 0x1f))
}
