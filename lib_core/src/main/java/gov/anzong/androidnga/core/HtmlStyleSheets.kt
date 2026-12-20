package gov.anzong.androidnga.core

/** Stylesheet for rendered post bodies, next to the shared style.css. */
object HtmlStyleSheets {

    @JvmStatic
    fun select(darkMode: Boolean, miuixStyle: Boolean): String {
        if (miuixStyle) {
            return if (darkMode) "style_miuix_dark.css" else "style_miuix_light.css"
        }
        return if (darkMode) "style_dark.css" else "style_light.css"
    }
}
