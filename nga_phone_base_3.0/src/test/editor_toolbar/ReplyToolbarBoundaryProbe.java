import android.view.MotionEvent;
import android.view.View;
import androidx.core.view.WindowInsetsCompat;
import gov.anzong.androidnga.R;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/** Executes the production toolbar, IME observer, and extracted source-format method. */
public final class ReplyToolbarBoundaryProbe {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void resumed(ToolbarBoundaryProbe.Fixture f, boolean value) {
        try {
            Method method = f.toolbar.getClass().getMethod("setEditorResumed", boolean.class);
            method.invoke(f.toolbar, value);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("The toolbar must have an explicit foreground owner", error);
        }
    }

    private static void closeHasNoTimeout() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        f.click(R.id.btn_text);
        f.click(R.id.btn_text);
        check(!f.format.isShown(), "Explicit close retires the format panel before asking for IME");
        check(f.activity.ime.lastTarget == f.body, "The real body is the IME target");
        check(f.toolbar.posted.isEmpty(), "No delayed retry/fallback may own the handoff");
    }

    private static void lateImeCannotCoverOpenFormatPanel() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        f.click(R.id.btn_text);
        int initialHides = f.activity.ime.hides;
        f.toolbar.onKeyboardStateChanged(true, 340);
        check(f.format.isShown(), "Late IME visibility must not close the current format panel");
        check(f.activity.ime.hides > initialHides, "Late IME visibility must be hidden again by its owner");
        int hides = f.activity.ime.hides;
        f.toolbar.onKeyboardStateChanged(true, 340);
        check(f.activity.ime.hides == hides, "Duplicate visible frames must not cause a hide loop");
        f.toolbar.onKeyboardStateChanged(false, 0);
        f.toolbar.onKeyboardStateChanged(true, 340);
        check(f.activity.ime.hides > hides, "A new visible edge is not an already-acknowledged frame");
        check(f.toolbar.posted.isEmpty(), "Visibility handling is event-driven");
    }

    private static void reversedSelectionSurvivesPanelFocusAndBold() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        f.body.setSelection(8, 3);
        f.click(R.id.btn_text);
        View panelControl = new View(f.activity);
        f.format.addView(panelControl);
        panelControl.requestFocus();
        f.body.setSelection(f.body.length(), f.body.length());
        TopicPostSelectionBoundary fragment = new TopicPostSelectionBoundary(f.toolbar, f.body);
        fragment.formatBodyText("[b]", "[/b]");
        check(fragment.source().equals("abc[b]defgh[/b]ij"), "Bold wraps the original selection, not an empty cursor");
        check(f.body.getSelectionStart() == 8 + "[b]".length(), "Reverse anchor remains reverse after formatting");
        check(f.body.getSelectionEnd() == 3 + "[b]".length(), "Reverse focus remains reverse after formatting");
        check(f.body.hasFocus(), "Formatting can safely refocus the real editor");
        check(f.activity.ime.shows == 0, "Formatting/refocus must not reopen IME over the panel");
        f.click(R.id.btn_text);
        check(!f.format.isShown() && f.activity.ime.lastTarget == f.body, "Closing restores input after bold");
        check(f.body.getSelectionStart() == 8 + "[b]".length(), "Close must not replay the pre-format anchor");
        check(f.body.getSelectionEnd() == 3 + "[b]".length(), "Close must not replay the pre-format focus");
    }

    private static void touchingEditorAndBackRestoreInput() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        f.click(R.id.btn_text);
        f.body.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
        check(!f.format.isShown(), "Touching the editor closes its panel synchronously");
        check(f.activity.ime.shows == 1, "Touch requests IME exactly once");
        f.click(R.id.btn_text);
        check(f.toolbar.onBackPressed(), "First back belongs to the active toolbar panel");
        check(!f.format.isShown() && f.activity.ime.shows == 2, "Back restores editor input");
        check(!f.toolbar.onBackPressed(), "A second back is free for the existing Activity owner");
    }

    private static void backgroundAndDetachedCallbacksCannotRequestInput() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        f.click(R.id.btn_text);
        resumed(f, false);
        int shows = f.activity.ime.shows;
        f.toolbar.onKeyboardStateChanged(true, 340);
        f.body.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
        check(f.activity.ime.shows == shows, "Background callbacks cannot show IME");
        resumed(f, true);
        check(f.format.isShown(), "Foreground restores the existing panel without recreating editor state");
        f.toolbar.detachForTest();
        f.toolbar.onKeyboardStateChanged(true, 340);
        check(f.activity.ime.shows == shows, "Detached callbacks cannot request input");
        check(f.activity.window.attrs.softInputMode == (16 | 5), "Detach restores the exact original window mode");
    }

    private static void liveInsetsIgnoreSystemBarsAndSurviveResize() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        final int[] calls = {0};
        final boolean[] active = {false};
        f.keyboard.setListener((visible, height) -> { calls[0]++; active[0] = visible; });
        f.root.insets = new WindowInsetsCompat(false, 48);
        f.keyboard.getViewTreeObserver().dispatch();
        check(!active[0], "Navigation/system bars are not an IME");
        f.root.height = 600;
        f.root.insets = new WindowInsetsCompat(true, 220);
        f.keyboard.getViewTreeObserver().dispatch();
        check(active[0], "Current IME insets work after short-window resize");
        int delivered = calls[0];
        f.keyboard.getViewTreeObserver().dispatch();
        check(calls[0] == delivered, "Unchanged insets are not a new visibility edge");
        f.root.insets = new WindowInsetsCompat(false, 48);
        f.keyboard.getViewTreeObserver().dispatch();
        check(!active[0], "IME hide is observable without a cached screen-height heuristic");
    }

    private static void shortWindowBoundsTheActualPanel() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        // The seam supplies the single real toolbar row's measured 48px chrome.
        for (View child : f.toolbar.children) child.getLayoutParams().height = 0;
        f.toolbar.findViewById(R.id.btn_category).getLayoutParams().height = 48;
        f.toolbar.setMiuixFormattedPanelHeightLimit(320);
        f.click(R.id.btn_text);
        f.format.getLayoutParams().height = 250;
        f.root.insets = new WindowInsetsCompat(true, 300);
        int width = View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY);
        f.toolbar.measure(width, View.MeasureSpec.makeMeasureSpec(180, View.MeasureSpec.AT_MOST));
        int shortHeight = f.format.getLayoutParams().height;
        check(shortHeight > 0 && shortHeight < 180 - 48,
                "The actual panel must leave chrome and body space in its inset-adjusted constraint");
        f.toolbar.measure(width, View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.AT_MOST));
        check(f.format.getLayoutParams().height > shortHeight,
                "Growing the window recomputes the panel from the live constraint");
        f.toolbar.measure(width, View.MeasureSpec.makeMeasureSpec(180, View.MeasureSpec.AT_MOST));
        check(f.format.getLayoutParams().height == shortHeight,
                "Reversing the resize must not retain the largest keyboard/panel height");
        f.toolbar.measure(width, View.MeasureSpec.makeMeasureSpec(180, View.MeasureSpec.EXACTLY));
        check(f.format.getLayoutParams().height == shortHeight,
                "An exact height constraint must still measure actual chrome, not treat all space as chrome");
    }

    private static void bothEditorsStayBlockedAndOriginalImePreferenceReturns() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        f.click(R.id.btn_text);
        check(!f.body.getShowSoftInputOnFocus() && !f.title.getShowSoftInputOnFocus(),
                "Panel-to-body/title focus moves must not auto-open IME before a listener can react");
        f.click(R.id.btn_text);
        check(f.body.getShowSoftInputOnFocus() && f.title.getShowSoftInputOnFocus(),
                "Both normal editors return on close");
        f.title.setShowSoftInputOnFocus(false);
        f.click(R.id.btn_text);
        f.toolbar.detachForTest();
        check(f.body.getShowSoftInputOnFocus() && !f.title.getShowSoftInputOnFocus(),
                "Detach restores each editor's exact input preference");
    }

    private static void classicReverseTitleAndSynchronousShowRemainOwned() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        f.title.requestFocus();
        f.title.setSelection(8, 3);
        f.title.collapseOnFocus = true;
        f.click(R.id.btn_text);
        View panelControl = new View(f.activity);
        f.format.addView(panelControl);
        panelControl.requestFocus();
        f.activity.ime.duringShow = () -> {
            f.toolbar.onKeyboardStateChanged(true, 320);
            f.click(R.id.btn_category);
        };
        f.click(R.id.btn_text);
        check(f.title.hasFocus() && f.title.getSelectionStart() == 8 && f.title.getSelectionEnd() == 3,
                "Classic title selection stays reversed when focus/IME return");
        check(f.body.getSelectionStart() == 2 && f.body.getSelectionEnd() == 6,
                "Returning to a title must not edit the body selection");
        check(f.category.isShown() && !f.format.isShown(),
                "A synchronous old IME callback cannot retire a newly opened panel");
        check(f.toolbar.posted.isEmpty(), "No pending callback can later close the category panel");
    }

    private static void backgroundToolsCannotLaunchPickerOrInflatePanel() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        resumed(f, false);
        f.click(R.id.btn_attachment);
        f.click(R.id.btn_category);
        check(f.presenter.picks == 0, "Background tool callbacks cannot launch a new picker Activity");
        check(f.category.getParent() == null, "Background callbacks must not inflate/fetch a new panel");
        resumed(f, true);
        f.click(R.id.btn_attachment);
        check(f.presenter.picks == 1, "The same four tools resume normally in foreground");
    }

    private static void keyboardObserverDetachesAndReattachesOnce() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        final int[] calls = {0};
        f.keyboard.setListener((visible, height) -> calls[0]++);
        f.keyboard.detachForTest();
        check(f.keyboard.getViewTreeObserver().listeners.isEmpty(), "The exact observer is removed on detach");
        f.root.insets = new WindowInsetsCompat(true, 240);
        f.keyboard.getViewTreeObserver().dispatch();
        check(calls[0] == 0, "Detached observation cannot send stale input events");
        f.keyboard.attachForTest();
        f.keyboard.attachForTest();
        check(f.keyboard.getViewTreeObserver().listeners.size() == 1, "Reattach must not duplicate observers");
        f.keyboard.getViewTreeObserver().dispatch();
        check(calls[0] == 1, "The reattached observer sees current window insets once");
    }

    private static void visualListenerAndUnavailableImeStayUsable() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        int[] taps = {0};
        f.toolbar.setWysiwygToggleListener(v -> taps[0]++);
        f.click(R.id.btn_text);
        f.click(R.id.btn_wysiwyg);
        check(taps[0] == 1 && f.format.isShown(), "Mode toggle stays with its existing owner and format panel");
        f.toolbar.setWysiwygToggleListener(null);
        f.click(R.id.btn_wysiwyg);
        check(taps[0] == 1, "Retired visual listener must not be called again");
        f.activity.ime.accepts = false;
        f.click(R.id.btn_text);
        check(!f.format.isShown() && f.toolbar.posted.isEmpty(),
                "IME refusal/hardware keyboard must not resurrect a closed panel or schedule a retry");
        f.click(R.id.btn_text);
        check(f.format.isShown(), "The panel can be opened again after an unavailable IME");
    }

    private static ToolbarBoundaryProbe.Fixture formatFixture() {
        ToolbarBoundaryProbe.Fixture f = new ToolbarBoundaryProbe.Fixture();
        for (View child : f.toolbar.children) child.getLayoutParams().height = 0;
        f.toolbar.findViewById(R.id.btn_category).getLayoutParams().height = 48;
        f.toolbar.setMiuixFormattedPanelHeightLimit(320);
        return f;
    }

    private static int measure(ToolbarBoundaryProbe.Fixture f, int available) {
        f.toolbar.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.AT_MOST));
        return f.toolbar.getMeasuredHeight() - 48;
    }

    private static void imeAndTextShareOneSlot() {
        ToolbarBoundaryProbe.Fixture f = formatFixture();
        f.toolbar.onKeyboardStateChanged(true, 300);
        f.click(R.id.btn_text);
        int hides = f.activity.ime.hides;
        StringBuilder trace = new StringBuilder();
        boolean overlap = false;
        for (int ime : new int[] {300, 245, 128, 42, 0}) {
            f.toolbar.onKeyboardStateChanged(ime > 0, ime);
            int panel = measure(f, 640 - ime);
            trace.append(ime).append('/').append(panel).append(' ');
            if (ime + panel > 300) overlap = true;
        }
        System.out.println("trace keyboard/panel " + trace);
        check(!overlap, "A shrinking IME must not reserve a second panel slot");
        check(f.format.isShown() && measure(f, 640) == 300,
                "The last tiny IME frame must not stick as the new panel height");
        check(f.activity.ime.hides == hides, "Shrinking frames must not restart IME dismissal");
    }

    private static void formatMeasuredOnce() {
        ToolbarBoundaryProbe.Fixture f = formatFixture();
        f.click(R.id.btn_text);
        measure(f, 600);
        check(f.format.measurements == 1 && f.format.zeroMeasurements == 0,
                "Visible format content must never be measured at zero before its real height");
        measure(f, 600);
        check(f.format.measurements == 2, "Each traversal measures the active panel once");
    }

    private static void interruptedHideCannotReopenText() {
        ToolbarBoundaryProbe.Fixture f = formatFixture();
        f.toolbar.onKeyboardStateChanged(true, 300);
        f.click(R.id.btn_text);
        f.click(R.id.btn_text);
        f.toolbar.onKeyboardStateChanged(false, 0);
        check(!f.format.isShown() && !f.toolbar.onBackPressed(), "Double tap cancels a pending handoff");
        check(f.body.getShowSoftInputOnFocus(), "Double tap restores original keyboard policy");
        f.toolbar.onKeyboardStateChanged(true, 300);
        f.click(R.id.btn_text);
        check(f.toolbar.onBackPressed(), "Pending format request consumes the first back");
        f.toolbar.onKeyboardStateChanged(false, 0);
        check(!f.format.isShown(), "Stale hidden edge cannot reopen after back");
    }

    private static void compactBodyReservation() {
        ToolbarBoundaryProbe.Fixture f = formatFixture();
        f.click(R.id.btn_text);
        int panel = measure(f, 360);
        check(360 - 48 - panel >= 128 && panel > 0, "Leave room for multiple lines while the format list scrolls");
    }

    private static void editorRowsAndInsetsAreReserved() {
        for (boolean reply : new boolean[]{false, true}) {
            ToolbarBoundaryProbe.Fixture f = formatFixture();
            f.title.setVisibility(reply ? View.GONE : View.VISIBLE);
            f.title.measuredHeight = 64;
            View options = new View(f.activity);
            options.measuredHeight = 56;
            f.root.children.add(f.root.children.indexOf(f.toolbar), options);
            options.parent = f.root;
            android.view.ViewGroup.MarginLayoutParams body = new android.view.ViewGroup.MarginLayoutParams();
            body.topMargin = 12;
            f.body.setLayoutParams(body);
            f.body.measuredHeight = 999; // The weighted editor's old height must never feed back.
            int screen = 464, nav = 24;
            f.toolbar.bottomPadding = nav;
            f.click(R.id.btn_text);
            int menu = measure(f, screen) - nav;
            int bodyHeight = screen - nav - (reply ? 0 : 64) - 56 - 12 - 48 - menu;
            System.out.println("trace short " + (reply ? "reply" : "new") + " body=" + bodyHeight + " menu=" + menu);
            check(bodyHeight >= 128 && menu >= 96, "Weighted body needs its own measured space after fixed siblings");
            f.body.measuredHeight = bodyHeight;
            check(measure(f, screen) == menu + nav, "No oscillation after the weighted body is remeasured");
        }
    }

    private static void finalImeInsetsAndReopenRemainStable() {
        ToolbarBoundaryProbe.Fixture f = formatFixture();
        f.body.setSelection(8, 3);
        f.toolbar.onKeyboardStateChanged(true, 300);
        f.toolbar.bottomPadding = 324;
        f.click(R.id.btn_text);
        int occupied = measure(f, 700);
        f.toolbar.onKeyboardStateChanged(false, 0);
        f.toolbar.bottomPadding = 24;
        check(measure(f, 700) == occupied && occupied == 324, "Single final IME event must replace padding with the menu");
        int requests = f.toolbar.layoutRequests;
        f.toolbar.onKeyboardStateChanged(false, 0);
        check(requests == f.toolbar.layoutRequests, "Duplicate events do not invalidate the panel");
        f.click(R.id.btn_text);
        check(!f.format.isShown() && f.activity.ime.lastTarget == f.body, "Closing gives the keyboard back to the body");
        int waiting = measure(f, 700);
        System.out.println("trace closing before IME " + occupied + " -> " + waiting);
        check(waiting == occupied, "No empty frame between closing the menu and the first keyboard inset");
        f.toolbar.onKeyboardStateChanged(true, 300);
        f.toolbar.bottomPadding = 324;
        check(measure(f, 700) == occupied, "Keyboard replaces panel without extra space");
        f.click(R.id.btn_text);
        f.toolbar.onKeyboardStateChanged(false, 0);
        f.toolbar.bottomPadding = 24;
        check(measure(f, 700) == occupied && f.body.start == 8 && f.body.end == 3, "Reopen keeps the original selection");
    }

    private static void unavailableImeReleasesSlot() {
        for (boolean accepted : new boolean[]{false, true}) {
            ToolbarBoundaryProbe.Fixture f = formatFixture();
            f.toolbar.bottomPadding = 24;
            f.activity.ime.accepts = accepted;
            f.click(R.id.btn_text);
            int open = measure(f, 700);
            f.click(R.id.btn_text);
            check(measure(f, 700) == (accepted ? open : 24), "Only an accepted show can reserve the slot");
            f.toolbar.advanceFrame();
            f.toolbar.advanceFrame();
            check(measure(f, 700) == 24 && f.toolbar.animationCallbacks.isEmpty(), "Hardware keyboard cannot leave a gap");
            check(f.activity.ime.shows == 1 && !f.toolbar.onBackPressed(), "Cleanup must never retry or own back");
        }
    }

    private static void cancelledReturnCannotAffectNewPanel() {
        for (int path = 0; path < 5; path++) {
            ToolbarBoundaryProbe.Fixture f = formatFixture();
            f.click(R.id.btn_text);
            int slot = measure(f, 700);
            f.click(R.id.btn_text);
            check(measure(f, 700) == slot, "Hold geometry while waiting for the keyboard");
            if (path == 0) f.click(R.id.btn_text);
            if (path == 1) f.click(R.id.btn_category);
            if (path == 2) resumed(f, false);
            if (path == 3) f.toolbar.detachForTest();
            if (path == 4) f.toolbar.onWindowFocusChanged(false);
            f.toolbar.advanceFrame();
            f.toolbar.advanceFrame();
            check(f.toolbar.animationCallbacks.isEmpty(), "No pending cleanup after handoff interruption");
            check(measure(f, 700) == (path < 2 ? slot : 0), "Keep only the new owner or release on exit");
            check(f.format.isShown() == (path == 0) && f.category.isShown() == (path == 1), "Stale cleanup must not close a new panel");
        }
    }

    private static void touchHandoffKeepsBodyStable() {
        ToolbarBoundaryProbe.Fixture f = formatFixture();
        f.click(R.id.btn_text);
        int slot = measure(f, 700);
        f.body.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
        check(!f.format.isShown() && f.body.getShowSoftInputOnFocus(), "Release input policy before EditText touch handling");
        check(measure(f, 700) == slot, "Touch must not move the target while placing the caret");
        f.body.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
        f.toolbar.onKeyboardStateChanged(true, slot);
        f.toolbar.bottomPadding = slot;
        check(measure(f, 700) == slot && f.toolbar.animationCallbacks.isEmpty(), "One inset takes over on touch");
    }

    private static void gradualImeReturnMustNotCollapseOrResizeSlot() {
        ToolbarBoundaryProbe.Fixture f = formatFixture();
        f.toolbar.onKeyboardStateChanged(true, 300);
        f.click(R.id.btn_text);
        f.toolbar.onKeyboardStateChanged(false, 0);
        f.toolbar.bottomPadding = 24;
        int occupied = measure(f, 700);
        f.click(R.id.btn_text);
        StringBuilder trace = new StringBuilder();
        for (int ime : new int[]{0, 25, 95, 180, 260, 300}) {
            f.toolbar.bottomPadding = 24 + ime;
            f.toolbar.onKeyboardStateChanged(ime > 0, ime);
            int actual = measure(f, 700);
            trace.append(ime).append('/').append(actual).append(' ');
            check(actual == occupied, "Partial show must retain remaining slot " + trace);
            f.toolbar.advanceFrame();
        }
        System.out.println("trace keyboard/occupied " + trace);
        check(f.format.getVisibility() == View.GONE && !f.toolbar.onBackPressed(), "Release after full show");
    }

    private static void touchWaitsForReleaseWithoutMovingTheCaret() {
        ToolbarBoundaryProbe.Fixture f = formatFixture();
        f.click(R.id.btn_text);
        int slot = measure(f, 700);
        f.body.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
        for (int i=0; i<4; i++) f.toolbar.advanceFrame();
        check(measure(f, 700)==slot, "Do not expire before ACTION_UP requests the keyboard");
        f.body.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_CANCEL));
        check(measure(f, 700)==0 && f.toolbar.animationCallbacks.isEmpty(), "Touch cancellation must release immediately");
    }

    public static void main(String[] args) {
        Map<String, Runnable> tests = new LinkedHashMap<>();
        tests.put("no-delayed-handoff", ReplyToolbarBoundaryProbe::closeHasNoTimeout);
        tests.put("late-ime", ReplyToolbarBoundaryProbe::lateImeCannotCoverOpenFormatPanel);
        tests.put("reverse-selection-bold", ReplyToolbarBoundaryProbe::reversedSelectionSurvivesPanelFocusAndBold);
        tests.put("touch-back", ReplyToolbarBoundaryProbe::touchingEditorAndBackRestoreInput);
        tests.put("foreground-detach", ReplyToolbarBoundaryProbe::backgroundAndDetachedCallbacksCannotRequestInput);
        tests.put("live-insets", ReplyToolbarBoundaryProbe::liveInsetsIgnoreSystemBarsAndSurviveResize);
        tests.put("short-window", ReplyToolbarBoundaryProbe::shortWindowBoundsTheActualPanel);
        tests.put("editor-ime-preference", ReplyToolbarBoundaryProbe::bothEditorsStayBlockedAndOriginalImePreferenceReturns);
        tests.put("classic-title-sync-callback", ReplyToolbarBoundaryProbe::classicReverseTitleAndSynchronousShowRemainOwned);
        tests.put("background-tools", ReplyToolbarBoundaryProbe::backgroundToolsCannotLaunchPickerOrInflatePanel);
        tests.put("observer-lifecycle", ReplyToolbarBoundaryProbe::keyboardObserverDetachesAndReattachesOnce);
        tests.put("visual-hardware-ime", ReplyToolbarBoundaryProbe::visualListenerAndUnavailableImeStayUsable);
        tests.put("ime-single-slot", ReplyToolbarBoundaryProbe::imeAndTextShareOneSlot);
        tests.put("measure-once", ReplyToolbarBoundaryProbe::formatMeasuredOnce);
        tests.put("cancel-pending", ReplyToolbarBoundaryProbe::interruptedHideCannotReopenText);
        tests.put("body-reserve", ReplyToolbarBoundaryProbe::compactBodyReservation);
        tests.put("short-editor-rows", ReplyToolbarBoundaryProbe::editorRowsAndInsetsAreReserved);
        tests.put("final-insets-reopen", ReplyToolbarBoundaryProbe::finalImeInsetsAndReopenRemainStable);
        tests.put("unavailable-ime-release", ReplyToolbarBoundaryProbe::unavailableImeReleasesSlot);
        tests.put("handoff-interruptions", ReplyToolbarBoundaryProbe::cancelledReturnCannotAffectNewPanel);
        tests.put("touch-handoff", ReplyToolbarBoundaryProbe::touchHandoffKeepsBodyStable);
        tests.put("gradual-return", ReplyToolbarBoundaryProbe::gradualImeReturnMustNotCollapseOrResizeSlot);
        tests.put("long-touch-cancel", ReplyToolbarBoundaryProbe::touchWaitsForReleaseWithoutMovingTheCaret);
        int failures = 0;
        for (Map.Entry<String, Runnable> test : tests.entrySet()) {
            try {
                test.getValue().run();
                System.out.println("PASS " + test.getKey());
            } catch (AssertionError error) {
                failures++;
                System.out.println("FAIL " + test.getKey() + ": " + error.getMessage());
            }
        }
        if (failures > 0) throw new AssertionError(failures + " reply toolbar regressions failed");
        System.out.println("All " + tests.size() + " reply toolbar regressions passed");
    }
}
