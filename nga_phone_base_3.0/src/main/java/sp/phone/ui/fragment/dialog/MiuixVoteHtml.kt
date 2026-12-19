package sp.phone.ui.fragment.dialog

import java.util.regex.Pattern

/** Miuix-only display copy. The vote generator, controls and ProxyBridge wire data stay intact. */
object MiuixVoteHtml {
    private const val MARKER = "<style id=\"miuix-vote-theme\">"
    private val HEAD_END = Pattern.compile("</head\\s*>", Pattern.CASE_INSENSITIVE)
    private val RGB = Pattern.compile("[0-9a-fA-F]{6}")

    @JvmStatic
    fun apply(html: String, foreground: String?, background: String?, dark: Boolean): String {
        if (foreground == null || background == null
            || !RGB.matcher(foreground).matches() || !RGB.matcher(background).matches()
            || html.contains(MARKER)
        ) {
            return html
        }
        val head = HEAD_END.matcher(html)
        if (!head.find()) return html
        val style = MARKER +
            "html{color-scheme:" + (if (dark) "dark" else "light") + ";}" +
            "body{color:#" + foreground + ";background:#" + background + ";}" +
            ".silver{color:inherit;border-color:currentColor;}a,.red{color:inherit;}" +
            "input,button{font:inherit;color:inherit;accent-color:currentColor;}" +
            "input[type=number],button{background:#" + background +
            ";border:1px solid currentColor;border-radius:16px;min-height:44px;" +
            "padding:8px 12px;box-sizing:border-box;max-width:100%;}" +
            "input[type=number]{min-width:5em;}button{margin-top:12px;}" +
            "input:focus-visible,button:focus-visible{outline:2px solid currentColor;outline-offset:2px;}" +
            "</style>"
        return html.substring(0, head.start()) + style + html.substring(head.start())
    }
}
