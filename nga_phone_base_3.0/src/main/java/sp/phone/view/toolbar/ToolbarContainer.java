package sp.phone.view.toolbar;

import android.app.Activity;
import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnFocusChangeListener;
import android.view.View.OnTouchListener;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import gov.anzong.androidnga.R;
import sp.phone.mvp.contract.TopicPostContract.Presenter;
import sp.phone.view.KeyboardLayout;
import sp.phone.view.KeyboardLayout.KeyboardLayoutListener;

public class ToolbarContainer extends LinearLayout
        implements KeyboardLayoutListener, OnFocusChangeListener, OnTouchListener {

    private final Activity mActivity;

    private ViewGroup mActivePanel;

    private Runnable mAdjustImeRunnable;

    private long mImeGeneration;

    private CategoryControlPanel mCategoryPanel;

    private EmoticonControlPanel mEmoticonPanel;

    private EditText mFocusView;

    private FormattedControlPanel mFormattedPanel;

    private Integer mOriginalSoftInputMode;

    private int mKeyboardHeight;

    private Presenter mPresenter;

    public ToolbarContainer(Context context) {
        this(context, null);
    }

    public ToolbarContainer(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mActivity = (Activity) context;
        mKeyboardHeight = getResources().getDimensionPixelSize(R.dimen.bottom_emoticon_min_height);
    }

    @Override
    protected void onFinishInflate() {
        ((KeyboardLayout) findViewById(R.id.keyboard_layout)).setListener(this);
        findViewById(R.id.btn_category).setOnClickListener(v -> toggleCategoryPanel());
        findViewById(R.id.btn_text).setOnClickListener(v -> toggleTextPanel());
        findViewById(R.id.btn_attachment).setOnClickListener(v -> mPresenter.showFilePicker());
        findViewById(R.id.btn_emoticon).setOnClickListener(v -> toggleEmoticonPanel());
        super.onFinishInflate();
    }

    public void setWysiwygToggleListener(@Nullable View.OnClickListener listener) {
        findViewById(R.id.btn_wysiwyg).setOnClickListener(listener);
    }

    public void setPresenter(Presenter presenter) {
        mPresenter = presenter;
    }

    private void toggleCategoryPanel() {
        if (mCategoryPanel == null) {
            ((ViewStub) findViewById(R.id.bottom_category_stub)).inflate();
            mCategoryPanel = findViewById(R.id.bottom_category_panel);
            mCategoryPanel.getLayoutParams().height = mKeyboardHeight;
            mCategoryPanel.setPresenter(mPresenter);
            mPresenter.loadTopicCategory(mCategoryPanel);
        }
        toggleControlPanel(mCategoryPanel);
    }

    private void toggleTextPanel() {
        if (mFormattedPanel == null) {
            ((ViewStub) findViewById(R.id.bottom_text_stub)).inflate();
            mFormattedPanel = findViewById(R.id.panel_super_text);
            mFormattedPanel.getLayoutParams().height = mKeyboardHeight;
            mFormattedPanel.setPresenter(mPresenter);
        }
        toggleControlPanel(mFormattedPanel);
    }

    private void toggleEmoticonPanel() {
        if (mEmoticonPanel == null) {
            ((ViewStub) findViewById(R.id.bottom_emoticon_stub)).inflate();
            mEmoticonPanel = findViewById(R.id.bottom_emoticon_panel);
            mEmoticonPanel.initialize(mKeyboardHeight);
        }
        toggleControlPanel(mEmoticonPanel);
    }

    private void toggleControlPanel(ViewGroup controlPanel) {
        findFocusedEditor();
        cancelImeAdjustment();
        if (mActivePanel == controlPanel && controlPanel.isShown()) {
            requestInputMethod();
            return;
        }
        if (mActivePanel != null) mActivePanel.setVisibility(GONE);
        mActivePanel = controlPanel;
        controlPanel.setVisibility(VISIBLE);
        setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        InputMethodManager imm = inputMethodManager();
        if (imm != null) imm.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        rememberWindowMode();
        ((KeyboardLayout) findViewById(R.id.keyboard_layout)).setListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelImeAdjustment();
        if (mActivePanel != null) mActivePanel.setVisibility(GONE);
        mActivePanel = null;
        mFocusView = null;
        ((KeyboardLayout) findViewById(R.id.keyboard_layout)).setListener(null);
        if (mOriginalSoftInputMode != null) {
            mActivity.getWindow().setSoftInputMode(mOriginalSoftInputMode);
            mOriginalSoftInputMode = null;
        }
        super.onDetachedFromWindow();
    }

    private InputMethodManager inputMethodManager() {
        return (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    private EditText findFocusedEditor() {
        // XML requestFocus may have happened before the Fragment installs its listeners.
        View focused = getRootView().findFocus();
        if (focused instanceof EditText) mFocusView = (EditText) focused;
        return mFocusView;
    }

    private void requestInputMethod() {
        EditText editor = findFocusedEditor();
        InputMethodManager imm = inputMethodManager();
        if (editor == null || imm == null) return;
        if (!editor.hasFocus()) {
            // A spinner/keyboard-accessible panel control may have taken focus. Do not let
            // requestFocus collapse an existing (possibly reversed) title/body selection.
            int start = editor.getSelectionStart();
            int end = editor.getSelectionEnd();
            if (!editor.requestFocus()) return;
            if (start >= 0 && end >= 0) {
                editor.setSelection(Math.min(start, editor.length()), Math.min(end, editor.length()));
            }
        }
        // Install ownership before showSoftInput: visibility can be acknowledged immediately.
        if (mActivePanel != null) adjustImeDelay();
        setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        imm.showSoftInput(editor, 0);
    }

    private void rememberWindowMode() {
        if (mOriginalSoftInputMode == null) {
            mOriginalSoftInputMode = mActivity.getWindow().getAttributes().softInputMode;
        }
    }

    private void setImeAdjustment(int adjustment) {
        rememberWindowMode();
        int current = mActivity.getWindow().getAttributes().softInputMode;
        int mode = (current & ~WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST) | adjustment;
        if (mode != current) mActivity.getWindow().setSoftInputMode(mode);
    }

    private void adjustImeDelay() {
        cancelImeAdjustment();
        final long generation = mImeGeneration;
        final ViewGroup requestedPanel = mActivePanel;
        mAdjustImeRunnable = () -> {
            if (generation != mImeGeneration || requestedPanel != mActivePanel) {
                return;
            }
            // A timeout is not evidence of IME visibility (hardware keyboard/IME refusal).
            // Keep the original panel usable rather than blindly closing any active panel.
            cancelImeAdjustment();
            setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        };
        postDelayed(mAdjustImeRunnable, 500);
    }

    private void cancelImeAdjustment() {
        mImeGeneration++;
        if (mAdjustImeRunnable != null) removeCallbacks(mAdjustImeRunnable);
        mAdjustImeRunnable = null;
    }

    @Override
    public void onKeyboardStateChanged(boolean isActive, int keyboardHeight) {
        if (isActive && mKeyboardHeight < keyboardHeight) {
            mKeyboardHeight = keyboardHeight;
        }
        if (isActive && mAdjustImeRunnable != null) {
            cancelImeAdjustment();
            if (mActivePanel != null) mActivePanel.setVisibility(GONE);
            mActivePanel = null;
            setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    @Override
    public void onFocusChange(View v, boolean hasFocus) {
        if (hasFocus && v instanceof EditText) mFocusView = (EditText) v;
    }

    public boolean onBackPressed() {
        if (mActivePanel == null || !mActivePanel.isShown()) {
            return false;
        }
        cancelImeAdjustment();
        mActivePanel.setVisibility(GONE);
        mActivePanel = null;
        setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        return true;
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            if (v instanceof EditText) mFocusView = (EditText) v;
            if (mActivePanel == null || !mActivePanel.isShown()) {
                setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            } else {
                requestInputMethod();
            }
        }
        return false;
    }
}