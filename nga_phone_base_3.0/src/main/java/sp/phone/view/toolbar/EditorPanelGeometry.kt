package sp.phone.view.toolbar

import kotlin.math.max
import kotlin.math.min

/** Pixel-only policy shared by classic and Miuix toolbar measurement. */
object EditorPanelGeometry {
    /** The caller supplies the viewport before the IME and the measured chrome. */
    @JvmStatic
    fun panelHeight(
        requestedHeight: Int,
        availableHeight: Int,
        chromeHeight: Int,
        preferredBodyHeight: Int,
    ): Int {
        val remaining = max(0, max(0, availableHeight) - max(0, chromeHeight))
        // Keep up to half of a compact slot available for the editor.
        val body = min(max(0, preferredBodyHeight), remaining / 2)
        return min(max(0, requestedHeight), remaining - body)
    }

    /** Compensate a pre-applied inset layout until the IME animation catches up. */
    @JvmStatic
    fun imeTranslation(startTop: Float, endTop: Float, fraction: Float): Float {
        val progress = max(0f, min(1f, fraction))
        return (startTop - endTop) * (1f - progress)
    }
}
