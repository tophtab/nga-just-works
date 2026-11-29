package sp.phone.ui.scroll;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class FabScrollControllerTest {
    private final Object page = new Object();
    private final List<Boolean> flips = new ArrayList<>();

    private FabScrollController controller(boolean available) {
        FabScrollController controller = new FabScrollController(available, flips::add);
        controller.setOwner(page);
        return controller;
    }

    @Test public void defaultOffPreservesVisibleAction() {
        FabScrollController c = controller(true);
        c.onScroll(page, 100f, true, false, false);
        assertTrue(c.isVisible());
        assertTrue(flips.isEmpty());
    }

    @Test public void oneEventBeyondTenPixelsFlipsOnlyInItsDirection() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 10f, true, false, false);
        assertTrue("Exactly 10px must not hide", c.isVisible());
        c.onScroll(page, 10.01f, true, false, false);
        assertFalse("A single event past 10px hides", c.isVisible());
        c.onScroll(page, 100f, true, false, false);
        assertFalse(c.isVisible());
        c.onScroll(page, -10f, true, false, false);
        assertFalse("Exactly -10px must not restore", c.isVisible());
        c.onScroll(page, -10.01f, true, false, false);
        assertTrue("The symmetric upward event restores", c.isVisible());
        assertEquals(java.util.Arrays.asList(false, true), flips);
    }

    @Test public void smallDeltasNeverAccumulateInEitherDirection() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        for (int i = 0; i < 100; i++) c.onScroll(page, 10f, true, false, false);
        assertTrue("Repeated +10px events must not accumulate", c.isVisible());
        c.onScroll(page, 11f, true, false, false);
        assertFalse(c.isVisible());
        for (int i = 0; i < 100; i++) c.onScroll(page, -10f, true, false, false);
        assertFalse("Repeated -10px events must not accumulate", c.isVisible());
        c.onScroll(page, -11f, true, false, false);
        assertTrue(c.isVisible());
        assertEquals(java.util.Arrays.asList(false, true), flips);
    }

    @Test public void layoutProgrammaticAndRefreshCannotHide() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 100f, false, false, false);
        c.onScroll(page, 0f, true, false, false);
        c.onScroll(page, 100f, true, false, true);
        assertTrue(c.isVisible());
        assertTrue(flips.isEmpty());
        c.onScroll(page, 100f, false, false, false);
        c.onScroll(page, 101f, true, false, false);
        assertFalse("A user event after programmatic scroll is still independent", c.isVisible());
        assertEquals(java.util.Collections.singletonList(false), flips);
    }

    @Test public void topPageAndSettingOffResetHiddenState() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 11f, true, false, false);
        c.onScroll(page, 0f, false, true, false);
        assertTrue(c.isVisible());
        c.onScroll(page, 11f, true, false, false);
        c.setEnabled(false);
        assertTrue("Disabling must immediately restore the eligible action", c.isVisible());
        c.setEnabled(true);
        c.onScroll(page, 11f, true, false, false);
        c.reset();
        assertTrue(c.isVisible());
        c.onScroll(page, 11f, true, false, false);
        Object nextPage = new Object();
        c.setOwner(nextPage);
        assertTrue(c.isVisible());
        c.onScroll(page, 100f, true, false, false);
        assertTrue("Old page cannot hide current parent's action", c.isVisible());
        c.onScroll(nextPage, 11f, true, false, false);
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

    @Test public void nonFiniteDeltasAreIgnored() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, Float.NaN, true, false, false);
        c.onScroll(page, Float.POSITIVE_INFINITY, true, false, false);
        c.onScroll(page, Float.NEGATIVE_INFINITY, true, false, false);
        assertTrue(c.isVisible());
        c.onScroll(page, 11f, true, false, false);
        assertFalse(c.isVisible());
    }

    @Test public void disposedViewRejectsAllCallbacks() {
        FabScrollController c = controller(true);
        c.setEnabled(true);
        c.onScroll(page, 11f, true, false, false);
        c.close();
        c.setEnabled(false);
        c.setOwner(new Object());
        c.reset();
        c.onScroll(page, -11f, true, true, false);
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
