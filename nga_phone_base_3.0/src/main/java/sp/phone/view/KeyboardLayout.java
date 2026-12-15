package sp.phone.view;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/** Observe the current window's IME without adding or consuming any insets. */
public class KeyboardLayout extends FrameLayout {

    private int mKeyboardHeight;

    private boolean mKeyboardActive;

    private boolean mStateKnown;

    private ViewTreeObserver mObservedTree;

    private final ViewTreeObserver.OnGlobalLayoutListener mGlobalLayoutListener = this::observeKeyboard;

    private KeyboardLayoutListener mListener;

    public interface KeyboardLayoutListener {
        /**
         * @param isActive       输入法是否激活
         * @param keyboardHeight 输入法面板高度
         */
        void onKeyboardStateChanged(boolean isActive, int keyboardHeight);
    }

    private void observeKeyboard() {
        if (mObservedTree == null) return;
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
        boolean active;
        int height;
        if (insets != null) {
            active = insets.isVisible(WindowInsetsCompat.Type.ime());
            height = active ? insets.getInsets(WindowInsetsCompat.Type.ime()).bottom : 0;
        } else {
            // Pre-insets fallback uses the live window, never a cached physical display height.
            View decor = ((Activity) getContext()).getWindow().getDecorView();
            Rect visible = new Rect();
            decor.getWindowVisibleDisplayFrame(visible);
            int windowHeight = decor.getHeight();
            int hiddenHeight = Math.max(0, windowHeight - visible.bottom);
            int threshold = Math.max((int) (100 * getResources().getDisplayMetrics().density), windowHeight / 5);
            active = hiddenHeight > threshold;
            height = active ? hiddenHeight : 0;
        }
        if (mStateKnown && active == mKeyboardActive && height == mKeyboardHeight) return;
        mStateKnown = true;
        mKeyboardActive = active;
        mKeyboardHeight = height;
        if (mListener != null) mListener.onKeyboardStateChanged(active, height);
    }

    private void registerObserver() {
        ViewTreeObserver tree = getViewTreeObserver();
        if (tree == mObservedTree) return;
        unregisterObserver();
        mObservedTree = tree;
        tree.addOnGlobalLayoutListener(mGlobalLayoutListener);
    }

    private void unregisterObserver() {
        if (mObservedTree != null && mObservedTree.isAlive()) {
            mObservedTree.removeOnGlobalLayoutListener(mGlobalLayoutListener);
        }
        mObservedTree = null;
    }

    public KeyboardLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        registerObserver();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        registerObserver();
        ViewCompat.requestApplyInsets(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        unregisterObserver();
        mStateKnown = false;
        super.onDetachedFromWindow();
    }

    public void setListener(KeyboardLayoutListener listener) {
        if (mListener == listener) return;
        mListener = listener;
        if (listener != null && mStateKnown) listener.onKeyboardStateChanged(mKeyboardActive, mKeyboardHeight);
    }
}
