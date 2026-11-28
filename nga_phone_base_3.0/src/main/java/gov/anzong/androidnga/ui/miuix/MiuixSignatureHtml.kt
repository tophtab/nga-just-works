package gov.anzong.androidnga.ui.miuix

/** Pure signature HTML wrapper; the decoded signature fragment is deliberately passed through. */
object MiuixSignatureHtml {
    @JvmStatic
    fun wrap(
        ngaHtml: String?,
        foregroundHex: String?,
        backgroundHex: String?,
        isMiuix: Boolean,
        borderHex: String?,
    ): String {
        val containerStyle = if (isMiuix) {
            "border: 1px solid #${requireNotNull(borderHex)}; border-radius: 12px; padding: 8px;"
        } else {
            // Preserve even the old whitespace: classic output is an exact compatibility seam.
            "border: 3px solid rgb(204, 204, 204);padding: 2px; "
        }
        return "<HTML> <HEAD><META   http-equiv=Content-Type   content= \"text/html;   charset=utf-8 \">" +
            "<body bgcolor= '#$backgroundHex'>" +
            "<font color='#$foregroundHex' size='2'>" +
            "<div style=\"$containerStyle\">" +
            ngaHtml + "</div></font></body>" +
            "<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>"
    }
}
