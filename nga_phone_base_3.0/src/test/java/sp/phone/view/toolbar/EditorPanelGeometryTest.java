package sp.phone.view.toolbar;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Pure pixel geometry: callers pass the already inset-adjusted editor constraint once. */
public class EditorPanelGeometryTest {
    @Test public void tallEditorKeepsRequestedPanelHeight() {
        assertEquals(250, EditorPanelGeometry.panelHeight(250, 600, 48, 72));
    }

    @Test public void shortEditorLeavesBodyAndFourToolsVisible() {
        int panel = EditorPanelGeometry.panelHeight(250, 180, 48, 72);
        assertTrue(panel > 0);
        assertTrue(panel < 250);
        assertTrue(180 - 48 - panel >= (180 - 48) / 3);
    }

    @Test public void eachResizeRecomputesInsteadOfKeepingLargestKeyboardHeight() {
        int portrait = EditorPanelGeometry.panelHeight(360, 700, 48, 72);
        int landscape = EditorPanelGeometry.panelHeight(360, 180, 48, 72);
        assertTrue(landscape < portrait);
        assertEquals(portrait, EditorPanelGeometry.panelHeight(360, 700, 48, 72));
    }

    @Test public void actualChromeAndFontScaleReducePanelNotBodyToZero() {
        int normal = EditorPanelGeometry.panelHeight(250, 240, 48, 72);
        int largeText = EditorPanelGeometry.panelHeight(250, 240, 80, 112);
        assertTrue(largeText < normal);
        assertTrue(240 - 80 - largeText > 0);
    }

    @Test public void noSpaceAndInvalidInputsNeverBecomeNegative() {
        assertEquals(0, EditorPanelGeometry.panelHeight(250, 40, 48, 72));
        assertEquals(0, EditorPanelGeometry.panelHeight(-1, 240, 48, 72));
        assertEquals(0, EditorPanelGeometry.panelHeight(250, -1, 48, 72));
    }

    @Test public void tinyConstrainedViewportStillHasScrollablePanelAndBody() {
        int panel = EditorPanelGeometry.panelHeight(250, 100, 48, 72);
        assertTrue(panel > 0);
        assertTrue(100 - 48 - panel > 0);
    }

    @Test public void imeAnimationCompensatesPreappliedInsetsAndResetsAtBothEnds() {
        assertEquals(80f, EditorPanelGeometry.imeTranslation(500f, 420f, 0f), 0f);
        assertEquals(40f, EditorPanelGeometry.imeTranslation(500f, 420f, 0.5f), 0f);
        assertEquals(0f, EditorPanelGeometry.imeTranslation(500f, 420f, 1f), 0f);
        assertEquals(80f, EditorPanelGeometry.imeTranslation(500f, 420f, -0.5f), 0f);
        assertEquals(0f, EditorPanelGeometry.imeTranslation(500f, 420f, 1.5f), 0f);
    }

    @Test public void reversalStartsAtTheCurrentVisualPositionAndEqualSlotsStayStill() {
        float interrupted = 420f + EditorPanelGeometry.imeTranslation(500f, 420f, 0.25f);
        assertEquals(480f, interrupted, 0f);
        assertEquals(interrupted, 500f + EditorPanelGeometry.imeTranslation(interrupted, 500f, 0f), 0f);
        assertEquals(-10f, EditorPanelGeometry.imeTranslation(interrupted, 500f, 0.5f), 0f);
        assertEquals(0f, EditorPanelGeometry.imeTranslation(interrupted, 500f, 1f), 0f);
        assertEquals(0f, EditorPanelGeometry.imeTranslation(420f, 420f, 0.5f), 0f);
    }
}
