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
    }

    /** Keep the original command name, but enforce the current no-delay IME contracts. */
    public static void main(String[] args) {
        ReplyToolbarBoundaryProbe.main(args);
    }
}
