package sp.phone.view.toolbar;

/** Pixel-only policy shared by classic and Miuix toolbar measurement. */
public final class EditorPanelGeometry {
    private EditorPanelGeometry() { }

    /** The caller supplies the viewport before the IME and the measured chrome. */
    public static int panelHeight(int requestedHeight, int availableHeight, int chromeHeight, int preferredBodyHeight) {
        int remaining = Math.max(0, Math.max(0, availableHeight) - Math.max(0, chromeHeight));
        // Keep up to half of a compact slot available for the editor.
        int body = Math.min(Math.max(0, preferredBodyHeight), remaining / 2);
        return Math.min(Math.max(0, requestedHeight), remaining - body);
    }

    /** Compensate a pre-applied inset layout until the IME animation catches up. */
    public static float imeTranslation(float startTop, float endTop, float fraction) {
        float progress = Math.max(0f, Math.min(1f, fraction));
        return (startTop - endTop) * (1f - progress);
    }
}
