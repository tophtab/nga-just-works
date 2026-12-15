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

import java.util.LinkedHashMap;
import java.util.Map;

import gov.anzong.androidnga.R;
import sp.phone.mvp.contract.TopicPostContract.Presenter;
import sp.phone.view.KeyboardLayout;
import sp.phone.view.KeyboardLayout.KeyboardLayoutListener;

public class ToolbarContainer extends LinearLayout
        implements KeyboardLayoutListener, OnFocusChangeListener, OnTouchListener {

    private final Activity mActivity;

    private ViewGroup mActivePanel;

    private CategoryControlPanel mCategoryPanel;

    private EmoticonControlPanel mEmoticonPanel;

    private EditText mFocusView;

    private FormattedControlPanel mFormattedPanel;

    private Integer mOriginalSoftInputMode;

    // Preferred panel height, separate from the part still occupied by the IME.
    private int mKeyboardHeight;
    private int mVisibleImeHeight;
    private ViewGroup mReturningPanel;
    private int mReturnHeight;
    private boolean mPlacingCursor;
    private Runnable mReleaseFrame;

    private int mMiuixFormattedPanelHeightLimit;

    private int mSelectionStart = -1;

    private int mSelectionEnd = -1;

    private boolean mImeHideReasserted;

    private boolean mEditorResumed = true;

    private boolean mDetached;

    private boolean mRestoringSelection;

    private final Map<EditText, Boolean> mSuppressedImeEditors = new LinkedHashMap<>();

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
        findViewById(R.id.btn_attachment).setOnClickListener(v -> {
            if (canUseTools()) mPresenter.showFilePicker();
        });
        findViewById(R.id.btn_emoticon).setOnClickListener(v -> toggleEmoticonPanel());
        super.onFinishInflate();
    }

    public void setWysiwygToggleListener(@Nullable View.OnClickListener listener) {
        findViewById(R.id.btn_wysiwyg).setOnClickListener(listener);
    }

    public void setPresenter(Presenter presenter) {
        mPresenter = presenter;
    }

    private boolean canUseTools() {
        return !mDetached && mEditorResumed && hasWindowFocus() && mPresenter != null;
    }

    private void toggleCategoryPanel() {
        if (!canUseTools()) return;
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
        if (!canUseTools()) return;
        if (mFormattedPanel == null) {
            ((ViewStub) findViewById(R.id.bottom_text_stub)).inflate();
            mFormattedPanel = findViewById(R.id.panel_super_text);
            mFormattedPanel.getLayoutParams().height = mKeyboardHeight;
            mFormattedPanel.setFillViewport(true);
            if (mMiuixFormattedPanelHeightLimit > 0) {
                mFormattedPanel.setMaxHeight(mMiuixFormattedPanelHeightLimit);
            }
            mFormattedPanel.setPresenter(mPresenter);
        }
        toggleControlPanel(mFormattedPanel);
    }

    /** Miuix adds a style cap; both appearances also respect their actual editor viewport. */
    public void setMiuixFormattedPanelHeightLimit(int heightPx) {
        mMiuixFormattedPanelHeightLimit = Math.max(0, heightPx);
        // Edge-to-edge editors receive one pre-layout IME snapshot from the inset owner.
        // The legacy observer reports raw heights (including navigation) after layout.
        if (mMiuixFormattedPanelHeightLimit > 0) {
            ((KeyboardLayout) findViewById(R.id.keyboard_layout)).setListener(null);
        }
        if (mFormattedPanel != null && mMiuixFormattedPanelHeightLimit > 0) {
            mFormattedPanel.setMaxHeight(mMiuixFormattedPanelHeightLimit);
        }
    }

    // In fragment_topic_post the weighted body precedes us. Once LinearLayout encounters
    // that weight it passes the whole inner constraint to subsequent siblings. Only the
    // already measured fixed rows and margins reduce the slot, never the previous body.
    private int fixedEditorHeight() {
        if (!(getParent() instanceof LinearLayout)) return 0;
        LinearLayout editor = (LinearLayout) getParent();
        int fixed = 0;
        for (int i = 0; i < editor.getChildCount(); i++) {
            View row = editor.getChildAt(i);
            if (row == this) break;
            if (row.getVisibility() == GONE) continue;
            if (row.getId() != R.id.reply_body_edittext) fixed += row.getMeasuredHeight();
            ViewGroup.LayoutParams params = row.getLayoutParams();
            if (params instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                fixed += margins.topMargin + margins.bottomMargin;
            }
        }
        return fixed;
    }

    @Override
    protected void measureChildWithMargins(View child, int widthSpec, int widthUsed,
                                           int heightSpec, int heightUsed) {
        // LinearLayout has measured the tools when it reaches the active panel. Size that
        // child directly, avoiding a zero-height traversal of the ScrollView and Compose.
        if ((child == mActivePanel || child == mReturningPanel) && MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
            int availableHeight = MeasureSpec.getSize(heightSpec);
            int chrome = heightUsed + getPaddingTop() + getPaddingBottom();
            boolean miuix = mMiuixFormattedPanelHeightLimit > 0;
            if (miuix) chrome += fixedEditorHeight();
            int requested = child == mReturningPanel ? mReturnHeight : mKeyboardHeight;
            if (child == mFormattedPanel && miuix) {
                requested = Math.min(requested, mMiuixFormattedPanelHeightLimit);
            }
            int body = Math.round((miuix ? 160 : 72) * getResources().getDisplayMetrics().density);
            // The viewport or bottom padding already accounts for the live IME. Compute
            // one stable slot for the complete handoff, then reveal only its free part.
            int ime = miuix ? mVisibleImeHeight : 0;
            int slot = EditorPanelGeometry.panelHeight(requested, availableHeight + ime, chrome, body);
            child.getLayoutParams().height = Math.max(0, slot - ime);
        }
        super.measureChildWithMargins(child, widthSpec, widthUsed, heightSpec, heightUsed);
    }

    private void toggleEmoticonPanel() {
        if (!canUseTools()) return;
        if (mEmoticonPanel == null) {
            ((ViewStub) findViewById(R.id.bottom_emoticon_stub)).inflate();
            mEmoticonPanel = findViewById(R.id.bottom_emoticon_panel);
            mEmoticonPanel.initialize(mKeyboardHeight);
        }
        toggleControlPanel(mEmoticonPanel);
    }

    private void toggleControlPanel(ViewGroup controlPanel) {
        if (!canUseTools()) return;
        releaseHandoff();
        if (mActivePanel == null) captureEditorSelection(findFocusedEditor());
        if (mActivePanel == controlPanel && controlPanel.isShown()) {
            requestInputMethod();
            return;
        }
        if (mActivePanel != null) mActivePanel.setVisibility(GONE);
        mActivePanel = controlPanel;
        mImeHideReasserted = mVisibleImeHeight > 0;
        suppressEditorIme(mFocusView);
        // Block both before any panel-driven focus change (classic title -> body included).
        for (int id : new int[]{R.id.reply_body_edittext, R.id.reply_titile_edittext}) {
            View editor = getRootView().findViewById(id);
            if (editor instanceof EditText) suppressEditorIme((EditText) editor);
        }
        controlPanel.setVisibility(VISIBLE);
        setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        hidePanelIme();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mDetached = false;
        rememberWindowMode();
        if (mMiuixFormattedPanelHeightLimit == 0) {
            ((KeyboardLayout) findViewById(R.id.keyboard_layout)).setListener(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        mDetached = true;
        releaseHandoff();
        mVisibleImeHeight = 0;
        closeControlPanel();
        mFocusView = null;
        mSelectionStart = mSelectionEnd = -1;
        ((KeyboardLayout) findViewById(R.id.keyboard_layout)).setListener(null);
        if (mOriginalSoftInputMode != null) {
            mActivity.getWindow().setSoftInputMode(mOriginalSoftInputMode);
            mOriginalSoftInputMode = null;
        }
        super.onDetachedFromWindow();
    }

    /** Keep anchor/focus order: a reverse selection is not a normalized cursor range. */
    private void captureEditorSelection(@Nullable EditText editor) {
        if (editor == null) return;
        mFocusView = editor;
        mSelectionStart = Math.max(0, Math.min(editor.getSelectionStart(), editor.length()));
        mSelectionEnd = Math.max(0, Math.min(editor.getSelectionEnd(), editor.length()));
    }

    public void restoreEditorSelection() {
        if (!canUseTools()) return;
        if (mActivePanel == null || mFocusView == null || mSelectionStart < 0 || mSelectionEnd < 0) return;
        mSelectionStart = Math.min(mSelectionStart, mFocusView.length());
        mSelectionEnd = Math.min(mSelectionEnd, mFocusView.length());
        suppressEditorIme(mFocusView);
        mRestoringSelection = true;
        try {
            if (!mFocusView.hasFocus()) mFocusView.requestFocus();
        } finally {
            mRestoringSelection = false;
        }
        mFocusView.setSelection(mSelectionStart, mSelectionEnd);
    }

    public void captureCurrentEditorSelection() {
        if (mActivePanel != null) captureEditorSelection(findFocusedEditor());
    }

    private InputMethodManager inputMethodManager() {
        return (InputMethodManager) mActivity.getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    private EditText findFocusedEditor() {
        // XML requestFocus may have happened before the Fragment installs its listeners.
        View focused = getRootView().findFocus();
        if (focused instanceof EditText) mFocusView = (EditText) focused;
        return mFocusView;
    }

    private void requestInputMethod() {
        if (!canUseTools()) return;
        EditText editor = findFocusedEditor();
        InputMethodManager imm = inputMethodManager();
        if (mActivePanel != null) restoreEditorSelection();
        beginHandoff(false);
        setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (editor == null || imm == null) {
            releaseHandoff();
            return;
        }
        if (!editor.hasFocus()) {
            // A spinner/keyboard-accessible panel control may have taken focus. Do not let
            // requestFocus collapse an existing (possibly reversed) title/body selection.
            int start = editor.getSelectionStart();
            int end = editor.getSelectionEnd();
            if (!editor.requestFocus()) {
                releaseHandoff();
                return;
            }
            if (start >= 0 && end >= 0) {
                editor.setSelection(Math.min(start, editor.length()), Math.min(end, editor.length()));
            }
        }
        // Retire panel ownership before showSoftInput; its callback may be synchronous.
        if (!imm.showSoftInput(editor, 0)) releaseHandoff();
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

    private void suppressEditorIme(@Nullable EditText editor) {
        if (editor == null || mSuppressedImeEditors.containsKey(editor)) return;
        mSuppressedImeEditors.put(editor, editor.getShowSoftInputOnFocus());
        editor.setShowSoftInputOnFocus(false);
    }

    private void restoreEditorIme() {
        for (Map.Entry<EditText, Boolean> entry : mSuppressedImeEditors.entrySet()) {
            entry.getKey().setShowSoftInputOnFocus(entry.getValue());
        }
        mSuppressedImeEditors.clear();
    }

    private void hidePanelIme() {
        InputMethodManager imm = inputMethodManager();
        if (imm != null) imm.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    // Revoke menu interaction synchronously. Keep its measured slot through the first
    // traversal only, unless the system takes over with a real keyboard animation.
    private void beginHandoff(boolean placingCursor) {
        if (mMiuixFormattedPanelHeightLimit == 0 || mActivePanel == null
                || mActivePanel.getMeasuredHeight() <= 0 || mVisibleImeHeight > 0) {
            closeControlPanel();
            return;
        }
        mReturnHeight = mActivePanel.getMeasuredHeight();
        mPlacingCursor = placingCursor;
        mReturningPanel = mActivePanel;
        mActivePanel = null;
        mImeHideReasserted = false;
        mReturningPanel.setVisibility(INVISIBLE);
        restoreEditorIme();
        if (!placingCursor) scheduleHandoffCleanup();
    }

    // Only a geometry fallback for an IME that accepts showSoftInput but sends no
    // insets. A changed height supersedes the old callback. Never issue a second show.
    private void scheduleHandoffCleanup() {
        if (mReturningPanel == null || mPlacingCursor) return;
        if (mReleaseFrame != null) removeCallbacks(mReleaseFrame);
        mReleaseFrame = new Runnable() {
            private boolean traversed;
            @Override public void run() {
                if (mReleaseFrame != this) return;
                if (traversed) {
                    releaseHandoff();
                } else {
                    traversed = true;
                    postOnAnimation(this);
                }
            }
        };
        postOnAnimation(mReleaseFrame);
    }

    private void releaseHandoff() {
        if (mReleaseFrame != null) removeCallbacks(mReleaseFrame);
        mReleaseFrame = null;
        mReturnHeight = 0;
        mPlacingCursor = false;
        if (mReturningPanel != null) mReturningPanel.setVisibility(GONE);
        mReturningPanel = null;
    }

    private void closeControlPanel() {
        ViewGroup panel = mActivePanel;
        mActivePanel = null;
        mImeHideReasserted = false;
        if (panel != null) panel.setVisibility(GONE);
        restoreEditorIme();
    }

    /** Fragment lifecycle, not a timer, owns whether any input request may run. */
    public void setEditorResumed(boolean resumed) {
        mEditorResumed = resumed;
        if (!resumed) releaseHandoff();
        if (mDetached || mActivePanel == null) return;
        if (resumed) restoreEditorSelection();
        mImeHideReasserted = false;
        hidePanelIme();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) releaseHandoff();
        if (hasWindowFocus && mEditorResumed && !mDetached && mActivePanel != null) {
            mImeHideReasserted = false;
            hidePanelIme();
        }
    }

    @Override
    public void onKeyboardStateChanged(boolean isActive, int keyboardHeight) {
        if (mDetached) return;
        int visibleHeight = isActive ? Math.max(0, keyboardHeight) : 0;
        if (visibleHeight != mVisibleImeHeight) {
            mVisibleImeHeight = visibleHeight;
            if (mReturningPanel != null) {
                if (visibleHeight >= mReturnHeight || visibleHeight == 0) releaseHandoff();
                else scheduleHandoffCleanup();
            }
            if (mActivePanel == null && mReturningPanel == null) {
                // A last partial frame must not turn the next format menu into a sliver.
                if (visibleHeight > 0) mKeyboardHeight = Math.max(visibleHeight,
                        getResources().getDimensionPixelSize(R.dimen.bottom_emoticon_min_height));
            } else if (mMiuixFormattedPanelHeightLimit > 0) {
                requestLayout();
            }
        }
        if (!isActive) mImeHideReasserted = false;
        if (isActive && mActivePanel != null && mEditorResumed && hasWindowFocus() && !mImeHideReasserted) {
            // Reject a late show from selection handles/focus. A new hide/show edge may
            // reassert this, but repeated visible frames never schedule a hide loop.
            mImeHideReasserted = true;
            hidePanelIme();
        }
    }

    @Override
    public void onFocusChange(View v, boolean hasFocus) {
        if (hasFocus && v instanceof EditText) {
            if (!mRestoringSelection) {
                mFocusView = (EditText) v;
                if (mActivePanel != null) captureEditorSelection(mFocusView);
            }
            if (mActivePanel != null) suppressEditorIme((EditText) v);
        }
    }

    public boolean onBackPressed() {
        if (mActivePanel == null || !mActivePanel.isShown()) {
            return false;
        }
        requestInputMethod();
        return true;
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if (!canUseTools()) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && mActivePanel != null) {
            // Release before EditText handles the touch so its own cursor/focus behavior wins.
            beginHandoff(true);
            setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) releaseHandoff();
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            if (mPlacingCursor) {
                mPlacingCursor = false;
                scheduleHandoffCleanup();
            }
            if (v instanceof EditText) captureEditorSelection((EditText) v);
            if (mActivePanel == null || !mActivePanel.isShown()) {
                setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            } else {
                requestInputMethod();
            }
        }
        return false;
    }
}
