package gov.anzong.androidnga.ui.miuix

/** Presentation only: never rewrites the subject or action stored in PostParam. */
object MiuixPostEditorPresentation {
    @JvmStatic
    fun showsTitle(postAction: String?): Boolean {
        // Quoted replies already arrive as "reply". Also accept an explicit quote action.
        // Keep modify and unknown actions compatible with the existing subject editor.
        return postAction != "reply" && postAction != "quote"
    }
}
