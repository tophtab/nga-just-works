#!/usr/bin/env python3
"""Offline JVM menu verification. No Gradle, installs, network or device access.

Extract the production file's marked non-UI contract verbatim and compile the real
Presenter interface. Only its unrelated DTO/callback types and resource IDs are
resolution fixtures. Compose Snapshot state, Kotlin and JUnit are cached real jars.
This executes menu dispatch/session policy, not Android rendering or IME behavior.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"
MENU = MAIN / "java/sp/phone/view/toolbar/MiuixFormatMenu.kt"
CONTRACT = MAIN / "java/sp/phone/mvp/contract/TopicPostContract.java"
TEST = ROOT / "nga_phone_base_3.0/src/test/java/sp/phone/view/toolbar/MiuixFormatMenuTest.kt"
SCRATCH = Path(tempfile.gettempdir())
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
JDK = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))


def artifact(group: str, name: str, version: str, ext: str = "jar") -> Path:
    paths = sorted((CACHE / group / name / version).glob(f"*/*.{ext}"))
    if len(paths) != 1:
        raise RuntimeError(f"Expected one cached {group}:{name}:{version}: {paths}")
    return paths[0]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path)
    parser.add_argument("--mutation", choices=("royalblue", "stale", "active"))
    args = parser.parse_args()
    out = args.out.resolve() if args.out else Path(tempfile.mkdtemp(prefix="nga-format-jvm-", dir=SCRATCH))
    if not out.is_relative_to(SCRATCH.resolve()):
        raise ValueError("Generated files must stay in the authorized scratch directory")
    out.mkdir(parents=True, exist_ok=True)
    sources, classes = out / "sources", out / "classes"
    sources.mkdir(exist_ok=True)
    classes.mkdir(exist_ok=True)
    steps = []

    def emit(name: str, content: str) -> Path:
        path = sources / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        return path

    def step(command: list, name: str) -> int:
        command = [str(value) for value in command]
        result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
        (out / f"{name}.log").write_text(result.stdout + result.stderr)
        steps.append({"name": name, "argv": command, "exit_code": result.returncode})
        print(f"{name}: exit={result.returncode}")
        if result.stdout or result.stderr:
            print(result.stdout + result.stderr)
        return result.returncode

    stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
    annotations = artifact("org.jetbrains", "annotations", "23.0.0")
    coroutines = artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0")
    compiler = [artifact("org.jetbrains.kotlin", name, version) for name, version in (
        ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
        ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
        ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"),
    )] + [coroutines, annotations]
    dependencies = [stdlib, annotations,
        Path.home() / "Library/Android/sdk/platforms/android-37.2/android.jar",
        artifact("junit", "junit", "4.13.2"),
        artifact("org.hamcrest", "hamcrest-core", "1.3"),
        artifact("androidx.collection", "collection-jvm", "1.6.0"),
    ]
    for name in ("runtime-android", "runtime-annotation-android"):
        aar = artifact("androidx.compose.runtime", name, "1.13.0-rc01", "aar")
        jar = out / f"{name}.jar"
        with zipfile.ZipFile(aar) as archive:
            jar.write_bytes(archive.read("classes.jar"))
        dependencies.append(jar)
    cp = os.pathsep.join(map(str, dependencies + [classes]))
    emit("gov/anzong/androidnga/http/OnHttpCallBack.java", "package gov.anzong.androidnga.http; public interface OnHttpCallBack<T> {}")
    emit("sp/phone/param/PostParam.java", "package sp.phone.param; public class PostParam {}")
    emit("sp/phone/task/TopicPostTask.java", "package sp.phone.task; public class TopicPostTask { public interface CallBack {} }")
    names = sorted(set(re.findall(r"R\.string\.([A-Za-z_0-9]+)", MENU.read_text())))
    emit("gov/anzong/androidnga/R.java", "package gov.anzong.androidnga; public final class R { public static final class string {" +
        "".join(f"public static final int {name}={index + 1};" for index, name in enumerate(names)) + "} }")
    java_sources = sorted(sources.rglob("*.java")) + [CONTRACT]
    code = step([JDK / "bin/javac", "-encoding", "UTF-8", "-cp", cp, "-d", classes] + java_sources, "javac-contract")
    marker = "// Pure menu contract:"
    original = MENU.read_text()
    if original.count(marker) != 1:
        raise ValueError("The pure contract marker must be unique")
    pure = original[original.index(marker):]
    mutations = {
        "royalblue": ("0xFF4169E1.toInt()", "0xFF3759E5.toInt()"),
        "stale": ("if (!enabled || ticket !== picker) return", "if (!enabled) return"),
        "active": ("panelVisible && boundPresenter != null && canApply()", "boundPresenter != null && canApply()"),
    }
    if args.mutation:
        old, new = mutations[args.mutation]
        if pure.count(old) != 1:
            raise ValueError("Mutation must change one exact production guard/value")
        pure = pure.replace(old, new)
    model = emit("EditorFormatMenuContract.kt", "package sp.phone.view.toolbar\n" +
        "import gov.anzong.androidnga.R\nimport sp.phone.mvp.contract.TopicPostContract.Presenter\n" +
        "import androidx.compose.runtime.getValue\nimport androidx.compose.runtime.setValue\n" +
        "import androidx.compose.runtime.mutableStateOf\nimport androidx.compose.runtime.mutableIntStateOf\n" +
        "import androidx.compose.runtime.referentialEqualityPolicy\n" + pure)
    if code == 0:
        code = step([JDK / "bin/java", "-cp", os.pathsep.join(map(str, compiler)),
            "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
            "-classpath", cp, "-d", classes, model, TEST], "kotlinc-menu-tests")
    if code == 0:
        code = step([JDK / "bin/java", "-cp", cp, "org.junit.runner.JUnitCore", "sp.phone.view.toolbar.MiuixFormatMenuTest"], "junit-menu")
    files = [MENU, CONTRACT, MAIN / "java/sp/phone/view/toolbar/FormattedControlPanel.java",
        MAIN / "res/values/editor_format_menu.xml", MAIN / "res/layout/layout_toolbar_panel_formatted_text.xml", TEST,
        Path(__file__), Path(__file__).with_name("test_editor_format_menu.py")]
    summary = {
        "scope": "Actual extracted production menu policy/real Presenter interface; not Android UI/device or Gradle",
        "mutation": args.mutation, "exit_code": code, "expected_test_methods": len(re.findall(r"@Test\s+fun", TEST.read_text())),
        "steps": steps, "dependencies": [str(path) for path in dependencies],
        "sources_sha256": {str(path): hashlib.sha256(path.read_bytes()).hexdigest() for path in files},
    }
    junit = out / "junit-menu.log"
    if junit.exists():
        result = re.search(r"OK \((\d+) tests?\)", junit.read_text())
        if result:
            summary["passed_tests"] = int(result.group(1))
            if summary["passed_tests"] != summary["expected_test_methods"]:
                raise AssertionError("Executed test count disagrees with source")
    (out / "evidence.json").write_text(json.dumps(summary, indent=2, ensure_ascii=False) + "\n")
    print(f"evidence: {out / 'evidence.json'}")
    return code


if __name__ == "__main__":
    raise SystemExit(main())
