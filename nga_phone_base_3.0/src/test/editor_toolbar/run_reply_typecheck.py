#!/usr/bin/env python3
"""Compile the changed reply Java/Kotlin against existing SDK and cached Miuix.

No Gradle/network/device. Reuses only dependency/compiler paths from the existing
successful W06 receipt; recompiles current sources into isolated Hermes scratch.
The unrelated presenter/menu/category/emoticon/theme APIs are explicit fixtures.
R is compile-only; aapt2 compiles the changed XML but this is not a resource link
or a full Android build and it does not claim rendered UI/IME execution.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path.home() / ".hermes/cache/scratch/nga-reply-editor-typecheck")
    parser.add_argument("--baseline-report", type=Path, default=ROOT / "build/miuix-post-editor-offline/evidence.json")
    args = parser.parse_args()
    out = args.out.resolve()
    scratch = Path.home() / ".hermes/cache/scratch"
    if not (out == scratch or scratch in out.parents):
        raise ValueError("Typecheck output must stay in Hermes scratch")
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    classes.mkdir(exist_ok=True)
    baseline = json.loads(args.baseline_report.read_text())
    if baseline.get("exit_code") != 0 or not baseline.get("ui_typechecked"):
        raise RuntimeError("Need the existing successful local W06 UI compiler receipt; never invoke Gradle or fetch artifacts")
    stage = next(s for s in baseline["stages"] if s["name"] == "kotlinc-ui")
    kotlin_command = list(stage["argv"])
    cp_index = kotlin_command.index("-classpath") + 1
    original_classes = Path(kotlin_command[kotlin_command.index("-d") + 1])
    cp = [str(classes) if Path(entry) == original_classes else entry for entry in kotlin_command[cp_index].split(os.pathsep)]
    for path in cp:
        if not Path(path).exists():
            raise RuntimeError(f"Missing cached dependency: {path}")
    cache = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"
    annotation_jars = list((cache / "androidx.annotation/annotation-jvm/1.10.0").glob("*/*.jar"))
    if len(annotation_jars) != 1:
        raise RuntimeError("Need the existing annotation 1.10.0 cache; no download is permitted")
    cp.append(str(annotation_jars[0]))
    fragment_aars = list((cache / "androidx.fragment/fragment/1.5.4").glob("*/*.aar"))
    if len(fragment_aars) != 1:
        raise RuntimeError("Need the existing fragment 1.5.4 cache; no install/download is permitted")
    fragment_jar = out / "fragment-1.5.4.jar"
    with zipfile.ZipFile(fragment_aars[0]) as archive:
        fragment_jar.write_bytes(archive.read("classes.jar"))
    cp.append(str(fragment_jar))
    jdk = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
    java_sources = [MAIN / "java/sp/phone/view/toolbar/ToolbarContainer.java",
        MAIN / "java/sp/phone/view/toolbar/FormattedControlPanel.java",
        MAIN / "java/sp/phone/view/toolbar/EditorPanelGeometry.java",
        MAIN / "java/sp/phone/view/KeyboardLayout.java",
        MAIN / "java/sp/phone/mvp/contract/TopicPostContract.java",
        MAIN / "java/gov/anzong/androidnga/ui/miuix/MiuixPostEditorPresentation.java"]
    kotlin_sources = [Path(path) for path in kotlin_command if path.endswith(".kt")]
    fixtures = {
        "gov/anzong/androidnga/http/OnHttpCallBack.java": "package gov.anzong.androidnga.http; public interface OnHttpCallBack<T> {}",
        "sp/phone/param/PostParam.java": "package sp.phone.param; public class PostParam {}",
        "sp/phone/task/TopicPostTask.java": "package sp.phone.task; public class TopicPostTask { public interface CallBack {} }",
        "sp/phone/view/toolbar/CategoryControlPanel.java": "package sp.phone.view.toolbar; public class CategoryControlPanel extends android.widget.FrameLayout implements gov.anzong.androidnga.http.OnHttpCallBack<java.util.List<String>> { public CategoryControlPanel(android.content.Context c) { super(c); } public void setPresenter(sp.phone.mvp.contract.TopicPostContract.Presenter p) {} }",
        "sp/phone/view/toolbar/EmoticonControlPanel.java": "package sp.phone.view.toolbar; public class EmoticonControlPanel extends android.widget.FrameLayout { public EmoticonControlPanel(android.content.Context c) { super(c); } public void initialize(int height) {} }",
        "sp/phone/view/toolbar/MiuixFormatMenu.java": "package sp.phone.view.toolbar; public class MiuixFormatMenu extends android.widget.FrameLayout { public MiuixFormatMenu(android.content.Context c) { super(c); } public void setPresenter(sp.phone.mvp.contract.TopicPostContract.Presenter p) {} public void setPanelActive(boolean active) {} }",
        "sp/phone/theme/ThemeManager.java": "package sp.phone.theme; public class ThemeManager { public static ThemeManager getInstance() { return new ThemeManager(); } public boolean isMiuixStyle() { return true; } }",
    }
    resources = {}
    for source in java_sources + kotlin_sources:
        for kind, name in re.findall(r"(?<!android\.)\bR\.([A-Za-z_0-9]+)\.([A-Za-z_0-9]+)", source.read_text()):
            resources.setdefault(kind, set()).add(name)
    fixtures["gov/anzong/androidnga/R.java"] = "package gov.anzong.androidnga; public final class R {" + "".join(
        "public static final class " + kind + " {" + "".join(f"public static final int {name}={index + 1};" for index, name in enumerate(sorted(names))) + "}"
        for kind, names in sorted(resources.items())) + "}\n"
    fixture_sources = []
    for relative, content in fixtures.items():
        path = out / "fixtures" / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content + "\n")
        fixture_sources.append(path)
    commands = []
    def run(name, argv):
        argv = list(map(str, argv))
        result = subprocess.run(argv, cwd=ROOT, capture_output=True, text=True, timeout=120)
        log = result.stdout + result.stderr
        (out / (name + ".log")).write_text(log)
        commands.append({"name":name,"argv":argv,"exit_code":result.returncode})
        print(f"{name}: exit={result.returncode}\n{log}")
        return result.returncode
    code = run("javac-native-reply", [jdk / "bin/javac", "-proc:none", "-encoding", "UTF-8", "-cp", os.pathsep.join(cp), "-d", classes, *fixture_sources, *java_sources])
    kotlin_command[cp_index] = os.pathsep.join(cp)
    kotlin_command[kotlin_command.index("-d") + 1] = str(classes)
    if not code:
        code = run("kotlinc-editor-style", kotlin_command)
    if not code:
        expected = ["gov/anzong/androidnga/ui/miuix/MiuixEditorStyle.class", "sp/phone/view/toolbar/ToolbarContainer.class", "sp/phone/view/toolbar/FormattedControlPanel.class", "sp/phone/view/KeyboardLayout.class"]
        for relative in expected:
            if not (classes / relative).is_file():
                raise AssertionError(f"Compiler did not produce current source class: {relative}")
        commands[-1]["verified_classes"] = expected
    xml = MAIN / "res/layout/layout_toolbar_panel_formatted_text.xml"
    aapt2 = next(s for s in baseline["stages"] if s["name"] == "aapt2-editor-xml")["argv"][0]
    resource_out = out / "resources"
    resource_out.mkdir(exist_ok=True)
    if not code:
        code = run("aapt2-format-panel", [aapt2, "compile", "-o", resource_out, xml])
        if not code and len(list(resource_out.glob("*.flat"))) != 1:
            raise AssertionError("aapt2 must emit exactly the changed format layout")
    evidence = {"exit_code":code,"commands":commands,
        "source_sha256":{str(path.relative_to(ROOT)):hashlib.sha256(path.read_bytes()).hexdigest() for path in [*java_sources,*kotlin_sources,xml,Path(__file__)]},
        "scope":"Current Java/Kotlin + real SDK37.2/Compose1.13.0-rc01/Miuix0.9.5-rc01 cache; unrelated app APIs and R are compile fixtures; no Gradle/device/full resource link"}
    (out / "evidence.json").write_text(json.dumps(evidence, ensure_ascii=False, indent=2) + "\n")
    return code


if __name__ == "__main__":
    sys.exit(main())
