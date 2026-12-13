#!/usr/bin/env python3
"""Execute the actual editor toolbar/IME observer with deterministic Android seams.

No Gradle, device, network, or copied toolbar implementation. The stubs model only
view ownership, scheduling, input focus, insets, and the platform IME boundary.
Generated classes and command/source evidence stay inside this worktree.
"""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import textwrap

ROOT = Path(__file__).resolve().parents[4]
MODULE = ROOT / "nga_phone_base_3.0"
OUT = ROOT / "build/editor-toolbar-boundary"
STUBS = {
    "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}",
    "androidx/annotation/NonNull.java": "package androidx.annotation; public @interface NonNull {}",
    "android/util/AttributeSet.java": "package android.util; public interface AttributeSet {}",
    "android/util/DisplayMetrics.java": "package android.util; public class DisplayMetrics { public int heightPixels=1000; public float density=1; }",
    "android/content/res/Resources.java": """
        package android.content.res;
        public class Resources {
            public final android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
            public int getDimensionPixelSize(int id) { return 240; }
            public android.util.DisplayMetrics getDisplayMetrics() { return metrics; }
            public String getString(int id) { return "state-" + id; }
        }
    """,
    "android/content/Context.java": """
        package android.content;
        public class Context {
            public static final String INPUT_METHOD_SERVICE="input_method";
            public android.view.inputmethod.InputMethodManager ime = new android.view.inputmethod.InputMethodManager();
            public final android.content.res.Resources resources = new android.content.res.Resources();
            public Object getSystemService(String name) { return ime; }
            public android.content.res.Resources getResources() { return resources; }
            public String getString(int id) { return resources.getString(id); }
        }
    """,
    "android/graphics/Rect.java": "package android.graphics; public class Rect { public int top,left,right,bottom; }",
    "android/os/Build.java": """
        package android.os;
        public class Build {
            public static class VERSION { public static int SDK_INT=35; }
            public static class VERSION_CODES { public static final int M=23, R=30, VANILLA_ICE_CREAM=35; }
        }
    """,
    "android/view/WindowManager.java": """
        package android.view;
        public interface WindowManager {
            class LayoutParams {
                public static final int SOFT_INPUT_ADJUST_NOTHING=48, SOFT_INPUT_ADJUST_RESIZE=16, SOFT_INPUT_MASK_ADJUST=240;
                public int softInputMode=SOFT_INPUT_ADJUST_RESIZE | 5;
            }
        }
    """,
    "android/view/Window.java": """
        package android.view;
        public class Window {
            public final WindowManager.LayoutParams attrs=new WindowManager.LayoutParams();
            public View decor; public int writes;
            public WindowManager.LayoutParams getAttributes() { return attrs; }
            public void setSoftInputMode(int mode) { attrs.softInputMode=mode; writes++; }
            public View getDecorView() { return decor; }
        }
    """,
    "android/app/Activity.java": """
        package android.app;
        public class Activity extends android.content.Context {
            public final android.view.Window window=new android.view.Window();
            public android.view.Window getWindow() { return window; }
            public android.view.View getCurrentFocus() { return window.decor == null ? null : window.decor.findFocus(); }
        }
    """,
    "android/view/MotionEvent.java": """
        package android.view;
        public class MotionEvent {
            public static final int ACTION_DOWN=0, ACTION_UP=1, ACTION_CANCEL=3;
            private final int action;
            public MotionEvent(int a) { action=a; }
            public int getAction() { return action; }
            public int getActionMasked() { return action; }
        }
    """,
    "android/view/ViewTreeObserver.java": """
        package android.view;
        public class ViewTreeObserver {
            public interface OnGlobalLayoutListener { void onGlobalLayout(); }
            public final java.util.List<OnGlobalLayoutListener> listeners=new java.util.ArrayList<>();
            public void addOnGlobalLayoutListener(OnGlobalLayoutListener l) { listeners.add(l); }
            public void removeOnGlobalLayoutListener(OnGlobalLayoutListener l) { listeners.remove(l); }
            public boolean isAlive() { return true; }
            public void dispatch() { for (OnGlobalLayoutListener l:new java.util.ArrayList<>(listeners)) l.onGlobalLayout(); }
        }
    """,
    "android/view/View.java": """
        package android.view;
        import android.content.Context;
        public class View {
            public static final int VISIBLE=0, INVISIBLE=4, GONE=8;
            public interface OnClickListener { void onClick(View v); }
            public interface OnFocusChangeListener { void onFocusChange(View v, boolean hasFocus); }
            public interface OnTouchListener { boolean onTouch(View v, MotionEvent e); }
            public interface OnAttachStateChangeListener {
                void onViewAttachedToWindow(View v); void onViewDetachedFromWindow(View v);
            }
            protected final Context context;
            public ViewGroup parent; public int id, visibility=VISIBLE, height=1000, visibleBottom=1000;
            public boolean selected, focused, attached=true, enabled=true;
            public CharSequence stateDescription, contentDescription;
            public final java.util.List<Runnable> posted=new java.util.ArrayList<>();
            public final java.util.List<Runnable> allPosted=new java.util.ArrayList<>();
            public final ViewTreeObserver observer=new ViewTreeObserver();
            public androidx.core.view.WindowInsetsCompat insets;
            public androidx.core.view.OnApplyWindowInsetsListener insetsListener;
            public ViewGroup.LayoutParams params=new ViewGroup.LayoutParams();
            private OnClickListener click; private OnFocusChangeListener focus; private OnTouchListener touch;
            public View(Context c) { context=c; }
            public Context getContext() { return context; }
            public android.content.res.Resources getResources() { return context.getResources(); }
            public void setId(int i) { id=i; } public int getId() { return id; }
            public ViewGroup getParent() { return parent; }
            public void setVisibility(int v) { visibility=v; } public int getVisibility() { return visibility; }
            public boolean isShown() { return visibility==VISIBLE && (parent==null || parent.isShown()); }
            public boolean isAttachedToWindow() { return attached; }
            public void setSelected(boolean b) { selected=b; } public boolean isSelected() { return selected; }
            public boolean isEnabled() { return enabled; }
            public void setContentDescription(CharSequence s) { contentDescription=s; }
            public CharSequence getContentDescription() { return contentDescription; }
            public void setOnClickListener(OnClickListener l) { click=l; }
            public boolean performClick() { if(click!=null) { click.onClick(this); return true; } return false; }
            public void setOnFocusChangeListener(OnFocusChangeListener l) { focus=l; }
            public void setOnTouchListener(OnTouchListener l) { touch=l; }
            public boolean dispatchTouchEvent(MotionEvent e) { return touch!=null && touch.onTouch(this,e); }
            public boolean requestFocus() {
                if(!focused) {
                    View current=getRootView().findFocus();
                    if(current!=null) { current.focused=false; if(current.focus!=null) current.focus.onFocusChange(current,false); }
                    focused=true;
                    if(focus!=null) focus.onFocusChange(this,true);
                }
                return true;
            }
            public boolean hasFocus() { return focused; }
            public View findFocus() { return focused ? this : null; }
            public View getRootView() { return parent==null ? this : parent.getRootView(); }
            @SuppressWarnings("unchecked") public <T extends View> T findViewById(int i) { return id==i ? (T)this : null; }
            public ViewGroup.LayoutParams getLayoutParams() { return params; }
            public void setLayoutParams(ViewGroup.LayoutParams p) { params=p; }
            public boolean postDelayed(Runnable r,long ms) { posted.add(r); allPosted.add(r); return true; }
            public boolean removeCallbacks(Runnable r) { return posted.remove(r); }
            public Object getWindowToken() { return this; }
            public ViewTreeObserver getViewTreeObserver() { return observer; }
            public int getHeight() { return height; }
            public void getWindowVisibleDisplayFrame(android.graphics.Rect r) { r.bottom=visibleBottom; }
            protected void onFinishInflate() {} protected void onAttachedToWindow() {} protected void onDetachedFromWindow() {}
            public final void attachForTest() { attached=true; onAttachedToWindow(); }
            public final void detachForTest() { attached=false; onDetachedFromWindow(); }
        }
    """,
    "android/view/ViewGroup.java": """
        package android.view;
        public class ViewGroup extends View {
            public static class LayoutParams { public int height; }
            public final java.util.List<View> children=new java.util.ArrayList<>();
            public ViewGroup(android.content.Context c) { super(c); }
            public void addView(View v) { children.add(v); v.parent=this; }
            @Override public <T extends View> T findViewById(int id) {
                T own=super.findViewById(id); if(own!=null) return own;
                for(View child:children) { T found=child.findViewById(id); if(found!=null) return found; } return null;
            }
            @Override public View findFocus() {
                View own=super.findFocus(); if(own!=null) return own;
                for(View v:children) { View f=v.findFocus(); if(f!=null) return f; } return null;
            }
        }
    """,
    "android/widget/LinearLayout.java": """
        package android.widget;
        public class LinearLayout extends android.view.ViewGroup {
            public LinearLayout(android.content.Context c) { super(c); }
            public LinearLayout(android.content.Context c,android.util.AttributeSet a) { super(c); }
        }
    """,
    "android/widget/FrameLayout.java": """
        package android.widget;
        public class FrameLayout extends android.view.ViewGroup {
            public FrameLayout(android.content.Context c,android.util.AttributeSet a) { super(c); }
        }
    """,
    "android/widget/EditText.java": """
        package android.widget;
        public class EditText extends android.view.View {
            public String text="abcdefghij"; public int start=2,end=6; public boolean collapseOnFocus;
            public EditText(android.content.Context c) { super(c); }
            public int getSelectionStart() { return start; } public int getSelectionEnd() { return end; }
            public int length() { return text.length(); }
            public void setSelection(int a,int b) { if(a<0 || b<0 || a>length() || b>length()) throw new IndexOutOfBoundsException(); start=a;end=b; }
            @Override public boolean requestFocus() {
                if(!focused && collapseOnFocus) { start=length();end=length(); }
                return super.requestFocus();
            }
        }
    """,
    "android/view/ViewStub.java": """
        package android.view;
        public class ViewStub extends View {
            public final View inflated;
            public ViewStub(android.content.Context c,View v) { super(c); inflated=v; }
            public View inflate() { parent.addView(inflated); return inflated; }
        }
    """,
    "android/view/inputmethod/InputMethodManager.java": """
        package android.view.inputmethod;
        public class InputMethodManager {
            public android.view.View lastTarget; public int shows,hides; public boolean accepts=true;
            public Runnable duringShow;
            public boolean showSoftInput(android.view.View target,int flags) {
                lastTarget=target;shows++;if(duringShow!=null) duringShow.run();return accepts;
            }
            public boolean hideSoftInputFromWindow(Object token,int flags) { hides++;return true; }
        }
    """,
    "androidx/core/graphics/Insets.java": """
        package androidx.core.graphics;
        public class Insets { public final int bottom; public Insets(int b) { bottom=b; } }
    """,
    "androidx/core/view/OnApplyWindowInsetsListener.java": """
        package androidx.core.view;
        public interface OnApplyWindowInsetsListener { WindowInsetsCompat onApplyWindowInsets(android.view.View v,WindowInsetsCompat insets); }
    """,
    "androidx/core/view/WindowInsetsCompat.java": """
        package androidx.core.view;
        public class WindowInsetsCompat {
            public final boolean imeVisible; public final int imeBottom;
            public WindowInsetsCompat(boolean visible,int bottom) { imeVisible=visible;imeBottom=bottom; }
            public static class Type { public static int ime() { return 1; } public static int navigationBars() { return 2; } }
            public boolean isVisible(int types) { return imeVisible; }
            public androidx.core.graphics.Insets getInsets(int types) { return new androidx.core.graphics.Insets(types==1 ? imeBottom : 20); }
        }
    """,
    "androidx/core/view/ViewCompat.java": """
        package androidx.core.view;
        public class ViewCompat {
            public static void setStateDescription(android.view.View v,CharSequence s) { v.stateDescription=s; }
            public static WindowInsetsCompat getRootWindowInsets(android.view.View v) { return v.getRootView().insets; }
            public static void setOnApplyWindowInsetsListener(android.view.View v,OnApplyWindowInsetsListener l) { v.insetsListener=l; }
            public static boolean isAttachedToWindow(android.view.View v) { return v.isAttachedToWindow(); }
            public static void requestApplyInsets(android.view.View v) {}
        }
    """,
    "sp/phone/mvp/contract/TopicPostContract.java": """
        package sp.phone.mvp.contract;
        public class TopicPostContract {
            public static class Presenter {
                public int picks;
                public void showFilePicker() { picks++; }
                public void loadTopicCategory(sp.phone.view.toolbar.CategoryControlPanel p) {}
            }
        }
    """,
    "sp/phone/view/toolbar/CategoryControlPanel.java": """
        package sp.phone.view.toolbar;
        public class CategoryControlPanel extends android.view.ViewGroup {
            public CategoryControlPanel(android.content.Context c) { super(c); }
            public void setPresenter(sp.phone.mvp.contract.TopicPostContract.Presenter p) {}
        }
    """,
    "sp/phone/view/toolbar/FormattedControlPanel.java": """
        package sp.phone.view.toolbar;
        public class FormattedControlPanel extends android.view.ViewGroup {
            public FormattedControlPanel(android.content.Context c) { super(c); }
            public void setPresenter(sp.phone.mvp.contract.TopicPostContract.Presenter p) {}
        }
    """,
    "sp/phone/view/toolbar/EmoticonControlPanel.java": """
        package sp.phone.view.toolbar;
        public class EmoticonControlPanel extends android.view.ViewGroup {
            public EmoticonControlPanel(android.content.Context c) { super(c); }
            public void initialize(int height) { getLayoutParams().height=height; }
        }
    """,
}
IDS = ["keyboard_layout", "btn_category", "btn_text", "btn_attachment", "btn_emoticon", "btn_wysiwyg",
       "bottom_category_stub", "bottom_category_panel", "bottom_text_stub", "panel_super_text",
       "bottom_emoticon_stub", "bottom_emoticon_panel", "reply_body_edittext", "reply_titile_edittext"]
