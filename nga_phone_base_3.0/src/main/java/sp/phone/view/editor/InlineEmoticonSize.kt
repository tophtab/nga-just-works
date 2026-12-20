package sp.phone.view.editor

import gov.anzong.androidnga.common.util.EmoticonUtils
import kotlin.math.max
import kotlin.math.min

/** Converts the article's CSS image dimensions to native display pixels. */
class InlineEmoticonSize(
    assetPath: String?,
    configuredWidth: Int,
    sourceWidth: Int,
    sourceHeight: Int,
    density: Float,
    availableWidth: Int,
) {
    @JvmField
    val width: Int

    @JvmField
    val height: Int

    init {
        val cssWidth = if (EmoticonUtils.usesConfiguredWidth(assetPath)) configuredWidth else sourceWidth
        width = max(1, min(availableWidth, Math.round(cssWidth * density)))
        height = max(1, Math.round(sourceHeight.toFloat() * width / sourceWidth))
    }
}
