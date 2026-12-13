import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import gov.anzong.androidnga.R;
import sp.phone.mvp.contract.TopicPostContract.Presenter;
import sp.phone.view.KeyboardLayout;
import sp.phone.view.toolbar.CategoryControlPanel;
import sp.phone.view.toolbar.EmoticonControlPanel;
import sp.phone.view.toolbar.FormattedControlPanel;
import sp.phone.view.toolbar.ToolbarContainer;

import java.util.LinkedHashMap;
import java.util.Map;

/** Runs the real ToolbarContainer and KeyboardLayout, not a copied controller. */
public final class ToolbarBoundaryProbe {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    static final class Toolbar extends ToolbarContainer {
        Toolbar(Activity activity) { super(activity, null); }
        void inflate() { super.onFinishInflate(); }
    }

    static final class Fixture {
        final Activity activity = new Activity();
        final LinearLayout root = new LinearLayout(activity);
        final Toolbar toolbar = new Toolbar(activity);
        final KeyboardLayout keyboard = new KeyboardLayout(activity, null);
        final Presenter presenter = new Presenter();
        final EditText body = new EditText(activity);
        final EditText title = new EditText(activity);
        final CategoryControlPanel category = new CategoryControlPanel(activity);
        final FormattedControlPanel format = new FormattedControlPanel(activity);
        final EmoticonControlPanel emoticon = new EmoticonControlPanel(activity);

        Fixture() {
            activity.window.decor = root;
            body.setId(R.id.reply_body_edittext);
            title.setId(R.id.reply_titile_edittext);
            root.addView(title);
            root.addView(body);
            root.addView(toolbar);
            keyboard.setId(R.id.keyboard_layout);
            toolbar.addView(keyboard);
            for (int id : new int[]{R.id.btn_category, R.id.btn_text, R.id.btn_attachment, R.id.btn_emoticon, R.id.btn_wysiwyg}) {
                View button = new View(activity);
                button.setId(id);
                toolbar.addView(button);
            }
            stub(R.id.bottom_category_stub, R.id.bottom_category_panel, category);
            stub(R.id.bottom_text_stub, R.id.panel_super_text, format);
            stub(R.id.bottom_emoticon_stub, R.id.bottom_emoticon_panel, emoticon);
            // XML requestFocus runs before Fragment installs its listeners.
            body.requestFocus();
            toolbar.inflate();
            toolbar.setPresenter(presenter);
            body.setOnFocusChangeListener(toolbar);
            title.setOnFocusChangeListener(toolbar);
            body.setOnTouchListener(toolbar);
            title.setOnTouchListener(toolbar);
            toolbar.attachForTest();
            keyboard.attachForTest();
        }

        void stub(int stubId, int panelId, ViewGroup panel) {
            panel.setId(panelId);
            panel.setVisibility(View.GONE);
            ViewStub stub = new ViewStub(activity, panel);
            stub.setId(stubId);
            toolbar.addView(stub);
        }

        void click(int id) { toolbar.findViewById(id).performClick(); }
        int adjustMode() { return activity.window.attrs.softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST; }
        Runnable latestTimeout() {
            check(!toolbar.allPosted.isEmpty(), "IME request should have a bounded fallback");
            return toolbar.allPosted.get(toolbar.allPosted.size() - 1);
        }
    }

    static void staleTimeoutCannotCloseNewFormatPanel() {
        Fixture f = new Fixture();
        f.toolbar.onFocusChange(f.body, true);
        f.click(R.id.btn_emoticon);
        f.click(R.id.btn_emoticon);
        Runnable oldTimeout = f.latestTimeout();
        f.click(R.id.btn_text);
        check(f.format.isShown(), "new format panel is visible before the obsolete IME callback");
        oldTimeout.run(); // Even an already-dequeued cancelled callback must be harmless.
        check(f.format.isShown(), "obsolete emoticon-to-IME timeout must not close the new format panel");
        check(f.adjustMode() == WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
                "obsolete timeout must not replace the new panel's window avoidance policy");
    }