STUBS["gov/anzong/androidnga/R.java"] = (
    "package gov.anzong.androidnga; public class R { public static class id { "
    + " ".join(f"public static final int {name}={i + 1};" for i, name in enumerate(IDS))
    + " } public static class dimen { public static final int bottom_emoticon_min_height=1; }"
    + " public static class string { public static final int editor_panel_expanded=1,editor_panel_collapsed=2; } }"
)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    java_home = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
    javac, java = java_home / "bin/javac", java_home / "bin/java"
    if not javac.is_file() or not java.is_file():
        raise SystemExit("Set JAVA_HOME to an installed JDK; this probe never installs one.")
    sources = []
    for name, content in STUBS.items():
        path = OUT / "stubs" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(textwrap.dedent(content).strip() + "\n", encoding="utf-8")
        sources.append(path)
    production = [MODULE / "src/main/java/sp/phone/view/toolbar/ToolbarContainer.java",
                  MODULE / "src/main/java/sp/phone/view/KeyboardLayout.java"]
    probe = Path(__file__).with_name("ToolbarBoundaryProbe.java")
    classes = OUT / "classes"
    classes.mkdir(exist_ok=True)
    commands = [[str(javac), "-encoding", "UTF-8", "-d", str(classes)] + list(map(str, sources + production + [probe])),
                [str(java), "-Djava.io.tmpdir=" + str(OUT), "-cp", str(classes), "ToolbarBoundaryProbe"] + sys.argv[1:]]
    records = []
    for command in commands:
        result = subprocess.run(command, cwd=ROOT, text=True, capture_output=True, timeout=60)
        print(result.stdout, end="")
        print(result.stderr, end="", file=sys.stderr)
        records.append({"command": command, "exit_code": result.returncode,
                        "stdout": result.stdout, "stderr": result.stderr})
        if result.returncode:
            break
    (OUT / "latest.json").write_text(json.dumps({
        "scope": "actual production Java, deterministic Android seams; NOT device/UI verification",
        "sources": {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
                    for path in production + [probe, Path(__file__)]},
        "runs": records,
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    raise SystemExit(records[-1]["exit_code"])


if __name__ == "__main__":
    main()
