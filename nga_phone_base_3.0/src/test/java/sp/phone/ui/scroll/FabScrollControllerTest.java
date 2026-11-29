package sp.phone.ui.scroll;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class FabScrollControllerTest {
    private final Object page = new Object();
    private final List<Boolean> flips = new ArrayList<>();

    private FabScrollController controller(boolean available) {
        FabScrollController controller = new FabScrollController(24f, available, flips::add);
        controller.setOwner(page);
        return controller;
    }

    @Test public void defaultOffPreservesVisibleAction() {
        FabScrollController c = controller(true);
        c.onScroll(page, 100f, true, false, false);
        assertTrue(c.isVisible());
        assertTrue(flips.isEmpty());
    }

    @Test public void downAccumulatesThresholdAndUpRestoresOnlyOnce() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 10f, true, false, false);
        c.onScroll(page, 13f, true, false, false);
        assertTrue(c.isVisible());
        c.onScroll(page, 1f, true, false, false);
        assertFalse("Consumed downward user scroll must hide at 24px", c.isVisible());
        for (int i = 0; i < 100; i++) c.onScroll(page, 1f, true, false, false);
        c.onScroll(page, -23f, true, false, false);
        assertFalse(c.isVisible());
        c.onScroll(page, -1f, true, false, false);
        assertTrue(c.isVisible());
        assertEquals(java.util.Arrays.asList(false, true), flips);
    }

    @Test public void reversalDiscardsPreviousDirectionDistance() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 23f, true, false, false);
        c.onScroll(page, -2f, true, false, false);
        c.onScroll(page, 2f, true, false, false);
        assertTrue(c.isVisible());
        c.onScroll(page, 22f, true, false, false);
        assertFalse(c.isVisible());
    }

    @Test public void layoutProgrammaticAndRefreshCannotHide() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 100f, false, false, false);
        c.onScroll(page, 0f, true, false, false);
        c.onScroll(page, 100f, true, false, true);
        assertTrue(c.isVisible());
        assertTrue(flips.isEmpty());
        c.onScroll(page, 23f, true, false, false);
        c.onScroll(page, 1f, false, false, false);
        c.onScroll(page, 1f, true, false, false);
        assertTrue("Programmatic movement breaks accumulation", c.isVisible());
    }

    @Test public void topPageAndSettingOffResetHiddenStateAndDistance() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 24f, true, false, false);
        c.onScroll(page, 0f, false, true, false);
        assertTrue(c.isVisible());
        c.onScroll(page, 24f, true, false, false);
        c.setEnabled(false);
        assertTrue("Disabling must immediately restore the eligible action", c.isVisible());
        c.setEnabled(true);
        c.onScroll(page, 23f, true, false, false);
        c.reset();
        c.onScroll(page, 1f, true, false, false);
        assertTrue(c.isVisible());
        c.onScroll(page, 24f, true, false, false);
        Object nextPage = new Object();
        c.setOwner(nextPage);
        assertTrue(c.isVisible());
        c.onScroll(page, 100f, true, false, false);
        assertTrue("Old page cannot hide current parent's action", c.isVisible());
        c.onScroll(nextPage, 24f, true, false, false);
        assertFalse(c.isVisible());
        c.onScroll(page, -100f, true, true, false);
        assertFalse("Old page cannot restore current parent's action either", c.isVisible());
    }

    @Test public void absentCachedOrPermissionHiddenActionNeverAppears() {
        FabScrollController c = controller(false);
        c.setEnabled(true);
        c.onScroll(page, 100f, true, false, false);
        c.onScroll(page, -100f, true, true, false);
        c.setEnabled(false);
        c.reset();
        c.setOwner(new Object());
        assertFalse(c.isVisible());
        assertTrue(flips.isEmpty());
    }

    @Test public void customThresholdAndNonFiniteDeltas() {
        FabScrollController c = new FabScrollController(48f, true, flips::add);
        c.setOwner(page);
        c.setEnabled(true);
        c.onScroll(page, Float.NaN, true, false, false);
        c.onScroll(page, Float.POSITIVE_INFINITY, true, false, false);
        c.onScroll(page, 24f, true, false, false);
        assertTrue(c.isVisible());
        c.onScroll(page, 24f, true, false, false);
        assertFalse(c.isVisible());
    }

    @Test public void disposedViewRejectsAllCallbacks() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 24f, true, false, false);
        c.close();
        c.setEnabled(false);
        c.setOwner(new Object());
        c.reset();
        c.onScroll(page, -24f, true, true, false);
        assertEquals(java.util.Collections.singletonList(false), flips);
    }

    @Test public void recyclerFlingMustOriginateInUserDrag() {
        RecyclerUserScrollSource source = new RecyclerUserScrollSource();
        source.onSettling();
        assertFalse("Programmatic smooth-scroll is not user fling", source.isUserScroll());
        source.onDragStarted();
        assertTrue(source.isUserScroll());
        source.onSettling();
        assertTrue(source.isUserScroll());
        source.onIdle();
        assertFalse(source.isUserScroll());
        source.onDragStarted();
        source.cancel();
        source.onSettling();
        assertFalse(source.isUserScroll());
    }
}