    static void visibilityCompletesWithoutWaitingForTimeout() {
        Fixture f = new Fixture();
        f.toolbar.onFocusChange(f.body, true);
        f.click(R.id.btn_emoticon);
        f.click(R.id.btn_emoticon);
        Runnable timeout = f.latestTimeout();
        f.toolbar.onKeyboardStateChanged(true, 320);
        check(!f.emoticon.isShown(), "observed IME visibility must retire the requested panel immediately");
        check(f.toolbar.posted.isEmpty(), "visibility acknowledgement must remove the pending fallback");
        f.click(R.id.btn_text);
        timeout.run();
        check(f.format.isShown(), "an acknowledged IME callback cannot close a later panel");
    }

    static void unavailableImeKeepsThePanel() {
        Fixture f = new Fixture();
        f.toolbar.onFocusChange(f.body, true);
        f.click(R.id.btn_emoticon);
        f.activity.ime.accepts = false;
        f.click(R.id.btn_emoticon);
        f.latestTimeout().run();
        check(f.emoticon.isShown(), "IME denial/timeout must keep the still-usable panel");
        check(f.adjustMode() == WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
                "failed IME handoff must restore panel avoidance");
    }

    static void initialXmlFocusIsAValidImeTarget() {
        Fixture f = new Fixture();
        f.click(R.id.btn_emoticon);
        f.click(R.id.btn_emoticon);
        check(f.activity.ime.lastTarget == f.body,
                "requestFocus in XML predates listeners: resolve the currently focused editor, never null");
        check(f.body.start == 2 && f.body.end == 6, "IME handoff must preserve the body selection");
    }

    static void restoreFocusDoesNotCollapseTitleSelection() {
        Fixture f = new Fixture();
        f.title.requestFocus();
        f.title.setSelection(8, 3);
        f.title.collapseOnFocus = true;
        f.click(R.id.btn_text);
        View panelControl = new View(f.activity);
        f.format.addView(panelControl);
        panelControl.requestFocus();
        f.click(R.id.btn_text);
        check(f.title.focused, "keyboard return restores the last focused editable, not a panel control");
        check(f.title.start == 8 && f.title.end == 3, "focus restoration preserves reversed title selection");
        check(f.body.start == 2 && f.body.end == 6, "title handoff must not touch body selection");
    }

    static void backRestoresWindowAndInvalidatesPendingWork() {
        Fixture f = new Fixture();
        f.toolbar.onFocusChange(f.body, true);
        f.click(R.id.btn_emoticon);
        f.click(R.id.btn_emoticon);
        Runnable timeout = f.latestTimeout();
        check(f.toolbar.onBackPressed(), "back consumes a visible editor panel");
        check(f.adjustMode() == WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                "back must return IME avoidance to the page");
        check(f.toolbar.posted.isEmpty(), "back cancels pending IME callbacks");
        check(!f.toolbar.onBackPressed(), "second back is delegated to the page");
        f.click(R.id.btn_text);
        timeout.run();
        check(f.format.isShown(), "callback cancelled by back must not affect reopened panels");
    }

    static void detachRestoresOriginalWindowPolicy() {
        Fixture f = new Fixture();
        int original = f.activity.window.attrs.softInputMode;
        f.toolbar.onFocusChange(f.body, true);
        f.click(R.id.btn_emoticon);
        f.click(R.id.btn_emoticon);
        Runnable timeout = f.latestTimeout();
        f.toolbar.detachForTest();
        check(f.activity.window.attrs.softInputMode == original, "detach restores the captured full soft-input mode");
        check(!f.emoticon.isShown(), "detached panels must not return selected on reattachment");
        int writes = f.activity.window.writes;
        timeout.run();
        check(f.activity.window.writes == writes, "detached timeout cannot mutate the host window");
    }

