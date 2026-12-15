#!/usr/bin/env python3
"""Exercise the real reply toolbar/IME observer with offline Android seams.

No Gradle, network, install, or device use. The source-mode formatting method is
extracted verbatim from TopicPostFragment at execution time, not reimplemented.
The View/IME APIs are deterministic seams; this is not Android UI pixel evidence.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import textwrap
from run_boundary import STUBS, ROOT, MODULE


def replace_one(source, old, new):
    if source.count(old) != 1:
        raise AssertionError(f"Expected one seam anchor: {old!r}")
    return source.replace(old, new, 1)


def java_method(source, name):
    match = re.search(r"public void " + re.escape(name) + r"\([^)]*\)\s*\{", source)
    if not match:
        raise AssertionError(f"Missing production method {name}")
    depth, end = 1, match.end()
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[match.start():end]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path(os.environ.get("TMPDIR", str(Path.home() / ".hermes/cache/scratch"))) / "nga-reply-toolbar-boundary")
    args = parser.parse_args()
    out = args.out.resolve()
    scratch = Path.home() / ".hermes/cache/scratch"
    if not (out == scratch or scratch in out.parents or ROOT / ".hermes" in out.parents):
        raise ValueError("Output must stay in the Hermes scratch or this worktree's .hermes/")
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    classes.mkdir(exist_ok=True)
    stubs = dict(STUBS)
    stubs["android/widget/ScrollView.java"] = """
        package android.widget;
        public class ScrollView extends android.view.ViewGroup {
            public ScrollView(android.content.Context c) { super(c); }
            public void setFillViewport(boolean value) {}
        }
    """
    stubs["sp/phone/view/toolbar/FormattedControlPanel.java"] = """
        package sp.phone.view.toolbar;
        public class FormattedControlPanel extends android.widget.ScrollView {
            public int maxHeight = Integer.MAX_VALUE;
            public int measurements, zeroMeasurements;
            @Override protected void onMeasure(int width, int height) {
                measurements++;
                if (MeasureSpec.getSize(height) == 0) zeroMeasurements++;
                super.onMeasure(width, height);
            }
            public FormattedControlPanel(android.content.Context c) { super(c); }
            public void setPresenter(sp.phone.mvp.contract.TopicPostContract.Presenter p) {}
            public void setMaxHeight(int value) { maxHeight = value; }
        }
    """
    view = stubs["android/view/View.java"]
    view = replace_one(view, "public int getHeight() { return height; }", """
        public int getHeight() { return height; }
        public int measuredHeight, measuredWidth;
        public int getMeasuredHeight() { return measuredHeight; }
        public int getMeasuredWidth() { return measuredWidth; }
        public int getPaddingTop() { return 0; }
        public int bottomPadding;
        public int getPaddingBottom() { return bottomPadding; }
        public final java.util.List<Runnable> animationCallbacks = new java.util.ArrayList<>();
        public void postOnAnimation(Runnable r) { animationCallbacks.add(r); }
        public void advanceFrame() {
            java.util.List<Runnable> frame = new java.util.ArrayList<>(animationCallbacks);
            animationCallbacks.clear();
            for (Runnable r : frame) r.run();
        }
        public int layoutRequests;
        public void requestLayout() { layoutRequests++; }
        public boolean hasWindowFocus() { return true; }
        public void onWindowFocusChanged(boolean value) {}
        public static class MeasureSpec {
            public static final int UNSPECIFIED=0, EXACTLY=0x40000000, AT_MOST=0x80000000;
            public static int makeMeasureSpec(int size,int mode) { return size | mode; }
            public static int getSize(int spec) { return spec & 0x3fffffff; }
            public static int getMode(int spec) { return spec & 0xc0000000; }
        }
        protected void onMeasure(int widthSpec,int heightSpec) {
            measuredWidth = MeasureSpec.getSize(widthSpec);
            int mode = MeasureSpec.getMode(heightSpec);
            measuredHeight = mode==MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec) :
                mode==MeasureSpec.AT_MOST ? Math.min(height,MeasureSpec.getSize(heightSpec)) : height;
        }
        public final void measure(int widthSpec,int heightSpec) { onMeasure(widthSpec,heightSpec); }
    """)
    view = replace_one(view, 'return posted.remove(r);', 'return animationCallbacks.remove(r) || posted.remove(r);')
    stubs["android/view/View.java"] = view
    stubs["android/view/ViewGroup.java"] = replace_one(stubs["android/view/ViewGroup.java"], "public void addView(View v) { children.add(v); v.parent=this; }", """
        public void addView(View v) { children.add(v); v.parent=this; }
        public static class MarginLayoutParams extends LayoutParams { public int topMargin, bottomMargin; }
        public int getChildCount() { return children.size(); }
        public View getChildAt(int index) { return children.get(index); }
    """)
    stubs["android/widget/LinearLayout.java"] = replace_one(stubs["android/widget/LinearLayout.java"], "public LinearLayout(android.content.Context c,android.util.AttributeSet a) { super(c); }", """
        public LinearLayout(android.content.Context c,android.util.AttributeSet a) { super(c); }
        protected void measureChildWithMargins(android.view.View child, int widthSpec,
                int widthUsed, int heightSpec, int heightUsed) {
            int height = child.getLayoutParams().height;
            child.measure(widthSpec,MeasureSpec.makeMeasureSpec(height>=0 ? height : child.height,MeasureSpec.EXACTLY));
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            int sum=0;
            for(android.view.View child:children) {
                if(child.getVisibility()==GONE) continue;
                measureChildWithMargins(child, widthSpec, 0, heightSpec, sum);
                sum+=child.getMeasuredHeight();
            }
            measuredWidth=MeasureSpec.getSize(widthSpec);
            measuredHeight=MeasureSpec.getMode(heightSpec)==MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec) :
                MeasureSpec.getMode(heightSpec)==MeasureSpec.AT_MOST ? Math.min(sum + getPaddingBottom(),MeasureSpec.getSize(heightSpec)) : sum + getPaddingBottom();
        }
    """)
    stubs["android/widget/EditText.java"] = replace_one(stubs["android/widget/EditText.java"], "public int length() { return text.length(); }", """
        public int length() { return text.length(); }
        private boolean showSoftInputOnFocus = true;
        public boolean getShowSoftInputOnFocus() { return showSoftInputOnFocus; }
        public void setShowSoftInputOnFocus(boolean value) { showSoftInputOnFocus = value; }
    """)
    stubs["android/graphics/Rect.java"] = "package android.graphics; public class Rect { public int top,left,right,bottom; public int height() { return bottom-top; } }"
    stubs["android/text/Editable.java"] = """
        package android.text;
        public interface Editable extends CharSequence { Editable replace(int start,int end,CharSequence value); }
    """
    fragment = MODULE / "src/main/java/sp/phone/ui/fragment/TopicPostFragment.java"
    format_method = java_method(fragment.read_text(), "formatBodyText")
    boundary = """
        import android.text.Editable;
        import android.widget.EditText;
        import sp.phone.view.toolbar.ToolbarContainer;
        public final class TopicPostSelectionBoundary {
            private final ToolbarContainer mToolbarContainer;
            private final Body mBodyEditText;
            private final boolean mWysiwyg = false;
            private final Model mBodyModel = new Model();
            private final Spans mBodySpans = new Spans();
            public TopicPostSelectionBoundary(ToolbarContainer toolbar, EditText target) {
                mToolbarContainer=toolbar; mBodyEditText=new Body(target);
            }
            public String source() { return mBodyEditText.value.toString(); }
            static final class Body {
                final EditText target;
                final Buffer value;
                Body(EditText target) { this.target=target;value=new Buffer(target); }
                int getSelectionStart() { return target.getSelectionStart(); }
                int getSelectionEnd() { return target.getSelectionEnd(); }
                boolean hasFocus() { return target.hasFocus(); }
                boolean requestFocus() { return target.requestFocus(); }
                void setSelection(int a,int b) { target.setSelection(a,b); }
                Editable getText() { return value; }
            }
            static final class Buffer implements Editable {
                final EditText target;
                Buffer(EditText target) { this.target=target; }
                public int length() { return target.text.length(); }
                public char charAt(int i) { return target.text.charAt(i); }
                public CharSequence subSequence(int a,int b) { return target.text.substring(a,b); }
                public Editable replace(int a,int b,CharSequence value) {
                    target.text=target.text.substring(0,a)+value+target.text.substring(b);return this;
                }
                public String toString() { return target.text; }
            }
            static final class Model { void format(int a,int b,String open,String close) { throw new AssertionError("Visual rendering is outside this source-mode seam"); } }
            static final class Spans { void apply(Body target,Model model) { throw new AssertionError("Visual rendering is outside this source-mode seam"); } }
        METHOD
        }
    """.replace("METHOD", format_method)
    stubs["TopicPostSelectionBoundary.java"] = boundary
    sources = []
    for relative, content in stubs.items():
        path = out / "stubs" / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(textwrap.dedent(content).strip() + "\n")
        sources.append(path)
    production = [MODULE / "src/main/java/sp/phone/view/toolbar/ToolbarContainer.java", MODULE / "src/main/java/sp/phone/view/KeyboardLayout.java"]
    geometry = MODULE / "src/main/java/sp/phone/view/toolbar/EditorPanelGeometry.java"
    if geometry.exists():
        production.append(geometry)
    helpers = [Path(__file__).with_name("ToolbarBoundaryProbe.java"), Path(__file__).with_name("ReplyToolbarBoundaryProbe.java")]
    jdk = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
    if not (jdk / "bin/javac").is_file():
        raise RuntimeError("Use an already-installed JDK 17; no installation is permitted")
    commands = []
    def run(name, argv):
        argv = list(map(str, argv))
        result = subprocess.run(argv, cwd=ROOT, text=True, capture_output=True, timeout=90)
        log = result.stdout + result.stderr
        (out / (name + ".log")).write_text(log)
        commands.append({"name":name,"argv":argv,"exit_code":result.returncode})
        print(f"{name}: exit={result.returncode}\n{log}")
        return result.returncode
    ui_contracts = MODULE / "src/test/miuix_post_editor/test_reply_ui_contract.py"
    classic_contracts = MODULE / "src/test/miuix_post_editor/test_editor_contract.py"
    code = run("reply-ui-contracts", [sys.executable, ui_contracts])
    if not code:
        code = run("classic-editor-contracts", [sys.executable, classic_contracts])
    if not code:
        code = run("javac", [jdk / "bin/javac", "-encoding", "UTF-8", "-d", classes, *sources, *production, *helpers])
    if not code:
        code = run("reply-regressions", [jdk / "bin/java", "-cp", classes, "ReplyToolbarBoundaryProbe"])
    geometry_test = MODULE / "src/test/java/sp/phone/view/toolbar/EditorPanelGeometryTest.java"
    if not code:
        cache = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"
        jars = []
        for group, name, version in (("junit", "junit", "4.13.2"), ("org.hamcrest", "hamcrest-core", "1.3")):
            candidates = list((cache / group / name / version).glob("*/*.jar"))
            if len(candidates) != 1:
                raise RuntimeError(f"Need one existing cached {group}:{name}:{version}; no download is permitted")
            jars.append(candidates[0])
        cp = os.pathsep.join(map(str, [classes, *jars]))
        code = run("javac-geometry-tests", [jdk / "bin/javac", "-encoding", "UTF-8", "-cp", cp, "-d", classes, geometry_test])
        if not code:
            code = run("junit-geometry", [jdk / "bin/java", "-cp", cp, "org.junit.runner.JUnitCore", "sp.phone.view.toolbar.EditorPanelGeometryTest"])
        if not code:
            result = re.search(r"OK \((\d+) tests?\)", (out / "junit-geometry.log").read_text())
            expected = len(re.findall(r"@Test\s+public\s+void", geometry_test.read_text()))
            if not result or int(result.group(1)) != expected:
                raise AssertionError("Executed JUnit geometry count must match the source test count")
            commands[-1]["passed_tests"] = expected
    observed = [*production, *helpers, fragment, ui_contracts, classic_contracts, geometry_test,
        MODULE / "src/main/java/gov/anzong/androidnga/activity/PostActivity.java",
        MODULE / "src/main/java/gov/anzong/androidnga/ui/miuix/MiuixEditorStyle.kt",
        MODULE / "src/main/java/sp/phone/view/toolbar/FormattedControlPanel.java",
        MODULE / "src/main/res/layout/layout_toolbar_panel_formatted_text.xml", Path(__file__)]
    evidence = {"exit_code":code,"commands":commands,"sources_sha256":{str(path.relative_to(ROOT)):hashlib.sha256(path.read_bytes()).hexdigest() for path in observed},"boundaries":"Real toolbar + IME observer + source formatting method + pure geometry JUnit; deterministic Android seams and source/XML contracts, no UI pixels/Gradle/device"}
    (out / "evidence.json").write_text(json.dumps(evidence, ensure_ascii=False, indent=2) + "\n")
    return code


if __name__ == "__main__":
    sys.exit(main())
