package gov.anzong.androidnga.ui.miuix;

/** Presentation only: never rewrites the subject or action stored in PostParam. */
public final class MiuixPostEditorPresentation {
    private MiuixPostEditorPresentation() { }

    public static boolean showsTitle(String postAction) {
        // Quoted replies already arrive as "reply". Also accept an explicit quote action.
        // Keep modify and unknown actions compatible with the existing subject editor.
        return !"reply".equals(postAction) && !"quote".equals(postAction);
    }
}