    static void windowStateBitsSurvivePanelAndImeChanges() {
        Fixture f = new Fixture();
        f.toolbar.onFocusChange(f.body, true);
        f.click(R.id.btn_text);
        check((f.activity.window.attrs.softInputMode & 15) == 5,
                "panel switch preserves unrelated soft-input state flags");
        f.click(R.id.btn_text);
        check((f.activity.window.attrs.softInputMode & 15) == 5,
                "IME switch preserves unrelated soft-input state flags");
    }

    static void synchronousVisibilityCannotLeaveAnOrphanedTimeout() {
        Fixture f = new Fixture();
        f.toolbar.onFocusChange(f.body, true);
        f.click(R.id.btn_emoticon);
        f.activity.ime.duringShow = () -> f.toolbar.onKeyboardStateChanged(true, 320);
        f.click(R.id.btn_emoticon);
        check(!f.emoticon.isShown() && f.toolbar.posted.isEmpty(),
                "register the pending handoff before showSoftInput can acknowledge visibility");
    }

    static void fieldTouchRequestsImeWithoutConsumingSelectionGesture() {
        Fixture f = new Fixture();
        f.toolbar.onFocusChange(f.body, true);
        f.click(R.id.btn_text);
        boolean consumed = f.body.dispatchTouchEvent(new android.view.MotionEvent(android.view.MotionEvent.ACTION_UP));
        check(!consumed, "toolbar must leave native selection/touch dispatch to EditText");
        check(f.activity.ime.lastTarget == f.body, "touching the body requests IME while panel is open");
    }

    public static void main(String[] args) {
        Map<String, Runnable> tests = new LinkedHashMap<>();
        tests.put("visual-toggle", () -> {
            Fixture f = new Fixture();
            int[] taps = {0};
            f.toolbar.setWysiwygToggleListener(v -> taps[0]++);
            f.click(R.id.btn_text);
            f.click(R.id.btn_wysiwyg);
            check(taps[0] == 1 && f.format.isShown(), "toggle once without closing the format panel");
            f.toolbar.setWysiwygToggleListener(null);
            f.click(R.id.btn_wysiwyg);
            check(taps[0] == 1, "retired listener received another toggle");
        });
        tests.put("stale-timeout", ToolbarBoundaryProbe::staleTimeoutCannotCloseNewFormatPanel);
        tests.put("visibility-ack", ToolbarBoundaryProbe::visibilityCompletesWithoutWaitingForTimeout);
        tests.put("ime-unavailable", ToolbarBoundaryProbe::unavailableImeKeepsThePanel);
        tests.put("xml-focus", ToolbarBoundaryProbe::initialXmlFocusIsAValidImeTarget);
        tests.put("selection", ToolbarBoundaryProbe::restoreFocusDoesNotCollapseTitleSelection);
        tests.put("back", ToolbarBoundaryProbe::backRestoresWindowAndInvalidatesPendingWork);
        tests.put("detach", ToolbarBoundaryProbe::detachRestoresOriginalWindowPolicy);
        tests.put("window-bits", ToolbarBoundaryProbe::windowStateBitsSurvivePanelAndImeChanges);
        tests.put("sync-visibility", ToolbarBoundaryProbe::synchronousVisibilityCannotLeaveAnOrphanedTimeout);
        tests.put("native-touch", ToolbarBoundaryProbe::fieldTouchRequestsImeWithoutConsumingSelectionGesture);
        int failures = 0;
        int executed = 0;
        for (Map.Entry<String, Runnable> test : tests.entrySet()) {
            if (args.length != 0 && !java.util.Arrays.asList(args).contains(test.getKey())) continue;
            executed++;
            try {
                test.getValue().run();
                System.out.println("PASS " + test.getKey());
            } catch (AssertionError error) {
                failures++;
                System.out.println("FAIL " + test.getKey() + ": " + error.getMessage());
            }
        }
        check(executed > 0, "select at least one known scenario");
        System.out.println("Actual production Java / Android boundary seams: " + executed + " scenarios, " + failures + " failures (no device)");
        if (failures != 0) System.exit(1);
    }
}
